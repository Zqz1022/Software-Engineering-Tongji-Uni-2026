package cn.edu.tongji.campusforum;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.chat.ChatModels.*;
import cn.edu.tongji.campusforum.chat.ChatService;
import cn.edu.tongji.campusforum.chat.ChatSocketHandler;
import cn.edu.tongji.campusforum.chat.api.ChatEvidence;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntFunction;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChatIT {
    @Autowired ChatService chat;
    @Autowired ChatEvidence evidence;
    @Autowired AccountPolicy accounts;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PlatformTransactionManager manager;
    @MockitoBean ChatSocketHandler sockets;

    @BeforeEach @AfterEach
    void clean() {
        if (jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.table_constraints WHERE constraint_schema=DATABASE() AND table_name='chat_outbox' AND constraint_name='ck_test_outbox_failure'", Long.class) > 0) {
            jdbc.execute("ALTER TABLE chat_outbox DROP CHECK ck_test_outbox_failure");
        }
        // US-15 evidence references messages. Remove disposable report fixtures before chat fixtures.
        jdbc.update("DELETE e FROM moderation_evidence e JOIN moderation_report r ON r.id=e.report_id WHERE r.target_type='MESSAGE'");
        jdbc.update("DELETE FROM moderation_report WHERE target_type='MESSAGE'");
        jdbc.update("DELETE FROM chat_outbox"); jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_read_position"); jdbc.update("DELETE FROM chat_conversation");
        jdbc.update("DELETE FROM chat_block"); jdbc.update("DELETE FROM chat_socket_ticket");
        jdbc.update("UPDATE app_user SET status='ACTIVE' WHERE id BETWEEN 1001 AND 1004");
    }
    Message send(long actor, long id, String body) { return chat.send(actor, id, UUID.randomUUID().toString(), body); }
    void code(Runnable action, int status, String code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class, e -> {
            assertThat(e.status()).isEqualTo(status); assertThat(e.code()).isEqualTo(code);
        });
    }
    <T> List<T> concurrent(int count, IntFunction<T> action) throws Exception {
        try (var pool = Executors.newFixedThreadPool(count)) {
            var start = new CountDownLatch(1);
            List<Future<T>> tasks = new ArrayList<>();
            for (int i = 0; i < count; i++) { int index = i; tasks.add(pool.submit(() -> { start.await(); return action.apply(index); })); }
            start.countDown();
            List<T> results = new ArrayList<>(); for (var task : tasks) results.add(task.get(30, TimeUnit.SECONDS));
            return results;
        }
    }
    @Test void opensOnePairUnderConcurrentOppositeDirectionsAndRejectsSelfOrMissing() throws Exception {
        var opened = concurrent(12, i -> chat.open(i % 2 == 0 ? 1001 : 1002, i % 2 == 0 ? 1002 : 1001));
        assertThat(opened.stream().map(Conversation::id).distinct()).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_conversation", Long.class)).isEqualTo(1);
        assertThat(chat.open(1002, 1001).id()).isEqualTo(opened.getFirst().id());
        code(() -> chat.open(1001, 1001), 409, "SELF_CHAT");
        code(() -> chat.open(1001, 99999), 404, "NOT_FOUND");
    }
    @Test void persistsHistoryAcrossNewServiceRequestsAndHidesItFromThirdParties() {
        long id = chat.open(1001, 1002).id(); Message saved = send(1001, id, "原样保留  \n😀");
        assertThat(chat.get(1002, id).lastMessage()).isEqualTo(saved);
        assertThat(chat.history(1002, id, null, null, null, 50).items()).containsExactly(saved);
        assertThat(chat.list(1003, 1, 20).items()).isEmpty();
        code(() -> chat.get(1003, id), 404, "NOT_FOUND");
        code(() -> chat.history(1003, id, null, null, null, 50), 404, "NOT_FOUND");
        code(() -> send(1003, id, "越权"), 404, "NOT_FOUND");
        code(() -> chat.read(1003, id, 1L), 404, "NOT_FOUND");
    }
    @Test void concurrentRetriesSaveExactlyOnceAndNeverReuseKeyForChangedContentOrConversation() throws Exception {
        long id = chat.open(1001, 1002).id(); String key = UUID.randomUUID().toString();
        var results = concurrent(12, i -> chat.send(1001, id, key, "响应丢失后重试"));
        assertThat(results.stream().map(Message::id).distinct()).hasSize(1);
        assertThat(chat.history(1001, id, null, null, null, 50).items()).hasSize(1);
        assertThat(chat.get(1001, id).lastSequence()).isEqualTo(1);
        code(() -> chat.send(1001, id, key, "不同内容"), 409, "IDEMPOTENCY_CONFLICT");
        long another = chat.open(1001, 1003).id();
        code(() -> chat.send(1001, another, key, "响应丢失后重试"), 409, "IDEMPOTENCY_CONFLICT");
        assertThat(chat.get(1001, another).lastSequence()).isZero();
    }
    @Test void rollbackOfOutboxRestoresMessageSequenceAndSameKeyCanBeResubmitted() {
        long id = chat.open(1001, 1002).id(); String key = UUID.randomUUID().toString();
        jdbc.execute("ALTER TABLE chat_outbox ADD CONSTRAINT ck_test_outbox_failure CHECK (event_type <> 'message.created')");
        assertThatThrownBy(() -> chat.send(1001, id, key, "重试" )).isInstanceOf(RuntimeException.class);
        assertThat(chat.get(1001, id).lastSequence()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM chat_message", Long.class)).isZero();
        jdbc.execute("ALTER TABLE chat_outbox DROP CHECK ck_test_outbox_failure");
        assertThat(chat.send(1001, id, key, "重试").sequence()).isEqualTo(1);
    }
    @ParameterizedTest @ValueSource(strings = {"", " ", "\n\t　", " "})
    void rejectsEmptyOrUnicodeWhitespace(String body) {
        long id = chat.open(1001, 1002).id(); code(() -> send(1001, id, body), 400, "INVALID_REQUEST");
        assertThat(chat.get(1001, id).lastSequence()).isZero();
    }
    @Test void validatesTwoThousandUnicodeCodePointsAndUuid() {
        long id = chat.open(1001, 1002).id();
        assertThat(send(1001, id, "😀".repeat(2000)).body()).isEqualTo("😀".repeat(2000));
        code(() -> send(1001, id, "😀".repeat(2001)), 400, "INVALID_REQUEST");
        code(() -> chat.send(1001, id, "1-1-1-1-1", "坏键"), 400, "INVALID_REQUEST");
        code(() -> chat.send(1001, id, null, "坏键"), 400, "INVALID_REQUEST");
    }
    @Test void unreadPositionOnlyAdvancesAndPreservesNewerMessages() throws Exception {
        long id = chat.open(1001, 1002).id();
        send(1001, id, "一"); send(1001, id, "二"); send(1002, id, "自己的不计未读");
        assertThat(chat.get(1002, id).unreadCount()).isEqualTo(2);
        assertThat(chat.read(1002, id, 1L).unreadCount()).isEqualTo(1);
        concurrent(2, i -> i == 0 ? chat.read(1002, id, 2L) : send(1001, id, "新到消息"));
        var result = chat.get(1002, id);
        assertThat(result.readUpToSequence()).isEqualTo(2); assertThat(result.unreadCount()).isEqualTo(1);
        assertThat(chat.read(1002, id, 1L).readUpToSequence()).isEqualTo(2);
        code(() -> chat.read(1002, id, 100L), 400, "INVALID_REQUEST");
    }
    @Test void blockingWorksBothWaysPreservesHistoryAndOnlyRemovesOwnDirection() {
        long id = chat.open(1001, 1002).id(); Message original = send(1001, id, "旧消息");
        chat.block(1002, 1001, true); chat.block(1002, 1001, true);
        code(() -> send(1001, id, "被拉黑"), 409, "CHAT_BLOCKED");
        code(() -> send(1002, id, "自己也不能发"), 409, "CHAT_BLOCKED");
        code(() -> chat.send(1001, id, original.clientRequestId(), original.body()), 409, "CHAT_BLOCKED");
        code(() -> chat.open(1001, 1002), 409, "CHAT_BLOCKED");
        assertThat(chat.history(1001, id, null, null, null, 50).items()).containsExactly(original);
        assertThat(chat.get(1001, id).blockedByMe()).isFalse(); assertThat(chat.get(1002, id).blockedByMe()).isTrue();
        assertThat(chat.blocks(1001, 1, 20).items()).isEmpty(); assertThat(chat.blocks(1002, 1, 20).total()).isEqualTo(1);
        chat.block(1001, 1002, true); chat.block(1002, 1001, false);
        assertThat(chat.get(1002, id).canSend()).isFalse();
        chat.block(1001, 1002, false); chat.block(1001, 1002, false);
        assertThat(send(1001, id, "恢复").sequence()).isEqualTo(2);
    }
    @Test void sendAndBlockHaveASerialOutcome() throws Exception {
        long id = chat.open(1001, 1002).id();
        concurrent(2, i -> {
            if (i == 0) { chat.block(1002, 1001, true); return "blocked"; }
            try { send(1001, id, "并发发送"); return "saved"; }
            catch (BusinessException e) { assertThat(e.code()).isEqualTo("CHAT_BLOCKED"); return "rejected"; }
        });
        long before = chat.get(1001, id).lastSequence();
        code(() -> send(1001, id, "拉黑完成后"), 409, "CHAT_BLOCKED");
        assertThat(chat.get(1001, id).lastSequence()).isEqualTo(before);
    }
    @Test void restrictedUsersCannotReadOrWriteButPeersKeepHistoricalAccess() {
        long id = chat.open(1001, 1002).id(); send(1001, id, "历史保留");
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1002");
        code(() -> chat.list(1002, 1, 20), 403, "ACCOUNT_RESTRICTED");
        code(() -> chat.history(1002, id, null, null, null, 50), 403, "ACCOUNT_RESTRICTED");
        code(() -> send(1001, id, "目标受限"), 409, "TARGET_RESTRICTED");
        code(() -> send(1002, id, "受限发送"), 403, "ACCOUNT_RESTRICTED");
        assertThat(chat.history(1001, id, null, null, null, 50).items()).hasSize(1);
        assertThat(chat.get(1001, id).canSend()).isFalse();
        chat.block(1001, 1002, true);
    }
    @Test void historySupportsLatestBeforeAndFrozenMultiPageReconnectWithoutGaps() {
        long id = chat.open(1001, 1002).id();
        for (int i=1; i<=115; i++) send(1001, id, "第" + i + "条");
        var latest = chat.history(1002, id, null, null, null, 50);
        assertThat(latest.items()).hasSize(50); assertThat(latest.items().getFirst().sequence()).isEqualTo(66);
        assertThat(latest.nextBeforeSequence()).isEqualTo(66);
        var old = chat.history(1002, id, latest.nextBeforeSequence(), null, null, 100);
        assertThat(old.items()).hasSize(65); assertThat(old.hasMore()).isFalse();
        var first = chat.history(1002, id, null, 0L, null, 50);
        send(1001, id, "高水位之后");
        var middle = chat.history(1002, id, null, first.nextAfterSequence(), first.highWatermark(), 50);
        var last = chat.history(1002, id, null, middle.nextAfterSequence(), first.highWatermark(), 50);
        assertThat(last.items()).hasSize(15); assertThat(last.items().getLast().sequence()).isEqualTo(115);
        assertThat(last.hasMore()).isFalse();
        assertThat(chat.history(1002, id, null, 115L, null, 50).items()).hasSize(1);
        code(() -> chat.history(1002, id, 1L, 0L, null, 50), 400, "INVALID_REQUEST");
        code(() -> chat.history(1002, id, null, null, 1L, 50), 400, "INVALID_REQUEST");
        code(() -> chat.history(1002, id, null, 0L, 999L, 50), 400, "INVALID_REQUEST");
    }
    @Test void evidenceOnlyIncludesSelectedReceivedMessagesFromOneSender() {
        long id = chat.open(1001, 1002).id(); Message one = send(1001, id, "证据一");
        Message two = send(1001, id, "不应自动带出"); Message own = send(1002, id, "本人发送");
        var snapshot = evidence.snapshotReceived(1002, List.of(one.id()));
        assertThat(snapshot.senderId()).isEqualTo(1001); assertThat(snapshot.messages()).hasSize(1);
        assertThat(snapshot.messages().getFirst().body()).isEqualTo("证据一");
        code(() -> evidence.snapshotReceived(1003, List.of(one.id())), 404, "NOT_FOUND");
        code(() -> evidence.snapshotReceived(1002, List.of(own.id())), 404, "NOT_FOUND");
        code(() -> evidence.snapshotReceived(1002, List.of(one.id(), one.id())), 400, "INVALID_REQUEST");
        assertThat(evidence.snapshotReceived(1002, List.of(one.id(), two.id())).messages()).hasSize(2);
    }
    @Test void httpEnforcesAuthenticationCsrfAndRejectsSpoofedFields() throws Exception {
        mvc.perform(get("/api/v1/chat/conversations")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/chat/conversations").with(user("1001")).contentType("application/json")
                .content("{\"targetUserId\":1002}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/chat/conversations").with(user("1001")).with(csrf()).contentType("application/json")
                .content("{\"targetUserId\":1002,\"senderId\":1003}")).andExpect(status().isBadRequest());
        long id = chat.open(1001, 1002).id();
        mvc.perform(post("/api/v1/chat/conversations/" + id + "/messages").with(user("1001")).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("body", "合法", "clientRequestId", UUID.randomUUID().toString()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.senderId").value(1001));
        mvc.perform(get("/api/v1/chat/conversations/"+id).with(user("1003"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/chat/conversations?page=0").with(user("1001"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/chat/conversations?size=101").with(user("1001"))).andExpect(status().isBadRequest());
    }
    @Test void accountLockRequiresATransactionAndMissingUsersFail() {
        assertThatThrownBy(() -> accounts.lockUsers(Set.of(1001L))).isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
        new TransactionTemplate(manager).execute(status -> {
            assertThat(accounts.lockUsers(Set.of(1002L,1001L))).containsOnlyKeys(1001L,1002L); return null;
        });
    }
}
