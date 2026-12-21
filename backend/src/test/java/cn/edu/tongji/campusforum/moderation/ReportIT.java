package cn.edu.tongji.campusforum.moderation;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.chat.ChatService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ReportIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired ChatService chat;
    @MockitoSpyBean ReportMapper reports;

    MockHttpServletRequestBuilder submit(long actor, Object input) throws Exception {
        return post("/api/v1/reports").with(user(Long.toString(actor))).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(input));
    }
    Map<String, Object> publicInput(String type, long id) {
        return Map.of("targetType", type, "targetId", id, "reason", "涉嫌违规，请核查 <b>原文</b>");
    }
    Map<String, Object> messages(long target, List<Long> ids) {
        return Map.of("targetType", "MESSAGE", "targetId", target, "messageIds", ids, "reason", "不当私信");
    }
    JsonNode create(long actor, Object input) throws Exception {
        return json.readTree(mvc.perform(submit(actor, input)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.reporterId").doesNotExist())
                .andExpect(jsonPath("$.assignedAdminId").doesNotExist())
                .andExpect(jsonPath("$.messages").doesNotExist())
                .andReturn().getResponse().getContentAsString());
    }
    int count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class); }
    long message(long actor, long conversation, String body) {
        return chat.send(actor, conversation, UUID.randomUUID().toString(), body).id();
    }

    @Test
    void savesPublicEvidenceFromTrustedContentAndPreservesItAfterEditAndDeletion() throws Exception {
        String body = jdbc.queryForObject("SELECT body FROM forum_post WHERE id=1", String.class);
        var post = create(1004, publicInput("POST", 1));
        var comment = create(1004, publicInput("COMMENT", 1));
        long id = post.get("id").asLong();
        assertThat(jdbc.queryForObject("SELECT reporter_id FROM moderation_report WHERE id=?", Long.class, id)).isEqualTo(1004);
        assertThat(jdbc.queryForObject("SELECT target_author_id FROM moderation_report WHERE id=?", Long.class, id))
                .isEqualTo(jdbc.queryForObject("SELECT author_id FROM forum_post WHERE id=1", Long.class));
        var snapshot = json.readTree(jdbc.queryForObject("SELECT snapshot FROM moderation_evidence WHERE report_id=?", String.class, id));
        assertThat(snapshot.get("text").asString()).endsWith(body);
        assertThat(snapshot.hasNonNull("createdAt")).isTrue();
        String commentBody = jdbc.queryForObject("SELECT body FROM forum_comment WHERE id=1", String.class);
        var commentSnapshot = json.readTree(jdbc.queryForObject("SELECT snapshot FROM moderation_evidence WHERE report_id=?",
                String.class, comment.get("id").asLong()));
        assertThat(commentSnapshot.get("text").asString()).isEqualTo(commentBody);
        jdbc.update("UPDATE forum_post SET body='已修改',visibility='DELETED' WHERE id=1");
        assertThat(json.readTree(jdbc.queryForObject("SELECT snapshot FROM moderation_evidence WHERE report_id=?", String.class, id)))
                .isEqualTo(snapshot);
        var detail = mvc.perform(get("/api/v1/reports/{id}", id).with(user("1004")))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(json.readTree(detail.getContentAsString())).isEqualTo(post);
        assertThat(post.has("resolvedAt") && post.get("resolvedAt").isNull()).isTrue();
    }

    @Test
    void ownListsUseStablePaginationAndNeverExposeOtherPeoplesReports() throws Exception {
        jdbc.update("DELETE FROM moderation_evidence");
        jdbc.update("DELETE FROM moderation_report");
        var first = create(1004, publicInput("POST", 1));
        var second = create(1004, publicInput("COMMENT", 1));
        create(1003, publicInput("POST", 1));
        jdbc.update("UPDATE moderation_report SET created_at='2026-12-01 00:00:00'");
        mvc.perform(get("/api/v1/reports?page=1&size=1").with(user("1004")))
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].id").value(second.get("id").asLong()));
        mvc.perform(get("/api/v1/reports?page=2&size=1").with(user("1004")))
                .andExpect(jsonPath("$.items[0].id").value(first.get("id").asLong()));
        mvc.perform(get("/api/v1/reports?page=9007199254740991&size=100").with(user("1004")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/v1/reports/{id}", first.get("id").asLong()).with(user("1003")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/reports/9007199254740991").with(user("1003")))
                .andExpect(status().isNotFound());
        jdbc.update("UPDATE moderation_report SET status='REJECTED',outcome='DISMISS',resolution_reason='未违反规范',resolved_at=UTC_TIMESTAMP(3) WHERE id=?", first.get("id").asLong());
        mvc.perform(get("/api/v1/reports/{id}", first.get("id").asLong()).with(user("1004")))
                .andExpect(jsonPath("$.status").value("REJECTED")).andExpect(jsonPath("$.resolutionReason").value("未违反规范"));
    }

    @Test
    void messageSnapshotsContainExactlyTheReceivedSelectionEvenAfterBlocking() throws Exception {
        long conversation = chat.open(1001, 1004).id();
        long first = message(1001, conversation, "证据一");
        message(1001, conversation, "未选择的私密上下文");
        long last = message(1001, conversation, "证据二");
        chat.block(1004, 1001, true);
        var saved = create(1004, messages(last, List.of(last, first)));
        long id = saved.get("id").asLong();
        assertThat(jdbc.queryForList("SELECT source_message_id FROM moderation_evidence WHERE report_id=? ORDER BY id", Long.class, id))
                .containsExactly(last, first);
        var snapshots = jdbc.queryForList("SELECT snapshot FROM moderation_evidence WHERE report_id=? ORDER BY id", String.class, id);
        assertThat(snapshots).allSatisfy(s -> {
            var node = json.readTree(s);
            assertThat(node.get("senderId").asLong()).isEqualTo(1001);
            assertThat(node.get("conversationId").asLong()).isEqualTo(conversation);
            assertThat(s).doesNotContain("未选择的私密上下文");
        });
        assertThat(jdbc.queryForObject("SELECT board_id FROM moderation_report WHERE id=?", Long.class, id)).isNull();
    }

    @Test
    void rejectsForgedPrivateEvidenceWithoutSavingAnything() throws Exception {
        long conversation = chat.open(1001, 1004).id();
        long received = message(1001, conversation, "收到");
        long sent = message(1004, conversation, "自己发送");
        long other = message(1002, chat.open(1002, 1004).id(), "另一会话");
        int before = count("moderation_report");
        mvc.perform(submit(1003, messages(received, List.of(received)))).andExpect(status().isNotFound());
        mvc.perform(submit(1004, messages(sent, List.of(sent)))).andExpect(status().isNotFound());
        mvc.perform(submit(1004, messages(received, List.of(received, other)))).andExpect(status().isBadRequest());
        mvc.perform(submit(1004, messages(received, List.of(received, sent)))).andExpect(status().isNotFound());
        mvc.perform(submit(1004, messages(received, List.of(received, 9007199254740991L)))).andExpect(status().isNotFound());
        mvc.perform(submit(1004, messages(received, List.of(other)))).andExpect(status().isBadRequest());
        mvc.perform(submit(1004, messages(received, List.of(received, received)))).andExpect(status().isBadRequest());
        assertThat(count("moderation_report")).isEqualTo(before);
    }

    @Test
    void rejectsUnavailableContentIncludingParentVisibilityAndDisabledBoards() throws Exception {
        int before = count("moderation_report");
        jdbc.update("UPDATE forum_post SET visibility='HIDDEN' WHERE id=1");
        jdbc.update("UPDATE forum_post SET visibility='DELETED' WHERE id=2");
        jdbc.update("UPDATE forum_board SET enabled=FALSE WHERE code='study'");
        for (long id : new long[]{1, 2, 4, 9007199254740991L}) {
            mvc.perform(submit(1004, publicInput("POST", id))).andExpect(status().isNotFound());
        }
        mvc.perform(submit(1004, publicInput("COMMENT", 1))).andExpect(status().isNotFound());
        jdbc.update("UPDATE forum_post SET visibility='VISIBLE' WHERE id=1");
        jdbc.update("UPDATE forum_comment SET visibility='DELETED' WHERE id=1");
        mvc.perform(submit(1004, publicInput("COMMENT", 1))).andExpect(status().isNotFound());
        assertThat(count("moderation_report")).isEqualTo(before);
    }

    @Test
    void requiresSessionCsrfAndLiveAccountStatusForEveryEndpoint() throws Exception {
        long id = create(1004, publicInput("POST", 1)).get("id").asLong();
        String input = json.writeValueAsString(publicInput("POST", 1));
        mvc.perform(post("/api/v1/reports").with(csrf()).contentType("application/json").content(input)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/reports").with(user("1004")).contentType("application/json").content(input)).andExpect(status().isForbidden());
        for (String path : List.of("/api/v1/reports", "/api/v1/reports/" + id)) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1004");
        mvc.perform(submit(1004, publicInput("POST", 1))).andExpect(status().isForbidden());
        for (String path : List.of("/api/v1/reports", "/api/v1/reports/" + id)) {
            mvc.perform(get(path).with(user("1004"))).andExpect(status().isForbidden());
        }
    }

    @Test
    void validatesHttpTypesAndPaginationAndDoesNotTrustClientMetadata() throws Exception {
        for (String input : List.of("{}", "{\"targetType\":\"POST\",\"targetId\":1,\"reason\":\"原因\",\"messageIds\":null}", "{\"targetType\":\"USER\"}",
                "{\"targetType\":\"POST\",\"targetId\":1,\"reason\":22}",
                "{\"targetType\":\"POST\",\"targetId\":1.5,\"reason\":\"原因\"}",
                "{\"targetType\":\"POST\",\"targetId\":\"1\",\"reason\":\"原因\"}",
                "{\"targetType\":\"POST\",\"targetId\":1,\"reason\":\"原因\",\"reporterId\":1001}")) {
            mvc.perform(post("/api/v1/reports").with(user("1004")).with(csrf()).contentType("application/json").content(input))
                    .andExpect(status().isBadRequest());
        }
        for (String query : List.of("page=0", "page=", "page=1&page=2", "page=9007199254740992", "size=101", "size=0", "size=x")) {
            mvc.perform(get("/api/v1/reports?" + query).with(user("1004"))).andExpect(status().isBadRequest());
        }
        for (String id : List.of("0", "-1", "abc", "9007199254740992")) {
            mvc.perform(get("/api/v1/reports/" + id).with(user("1004"))).andExpect(status().isBadRequest());
        }
    }

    @Test
    void movingThePostUpdatesBothPostAndCommentReportScopesWithoutChangingEvidence() throws Exception {
        long postReport = create(1004, publicInput("POST", 1)).get("id").asLong();
        long commentReport = create(1004, publicInput("COMMENT", 1)).get("id").asLong();
        String snapshot = jdbc.queryForObject("SELECT snapshot FROM moderation_evidence WHERE report_id=?", String.class, postReport);
        long author = jdbc.queryForObject("SELECT author_id FROM forum_post WHERE id=1", Long.class);
        long board = jdbc.queryForObject("SELECT id FROM forum_board WHERE code='study'", Long.class);
        mvc.perform(put("/api/v1/posts/1").with(user(Long.toString(author))).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("title", "转移板块", "body", "新的正文", "boardId", board, "campus", "JIADING"))))
                .andExpect(status().isOk());
        for (long id : List.of(postReport, commentReport)) {
            assertThat(jdbc.queryForObject("SELECT board_id FROM moderation_report WHERE id=?", Long.class, id)).isEqualTo(board);
        }
        assertThat(jdbc.queryForObject("SELECT snapshot FROM moderation_evidence WHERE report_id=?", String.class, postReport)).isEqualTo(snapshot);
    }

    @Test
    void snapshotUsesCurrentVisibilityAfterAConcurrentHide() throws Exception {
        assertThat(jdbc.queryForObject("SELECT visibility FROM forum_comment WHERE id=1", String.class)).isEqualTo("VISIBLE");
        try (var pool = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            pool.submit(() -> jdbc.update("UPDATE forum_comment SET visibility='HIDDEN' WHERE id=1"))
                    .get(10, java.util.concurrent.TimeUnit.SECONDS);
            mvc.perform(submit(1004, publicInput("COMMENT", 1))).andExpect(status().isNotFound());
        } finally {
            org.springframework.test.context.transaction.TestTransaction.end();
            jdbc.update("UPDATE forum_comment SET visibility='VISIBLE' WHERE id=1");
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failureOnSecondMessageRollsBackBothReportAndFirstEvidence() throws Exception {
        long conversation = chat.open(1001, 1004).id();
        long first = message(1001, conversation, "证据一");
        long second = message(1001, conversation, "证据二");
        int before = count("moderation_report");
        int evidence = count("moderation_evidence");
        doThrow(new IllegalStateException("second evidence failure")).when(reports)
                .insertEvidence(anyLong(), eq(second), anyString(), any());
        try {
            mvc.perform(submit(1004, messages(first, List.of(first, second)))).andExpect(status().isInternalServerError());
            assertThat(count("moderation_report")).isEqualTo(before);
            assertThat(count("moderation_evidence")).isEqualTo(evidence);
        } finally {
            jdbc.update("DELETE FROM chat_outbox WHERE message_id IN (?,?)", first, second);
            jdbc.update("DELETE FROM chat_message WHERE id IN (?,?)", first, second);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failedScopeUpdateRollsBackTheForumMove() throws Exception {
        long author = jdbc.queryForObject("SELECT author_id FROM forum_post WHERE id=1", Long.class);
        var before = jdbc.queryForMap("SELECT board_id,title,body FROM forum_post WHERE id=1");
        long board = jdbc.queryForObject("SELECT id FROM forum_board WHERE code='study'", Long.class);
        doThrow(new IllegalStateException("scope update failure")).when(reports).moveScope(1L, board);
        mvc.perform(put("/api/v1/posts/1").with(user(Long.toString(author))).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("title", "移动失败", "body", "回滚内容", "boardId", board, "campus", "JIADING"))))
                .andExpect(status().isInternalServerError());
        assertThat(jdbc.queryForMap("SELECT board_id,title,body FROM forum_post WHERE id=1")).isEqualTo(before);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void failedEvidenceWriteRollsBackTheReport() throws Exception {
        int before = count("moderation_report");
        int evidence = count("moderation_evidence");
        doThrow(new IllegalStateException("simulated evidence failure")).when(reports)
                .insertEvidence(anyLong(), isNull(), anyString(), any());
        mvc.perform(submit(1004, publicInput("POST", 1))).andExpect(status().isInternalServerError());
        assertThat(count("moderation_report")).isEqualTo(before);
        assertThat(count("moderation_evidence")).isEqualTo(evidence);
    }
}
