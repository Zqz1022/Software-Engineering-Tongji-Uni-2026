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
    @Autowired org.mybatis.spring.SqlSessionTemplate sqlSession;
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
                .andExpect(jsonPath("$.targetAuthorId").doesNotExist())
                .andExpect(jsonPath("$.messages").doesNotExist())
                .andReturn().getResponse().getContentAsString());
    }
    int count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class); }
    long message(long actor, long conversation, String body) {
        return chat.send(actor, conversation, UUID.randomUUID().toString(), body).id();
    }

    @Test
    void pendingPublicReportsBlockOnlyTheSameReporterAndContentType() throws Exception {
        for (String type : List.of("POST", "COMMENT")) {
            create(1004, publicInput(type, 1));
            int before = count("moderation_report");
            int evidence = count("moderation_evidence");
            // Changing the reason is still a duplicate. Post 1 and comment 1 are distinct targets.
            mvc.perform(submit(1004, Map.of("targetType", type, "targetId", 1, "reason", "不同理由")))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORT_ALREADY_PENDING"));
            assertThat(count("moderation_report")).isEqualTo(before);
            assertThat(count("moderation_evidence")).isEqualTo(evidence);
            create(1003, publicInput(type, 1));
        }
    }

    @Test
    void anyPendingMessageOverlapRejectsTheWholeSelectionWithoutConsumingNewMessages() throws Exception {
        long conversation = chat.open(1001, 1004).id();
        long first = message(1001, conversation, "已举报主消息");
        long shared = message(1001, conversation, "已举报的非主消息");
        long fresh = message(1001, conversation, "未举报消息");
        create(1004, messages(first, List.of(first, shared)));
        int before = count("moderation_report");
        int evidence = count("moderation_evidence");
        for (var input : List.of(messages(fresh, List.of(fresh, shared)),
                messages(shared, List.of(shared, first)), messages(first, List.of(first)))) {
            mvc.perform(submit(1004, input)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("REPORT_ALREADY_PENDING"));
        }
        assertThat(count("moderation_report")).isEqualTo(before);
        assertThat(count("moderation_evidence")).isEqualTo(evidence);
        create(1004, messages(fresh, List.of(fresh)));
    }

    @Test
    void endedReportsAllowResubmissionWithoutDeletingTheOriginalEvidence() throws Exception {
        long conversation = chat.open(1001, 1004).id();
        long messageId = message(1001, conversation, "允许重新举报");
        for (var input : List.of(publicInput("POST", 1), publicInput("COMMENT", 1),
                messages(messageId, List.of(messageId)))) {
            long id = create(1004, input).get("id").asLong();
            for (String state : List.of("WITHDRAWN", "RESOLVED", "REJECTED")) {
                if (state.equals("WITHDRAWN")) {
                    mvc.perform(post("/api/v1/reports/" + id + "/withdrawal").with(user("1004")).with(csrf()))
                            .andExpect(status().isOk());
                } else {
                    jdbc.update("UPDATE moderation_report SET status=?,resolved_at=UTC_TIMESTAMP(3) WHERE id=?", state, id);
                    sqlSession.clearCache(); // Simulate a new request after an administrator's update.
                }
                long next = create(1004, input).get("id").asLong();
                assertThat(next).isNotEqualTo(id);
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM moderation_evidence WHERE report_id=?", Integer.class, id))
                        .isEqualTo(1);
                id = next;
            }
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"POST", "COMMENT", "MESSAGE"})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentOverlappingSubmissionsCreateExactlyOneReport(String type) throws Exception {
        var sent = new java.util.ArrayList<Long>();
        var created = new java.util.concurrent.ConcurrentLinkedQueue<Long>();
        var left = publicInput(type, 1);
        var right = publicInput(type, 1);
        if (type.equals("MESSAGE")) {
            long conversation = chat.open(1001, 1004).id();
            for (int i = 0; i < 3; i++) sent.add(message(1001, conversation, "并发证据" + i));
            // Different primary IDs: the overlap is only in each request's additional evidence.
            left = messages(sent.get(0), List.of(sent.get(0), sent.get(1)));
            right = messages(sent.get(2), List.of(sent.get(2), sent.get(1)));
        }
        int before = count("moderation_report");
        int evidenceBefore = count("moderation_evidence");
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var ready = new java.util.concurrent.CountDownLatch(2);
            var start = new java.util.concurrent.CountDownLatch(1);
            var tasks = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (var input : List.of(left, right)) {
                tasks.add(pool.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                    var response = mvc.perform(submit(1004, input)).andReturn().getResponse();
                    var body = json.readTree(response.getContentAsString());
                    if (response.getStatus() == 201) created.add(body.get("id").asLong());
                    else assertThat(body.get("code").asString()).isEqualTo("REPORT_ALREADY_PENDING");
                    return response.getStatus();
                }));
            }
            assertThat(ready.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(tasks.get(0).get(10, java.util.concurrent.TimeUnit.SECONDS),
                    tasks.get(1).get(10, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
            assertThat(count("moderation_report")).isEqualTo(before + 1);
            assertThat(count("moderation_evidence")).isEqualTo(evidenceBefore + (type.equals("MESSAGE") ? 2 : 1));
        } finally {
            for (long id : created) {
                jdbc.update("DELETE FROM moderation_evidence WHERE report_id=?", id);
                jdbc.update("DELETE FROM moderation_report WHERE id=?", id);
            }
            for (long id : sent) {
                jdbc.update("DELETE FROM chat_outbox WHERE message_id=?", id);
                jdbc.update("DELETE FROM chat_message WHERE id=?", id);
            }
        }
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
        var after = json.readTree(detail.getContentAsString());
        assertThat(after.get("reason")).isEqualTo(post.get("reason"));
        assertThat(after.get("targetUrl").isNull()).isTrue();
        assertThat(after.get("targetLabel").asString()).isEqualTo("原帖子已不可查看");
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
    void selectedMessagesAreCompleteChronologicalAndOnlyReadableByTheirReporter() throws Exception {
        long conversation = chat.open(1001, 1004).id();
        long first = message(1001, conversation, "首条消息");
        for (int i = 0; i < 55; i++) message(1001, conversation, "未选择的上下文" + i);
        long last = message(1001, conversation, "末条消息");
        var report = create(1004, messages(last, List.of(last, first)));
        long id = report.get("id").asLong();
        assertThat(report.get("targetLabel").asString()).isEqualTo("首条消息等2条私信");
        assertThat(report.get("targetUrl").asString()).isEqualTo("/chat/" + conversation + "?reportId=" + id + "#message-" + first);
        String name = jdbc.queryForObject("SELECT display_name FROM app_user WHERE id=1001", String.class);
        assertThat(report.get("targetAuthorName").asString()).isEqualTo(name);
        String path = "/api/v1/reports/" + id + "/messages";
        chat.block(1004, 1001, true);
        mvc.perform(get(path).with(user("1004"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(conversation))
                .andExpect(jsonPath("$.senderId").value(1001))
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.messages[0].id").value(first))
                .andExpect(jsonPath("$.messages[1].id").value(last))
                .andExpect(jsonPath("$.messages[0].body").value("首条消息"))
                .andExpect(jsonPath("$.messages[1].body").value("末条消息"));
        for (String actor : List.of("1001", "1003")) {
            mvc.perform(get(path).with(user(actor))).andExpect(status().isNotFound());
        }
        mvc.perform(get("/api/v1/reports/9007199254740991/messages").with(user("1004"))).andExpect(status().isNotFound());
        long publicId = create(1004, publicInput("POST", 1)).get("id").asLong();
        mvc.perform(get("/api/v1/reports/" + publicId + "/messages").with(user("1004"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/reports/" + id + "/withdrawal").with(user("1004")).with(csrf())).andExpect(status().isOk());
        mvc.perform(get(path).with(user("1004"))).andExpect(status().isOk());
        mvc.perform(delete("/api/v1/reports/" + id).with(user("1004")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get(path).with(user("1004"))).andExpect(status().isNotFound());
    }

    @Test
    void titlesResolveTrustedAuthorsForPostsAndCommentsIncludingUnavailableContent() throws Exception {
        var post = create(1004, publicInput("POST", 1));
        var comment = create(1004, publicInput("COMMENT", 1));
        for (var item : List.of(post, comment)) {
            String table = "POST".equals(item.get("targetType").asString()) ? "forum_post" : "forum_comment";
            String name = jdbc.queryForObject("SELECT u.display_name FROM app_user u JOIN " + table
                    + " c ON c.author_id=u.id WHERE c.id=1", String.class);
            assertThat(item.get("targetAuthorName").asString()).isEqualTo(name);
        }
        jdbc.update("UPDATE app_user SET display_name='新昵称' WHERE id=(SELECT author_id FROM forum_post WHERE id=1)");
        jdbc.update("UPDATE forum_post SET visibility='HIDDEN' WHERE id=1");
        sqlSession.clearCache();
        mvc.perform(get("/api/v1/reports/" + post.get("id").asLong()).with(user("1004")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.targetAuthorName").value("新昵称"))
                .andExpect(jsonPath("$.targetUrl").isEmpty());
        mvc.perform(get("/api/v1/reports").with(user("1004")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.id == " + post.get("id").asLong() + ")].targetAuthorName")
                        .value(org.hamcrest.Matchers.contains("新昵称")));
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
        for (String path : List.of("/api/v1/reports", "/api/v1/reports/" + id, "/api/v1/reports/" + id + "/messages")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1004");
        sqlSession.clearCache(); // Simulate a new HTTP request after changing account status through JDBC.
        mvc.perform(submit(1004, publicInput("POST", 1))).andExpect(status().isForbidden());
        for (String path : List.of("/api/v1/reports", "/api/v1/reports/" + id, "/api/v1/reports/" + id + "/messages")) {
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
    void withdrawsOnlyOwnPendingReportsAndDeletionHidesHistoryButKeepsEvidence() throws Exception {
        long id = create(1004, publicInput("POST", 1)).get("id").asLong();
        String path = "/api/v1/reports/" + id;
        mvc.perform(delete(path).with(user("1004")).with(csrf())).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REPORT_STILL_OPEN"));
        for (String actor : List.of("1001", "1003")) {
            mvc.perform(post(path + "/withdrawal").with(user(actor)).with(csrf())).andExpect(status().isNotFound());
            mvc.perform(delete(path).with(user(actor)).with(csrf())).andExpect(status().isNotFound());
        }
        var result = mvc.perform(post(path + "/withdrawal").with(user("1004")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("WITHDRAWN"))
                .andExpect(jsonPath("$.withdrawnAt").isString()).andExpect(jsonPath("$.resolvedAt").isEmpty())
                .andReturn().getResponse().getContentAsString();
        var again = mvc.perform(post(path + "/withdrawal").with(user("1004")).with(csrf()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(again)).isEqualTo(json.readTree(result));
        for (int repeat = 0; repeat < 2; repeat++) {
            mvc.perform(delete(path).with(user("1004")).with(csrf())).andExpect(status().isNoContent());
        }
        mvc.perform(get(path).with(user("1004"))).andExpect(status().isNotFound());
        mvc.perform(post(path + "/withdrawal").with(user("1004")).with(csrf())).andExpect(status().isNotFound());
        var page = json.readTree(mvc.perform(get("/api/v1/reports").with(user("1004")))
                .andReturn().getResponse().getContentAsString());
        for (var item : page.get("items")) assertThat(item.get("id").asLong()).isNotEqualTo(id);
        assertThat(jdbc.queryForObject("SELECT status FROM moderation_report WHERE id=?", String.class, id)).isEqualTo("WITHDRAWN");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM moderation_evidence WHERE report_id=?", Long.class, id)).isEqualTo(1);
    }

    @Test
    void resolvedAndRejectedRecordsCanBeDeletedButNeverWithdrawn() throws Exception {
        for (String state : List.of("RESOLVED", "REJECTED")) {
            long id = create(1004, publicInput("COMMENT", 1)).get("id").asLong();
            jdbc.update("UPDATE moderation_report SET status=?,resolved_at=UTC_TIMESTAMP(3),resolution_reason='核实完成' WHERE id=?", state, id);
            String path = "/api/v1/reports/" + id;
            mvc.perform(post(path + "/withdrawal").with(user("1004")).with(csrf())).andExpect(status().isConflict());
            mvc.perform(delete(path).with(user("1004")).with(csrf())).andExpect(status().isNoContent());
            assertThat(jdbc.queryForObject("SELECT status FROM moderation_report WHERE id=?", String.class, id)).isEqualTo(state);
            assertThat(jdbc.queryForObject("SELECT resolution_reason FROM moderation_report WHERE id=?", String.class, id)).isEqualTo("核实完成");
        }
    }

    @Test
    void withdrawalAndDeletionRequireCsrfAndActiveSession() throws Exception {
        long id = create(1004, publicInput("POST", 1)).get("id").asLong();
        String path = "/api/v1/reports/" + id;
        for (var request : List.of(post(path + "/withdrawal"), delete(path))) {
            mvc.perform(request.with(csrf())).andExpect(status().isUnauthorized());
        }
        for (var request : List.of(post(path + "/withdrawal"), delete(path))) {
            mvc.perform(request.with(user("1004"))).andExpect(status().isForbidden());
        }
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1004");
        sqlSession.clearCache(); // Simulate a new HTTP request after changing account status through JDBC.
        for (var request : List.of(post(path + "/withdrawal"), delete(path))) {
            mvc.perform(request.with(user("1004")).with(csrf())).andExpect(status().isForbidden());
        }
    }

    @Test
    void targetLinksLocateCurrentCommentPageAndOnlyTheReceivedMessage() throws Exception {
        for (int i=0; i<22; i++) jdbc.update("""
                INSERT INTO forum_comment(post_id,author_id,body,created_at,updated_at)
                VALUES(1,1001,'较早的评论','2000-01-01','2000-01-01')
                """);
        var comment = create(1004, publicInput("COMMENT", 1));
        assertThat(comment.get("targetUrl").asString()).isEqualTo("/posts/1?commentPage=2#comment-1");
        jdbc.update("UPDATE forum_comment SET visibility='HIDDEN' WHERE body='较早的评论' AND post_id=1");
        sqlSession.clearCache(); // Emulate a new HTTP transaction after changing fixtures through JDBC.
        mvc.perform(get("/api/v1/reports/" + comment.get("id").asLong()).with(user("1004")))
                .andExpect(jsonPath("$.targetUrl").value("/posts/1?commentPage=1#comment-1"));
        long conversation = chat.open(1001, 1004).id();
        long messageId = message(1001, conversation, "目标消息");
        var report = create(1004, messages(messageId, List.of(messageId)));
        assertThat(report.get("targetLabel").asString()).isEqualTo("目标消息等1条私信");
        assertThat(report.get("targetUrl").asString()).isEqualTo("/chat/" + conversation + "?reportId=" + report.get("id").asLong() + "#message-" + messageId);
        mvc.perform(get("/api/v1/reports/" + report.get("id").asLong()).with(user("1003"))).andExpect(status().isNotFound());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void withdrawalAndResolutionCannotBothWinThePendingState() throws Exception {
        long id = create(1004, publicInput("POST", 1)).get("id").asLong();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            var withdraw = pool.submit(() -> {
                start.await();
                return mvc.perform(post("/api/v1/reports/" + id + "/withdrawal").with(user("1004")).with(csrf()))
                        .andReturn().getResponse().getStatus();
            });
            // Governance uses the same OPEN precondition under a report lock.
            var resolve = pool.submit(() -> {
                start.await();
                return jdbc.update("UPDATE moderation_report SET status='RESOLVED',resolved_at=UTC_TIMESTAMP(3) WHERE id=? AND status='OPEN'", id);
            });
            start.countDown();
            int http = withdraw.get(10, java.util.concurrent.TimeUnit.SECONDS);
            int resolved = resolve.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(http).isIn(200,409);
            assertThat(resolved).isEqualTo(http == 200 ? 0 : 1);
            assertThat(jdbc.queryForObject("SELECT status FROM moderation_report WHERE id=?", String.class, id))
                    .isEqualTo(http == 200 ? "WITHDRAWN" : "RESOLVED");
        } finally {
            jdbc.update("DELETE FROM moderation_evidence WHERE report_id=?", id);
            jdbc.update("DELETE FROM moderation_report WHERE id=?", id);
        }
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
