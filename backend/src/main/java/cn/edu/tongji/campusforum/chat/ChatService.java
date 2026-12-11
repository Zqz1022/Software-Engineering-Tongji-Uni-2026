package cn.edu.tongji.campusforum.chat;

import static cn.edu.tongji.campusforum.chat.ChatModels.*;
import static cn.edu.tongji.campusforum.chat.ChatRepository.*;

import cn.edu.tongji.campusforum.chat.api.ChatAccess;
import cn.edu.tongji.campusforum.chat.api.ChatEvidence;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import cn.edu.tongji.campusforum.user.api.UserDirectory;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ChatService implements ChatAccess, ChatEvidence {
    public static final long MAX_ID = 9007199254740991L;
    private final ChatRepository repo;
    private final AccountPolicy accounts;
    private final UserDirectory users;
    private final MembershipReader membership;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public ChatService(ChatRepository repo, AccountPolicy accounts, UserDirectory users,
            MembershipReader membership, Clock clock, PlatformTransactionManager manager) {
        this.repo = repo; this.accounts = accounts; this.users = users;
        this.membership = membership; this.clock = clock;
        this.transaction = new TransactionTemplate(manager);
        // Reads performed before waiting on ordered user locks must not freeze a stale
        // InnoDB snapshot: a concurrent opener/retry may have committed while we waited.
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    private <T> T write(Supplier<T> action) {
        for (int attempt = 0; ; attempt++) {
            try { return transaction.execute(status -> action.get()); }
            catch (TransientDataAccessException failure) { if (attempt == 2) throw failure; }
        }
    }

    public static void validId(long id) {
        if (id < 1 || id > MAX_ID) throw invalid();
    }
    static BusinessException invalid() { return new BusinessException(400, "INVALID_REQUEST", "请求参数不正确"); }
    static BusinessException missing() { return new BusinessException(404, "NOT_FOUND", "会话或消息不存在"); }
    static void active(UserBasic user, boolean actor) {
        if (!"ACTIVE".equals(user.status())) throw new BusinessException(actor ? 403 : 409,
                actor ? "ACCOUNT_RESTRICTED" : "TARGET_RESTRICTED", actor ? "账号不可用" : "对方账号暂不可接收消息");
    }
    private Pair participating(long actor, long id, boolean lock) {
        validId(id);
        Pair pair = repo.pair(id, lock);
        if (pair == null || !pair.contains(actor)) throw missing();
        return pair;
    }
    private void sendAllowed(Map<Long, UserBasic> locked, long actor, long peer) {
        active(locked.get(actor), true); active(locked.get(peer), false);
        if (repo.blocked(actor, peer)) throw new BusinessException(409, "CHAT_BLOCKED", "当前无法发送消息");
    }
    @Override
    @Transactional(readOnly = true)
    public boolean canOpen(long actor, long target) {
        if (actor == target || actor < 1 || target < 1) return false;
        var found = users.getBatch(Set.of(actor, target));
        return found.size() == 2 && "ACTIVE".equals(found.get(actor).status())
                && "ACTIVE".equals(found.get(target).status()) && !repo.blocked(actor, target);
    }

    public Conversation open(long actor, long target) {
        validId(target);
        return write(() -> {
            accounts.requireActive(actor);
            if (actor == target) throw new BusinessException(409, "SELF_CHAT", "不能与自己发起私聊");
            var locked = accounts.lockUsers(Set.of(actor, target));
            sendAllowed(locked, actor, target);
            Pair pair = repo.between(actor, target);
            if (pair == null) {
                repo.jdbc().update("INSERT INTO chat_conversation(user_low_id,user_high_id,created_at) VALUES (?,?,?)",
                        Math.min(actor, target), Math.max(actor, target), utc(clock.instant()));
                pair = repo.between(actor, target);
                for (long user : List.of(actor, target)) repo.jdbc().update(
                        "INSERT INTO chat_read_position(conversation_id,user_id) VALUES (?,?)", pair.id(), user);
                repo.changed(pair, clock.instant());
            }
            return views(actor, List.of(pair)).getFirst();
        });
    }

    private List<Conversation> views(long actor, List<Pair> pairs) {
        var ids = pairs.stream().map(p -> p.peer(actor)).collect(Collectors.toSet());
        var basics = users.getBatch(ids);
        var rights = membership.getBatch(ids, clock.instant());
        return pairs.stream().map(p -> {
            long peer = p.peer(actor);
            UserBasic basic = basics.get(peer);
            long read = repo.read(p.id(), actor);
            boolean blockedByMe = repo.count("SELECT COUNT(*) FROM chat_block WHERE owner_id=? AND target_id=?", actor, peer) > 0;
            return new Conversation(p.id(), new PublicUser(peer, basic.displayName(), basic.avatarUrl(),
                    basic.campus(), rights.get(peer)), repo.last(p), p.lastSequence(), read,
                    repo.unread(p.id(), actor, read), "ACTIVE".equals(basic.status()) && !repo.blocked(actor, peer),
                    blockedByMe, p.createdAt());
        }).toList();
    }

    static long offset(long page, int size) {
        if (page < 1 || page > MAX_ID || size < 1 || size > 100) throw invalid();
        return (page - 1) * size;
    }
    @Transactional(readOnly = true)
    public Page<Conversation> list(long actor, long page, int size) {
        accounts.requireActive(actor);
        long offset = offset(page, size);
        var pairs = repo.jdbc().query("SELECT * FROM chat_conversation WHERE user_low_id=? OR user_high_id=? ORDER BY id LIMIT ? OFFSET ?",
                PAIR, actor, actor, size, offset);
        return new Page<>(views(actor, pairs), page, size, repo.count(
                "SELECT COUNT(*) FROM chat_conversation WHERE user_low_id=? OR user_high_id=?", actor, actor));
    }
    @Transactional(readOnly = true)
    public Conversation get(long actor, long id) {
        accounts.requireActive(actor);
        return views(actor, List.of(participating(actor, id, false))).getFirst();
    }
    @Transactional(readOnly = true)
    public Window history(long actor, long id, Long before, Long after, Long through, int limit) {
        accounts.requireActive(actor);
        Pair pair = participating(actor, id, false);
        if (limit < 1 || limit > 100 || (before != null && after != null)
                || (through != null && after == null) || (before != null && (before < 1 || before > MAX_ID))
                || (after != null && (after < 0 || after > MAX_ID))) throw invalid();
        long high = through == null ? pair.lastSequence() : through;
        if (high < 0 || high > pair.lastSequence() || (after != null && high < after)) throw invalid();
        List<Message> items;
        if (after != null) {
            items = new ArrayList<>(repo.jdbc().query("SELECT * FROM chat_message WHERE conversation_id=? AND sequence>? AND sequence<=? ORDER BY sequence LIMIT ?",
                    MESSAGE, id, after, high, limit + 1));
        } else {
            items = new ArrayList<>(repo.jdbc().query("SELECT * FROM chat_message WHERE conversation_id=? AND sequence<=? AND sequence<? ORDER BY sequence DESC LIMIT ?",
                    MESSAGE, id, high, before == null ? MAX_ID + 1 : before, limit + 1));
        }
        boolean more = items.size() > limit;
        if (more) items.removeLast();
        if (after == null) Collections.reverse(items);
        return new Window(List.copyOf(items), high, more,
                more && after == null ? items.getFirst().sequence() : null,
                more && after != null ? items.getLast().sequence() : null);
    }

    public Message send(long actor, long id, String key, String body) {
        validId(id);
        if (body == null || body.codePointCount(0, body.length()) > 2000 || body.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))) throw invalid();
        try {
            if (key == null || !UUID.fromString(key).toString().equalsIgnoreCase(key)) throw invalid();
        } catch (IllegalArgumentException failure) { throw invalid(); }
        String requestId = key.toLowerCase(java.util.Locale.ROOT);
        return write(() -> {
            accounts.requireActive(actor);
            Pair initial = participating(actor, id, false);
            var locked = accounts.lockUsers(Set.of(actor, initial.peer(actor)));
            sendAllowed(locked, actor, initial.peer(actor));
            Pair pair = participating(actor, id, true);
            Message prior = repo.byRequest(actor, requestId);
            if (prior != null) {
                if (prior.conversationId() != id || !prior.body().equals(body)) throw new BusinessException(409,
                        "IDEMPOTENCY_CONFLICT", "同一请求标识不能用于不同消息");
                return prior;
            }
            if (pair.lastSequence() == MAX_ID) throw new BusinessException(409, "SEQUENCE_EXHAUSTED", "会话消息数量已达上限");
            var now = clock.instant();
            repo.jdbc().update("UPDATE chat_conversation SET last_sequence=last_sequence+1 WHERE id=?", id);
            repo.jdbc().update("INSERT INTO chat_message(conversation_id,sequence,sender_id,client_request_id,body,created_at) VALUES (?,?,?,?,?,?)",
                    id, pair.lastSequence() + 1, actor, requestId, body, utc(now));
            Message saved = repo.byRequest(actor, requestId);
            for (long recipient : List.of(actor, pair.peer(actor))) repo.event(recipient, id, "message.created", saved.id(), saved, now);
            return saved;
        });
    }

    public Conversation read(long actor, long id, Long sequence) {
        if (sequence == null || sequence < 0 || sequence > MAX_ID) throw invalid();
        return write(() -> {
            var locked = accounts.lockUsers(Set.of(actor));
            active(locked.get(actor), true);
            Pair pair = participating(actor, id, true);
            if (sequence > pair.lastSequence()) throw invalid();
            repo.jdbc().update("UPDATE chat_read_position SET read_up_to_sequence=GREATEST(read_up_to_sequence,?) WHERE conversation_id=? AND user_id=?", sequence, id, actor);
            long position = repo.read(id, actor);
            repo.event(actor, id, "read.updated", null, Map.of("conversationId", id,
                    "readUpToSequence", position, "unreadCount", repo.unread(id, actor, position)), clock.instant());
            return views(actor, List.of(pair)).getFirst();
        });
    }

    public void block(long actor, long target, boolean blocked) {
        validId(target);
        if (actor == target) throw new BusinessException(409, "SELF_CHAT", "不能拉黑自己");
        write(() -> {
            var locked = accounts.lockUsers(Set.of(actor, target)); active(locked.get(actor), true);
            if (blocked) repo.jdbc().update("INSERT INTO chat_block(owner_id,target_id,created_at) VALUES (?,?,?) ON DUPLICATE KEY UPDATE owner_id=owner_id",
                    actor, target, utc(clock.instant()));
            else repo.jdbc().update("DELETE FROM chat_block WHERE owner_id=? AND target_id=?", actor, target);
            Pair pair = repo.between(actor, target);
            if (pair != null) repo.changed(pair, clock.instant());
            return null;
        });
    }
    @Transactional(readOnly = true)
    public Page<Block> blocks(long actor, long page, int size) {
        accounts.requireActive(actor);
        long offset = offset(page, size);
        record Entry(long target, java.time.Instant created) {}
        var entries = repo.jdbc().query("SELECT target_id,created_at FROM chat_block WHERE owner_id=? ORDER BY target_id LIMIT ? OFFSET ?",
                (rs, n) -> new Entry(rs.getLong(1), instant(rs, "created_at")), actor, size, offset);
        var ids = entries.stream().map(Entry::target).collect(Collectors.toSet());
        var basics = users.getBatch(ids); var rights = membership.getBatch(ids, clock.instant());
        return new Page<>(entries.stream().map(e -> {
            var u = basics.get(e.target());
            return new Block(new PublicUser(u.id(), u.displayName(), u.avatarUrl(), u.campus(), rights.get(u.id())), e.created());
        }).toList(), page, size, repo.count("SELECT COUNT(*) FROM chat_block WHERE owner_id=?", actor));
    }

    @Override
    @Transactional(readOnly = true)
    public MessageEvidence snapshotReceived(long actor, List<Long> ids) {
        accounts.requireActive(actor);
        if (ids == null || ids.isEmpty() || ids.size() > 20 || ids.stream().anyMatch(i -> i == null || i < 1 || i > MAX_ID)
                || ids.stream().distinct().count() != ids.size()) throw invalid();
        List<Message> selected = new ArrayList<>();
        for (long id : ids) {
            Message message = repo.jdbc().query("SELECT * FROM chat_message WHERE id=?", MESSAGE, id).stream().findFirst().orElseThrow(ChatService::missing);
            Pair pair = participating(actor, message.conversationId(), false);
            if (message.senderId() == actor || pair.peer(actor) != message.senderId()) throw missing();
            if (!selected.isEmpty() && (selected.getFirst().conversationId() != message.conversationId()
                    || selected.getFirst().senderId() != message.senderId())) throw invalid();
            selected.add(message);
        }
        return new MessageEvidence(selected.getFirst().conversationId(), selected.getFirst().senderId(),
                selected.stream().map(m -> new EvidenceMessage(m.id(), m.sequence(), m.body(), m.createdAt())).toList());
    }
}
