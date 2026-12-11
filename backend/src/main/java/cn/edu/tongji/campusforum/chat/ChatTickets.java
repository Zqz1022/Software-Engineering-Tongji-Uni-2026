package cn.edu.tongji.campusforum.chat;

import static cn.edu.tongji.campusforum.chat.ChatRepository.utc;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChatTickets {
    private final ChatRepository repo;
    private final AccountPolicy accounts;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    public ChatTickets(ChatRepository repo, AccountPolicy accounts, Clock clock) {
        this.repo = repo; this.accounts = accounts; this.clock = clock;
    }
    public static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    @Transactional
    public ChatModels.SocketTicket create(long user, String session) {
        var locked = accounts.lockUsers(Set.of(user)); ChatService.active(locked.get(user), true);
        if (repo.count("SELECT COUNT(*) FROM chat_socket_ticket WHERE user_id=? AND consumed_at IS NULL AND expires_at>?",
                user, utc(clock.instant())) >= 20) throw new BusinessException(429, "TOO_MANY_REQUESTS", "请稍后重试连接");
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var expires = clock.instant().plusSeconds(30);
        repo.jdbc().update("INSERT INTO chat_socket_ticket(ticket_hash,user_id,session_hash,expires_at) VALUES (?,?,?,?)",
                hash(ticket), user, hash(session), utc(expires));
        return new ChatModels.SocketTicket(ticket, expires, "/api/v1/chat/events");
    }
    @Transactional
    public boolean consume(String ticket, long user, String session) {
        if (ticket == null || !ticket.matches("[A-Za-z0-9_-]{43}")) return false;
        return repo.jdbc().update("UPDATE chat_socket_ticket SET consumed_at=? WHERE ticket_hash=? AND user_id=? AND session_hash=? AND consumed_at IS NULL AND expires_at>?",
                utc(clock.instant()), hash(ticket), user, hash(session), utc(clock.instant())) == 1;
    }
}
