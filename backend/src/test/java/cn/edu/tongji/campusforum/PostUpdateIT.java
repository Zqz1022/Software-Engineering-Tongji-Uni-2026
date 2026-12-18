package cn.edu.tongji.campusforum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.tongji.campusforum.forum.api.PostMoved;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@Import(PostUpdateIT.ScopeListener.class)
class PostUpdateIT {
    private static final String PATH = "/api/v1/posts/{id}";
    private static final String INPUT = """
            {"boardId":2,"campus":"HUXI","title":"　新标题 😀 ","body":"  新正文\\n<b>第二行</b>  "}
            """;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @MockitoSpyBean ScopeListener listener;

    // Stand in for moderation and verify that a listener sees the move before commit.
    static class ScopeListener {
        @Autowired JdbcTemplate jdbc;

        @EventListener
        public void moved(PostMoved event) {
            assertThat(jdbc.queryForObject("SELECT board_id FROM forum_post WHERE id=?",
                    Long.class, event.postId())).isEqualTo(event.newBoardId());
        }
    }

    private MockHttpServletRequestBuilder edit(long id, String content) {
        return put(PATH, id).with(user("1002")).with(csrf()).contentType("application/json").content(content);
    }

    private Map<String, Object> original() {
        return jdbc.queryForMap("SELECT * FROM forum_post WHERE id=1");
    }

    @Test
    void movesVisiblePostWithoutChangingItsAuthorTimeOrDiscussion() throws Exception {
        jdbc.update("UPDATE forum_post SET comments_enabled=FALSE, created_at='2000-01-01' WHERE id=1");
        var before = original();
        var response = mvc.perform(edit(1, INPUT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.title").value("新标题 😀"))
                .andExpect(jsonPath("$.body").value("  新正文\n<b>第二行</b>  "))
                .andExpect(jsonPath("$.boardId").value(2))
                .andExpect(jsonPath("$.campus").value("HUXI"))
                .andExpect(jsonPath("$.author.id").value(1002))
                .andExpect(jsonPath("$.commentCount").value(2))
                .andExpect(jsonPath("$.commentsEnabled").value(false))
                .andExpect(jsonPath("$.permissions.canEdit").value(true))
                .andExpect(jsonPath("$.permissions.canComment").value(false))
                .andReturn().getResponse();
        var saved = json.readTree(response.getContentAsString());
        assertThat(saved.get("excerpt")).isEqualTo(saved.get("body"));
        assertThat(original().get("created_at")).isEqualTo(before.get("created_at"));
        assertThat(Instant.parse(saved.get("updatedAt").asString()))
                .isAfter(Instant.parse(saved.get("createdAt").asString()));
        verify(listener).moved(new PostMoved(1, 2));
        var refreshed = mvc.perform(get(PATH, 1).with(user("1002")))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(json.readTree(refreshed.getContentAsString())).isEqualTo(saved);
        mvc.perform(get("/api/v1/posts").with(user("1003")).param("boardId", "1"))
                .andExpect(jsonPath("$.items[?(@.id == 1)]").isEmpty());
        mvc.perform(get("/api/v1/posts").with(user("1003")).param("boardId", "2").param("campus", "HUXI"))
                .andExpect(jsonPath("$.items[?(@.id == 1)].title").value(contains("新标题 😀")))
                .andExpect(jsonPath("$.items[?(@.id == 1)].excerpt").value(contains(saved.get("body").asString())))
                .andExpect(jsonPath("$.items[?(@.id == 1)].commentCount").value(contains(2)));
    }

    @Test
    void lastSuccessfulSaveWinsOnTheSameBoardWithoutPublishingAMove() throws Exception {
        String sameBoard = INPUT.replace("\"boardId\":2", "\"boardId\":1");
        mvc.perform(edit(1, sameBoard)).andExpect(status().isOk());
        mvc.perform(edit(1, sameBoard.replace("新标题", "最终标题"))).andExpect(status().isOk());
        mvc.perform(get(PATH, 1).with(user("1003"))).andExpect(jsonPath("$.title").value("最终标题 😀"))
                .andExpect(jsonPath("$.permissions.canEdit").value(false));
        verifyNoInteractions(listener);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousMovesByTheAuthorCommitWholeVersions() throws Exception {
        var created = mvc.perform(post("/api/v1/posts").with(user("1002")).with(csrf())
                        .contentType("application/json").content(INPUT))
                .andExpect(status().isCreated()).andReturn().getResponse();
        long id = json.readTree(created.getContentAsString()).get("id").asLong();
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var results = List.of(1, 3).stream().map(board -> pool.submit(() -> {
                String version = "版本" + board;
                String body = json.writeValueAsString(Map.of("title", version, "body", version,
                        "boardId", board, "campus", "HUXI"));
                start.await(10, TimeUnit.SECONDS);
                mvc.perform(edit(id, body)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.boardId").value(board))
                        .andExpect(jsonPath("$.title").value(version))
                        .andExpect(jsonPath("$.body").value(version));
                return board;
            })).toList();
            for (var result : results) {
                int board = result.get(15, TimeUnit.SECONDS);
                verify(listener).moved(new PostMoved(id, board));
            }
            var row = jdbc.queryForMap("SELECT board_id, title, body FROM forum_post WHERE id=?", id);
            assertThat(row.get("board_id")).isIn(1L, 3L);
            assertThat(row.get("title")).isEqualTo("版本" + row.get("board_id"));
            assertThat(row.get("body")).isEqualTo(row.get("title"));
        } finally {
            jdbc.update("DELETE FROM forum_post WHERE id=?", id);
        }
    }

    @Test
    void deniesAnotherUserAnonymousMissingCsrfAndRestrictedAuthor() throws Exception {
        var before = original();
        mvc.perform(put(PATH, 1).with(csrf()).contentType("application/json").content(INPUT))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(PATH, 1).with(user("1002")).contentType("application/json").content(INPUT))
                .andExpect(status().isForbidden());
        mvc.perform(put(PATH, 1).with(user("1003")).with(csrf()).contentType("application/json").content(INPUT))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1002");
        mvc.perform(edit(1, INPUT)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        assertThat(original()).isEqualTo(before);
        verifyNoInteractions(listener);
    }

    @Test
    void invalidInputsAndForgedMetadataLeaveTheOriginalIntact() throws Exception {
        var before = original();
        for (String bad : new String[]{"{}", INPUT.replace("新标题 😀", ""), INPUT.replace("新标题", "😀".repeat(121)),
                INPUT.replace("新正文\\n<b>第二行</b>", "　"), INPUT.replace("新正文", "字".repeat(20001)),
                INPUT.replace("HUXI", "UNKNOWN"), INPUT.replace(":2,", ":1.5,"),
                INPUT.replace("}", ",\"authorId\":1003}"), INPUT.replace("}", ",\"createdAt\":\"2000-01-01\"}"),
                INPUT.replace("}", ",\"commentsEnabled\":false}")}) {
            mvc.perform(edit(1, bad)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        for (long id : new long[]{0, -1, 9007199254740992L}) {
            mvc.perform(edit(id, INPUT)).andExpect(status().isBadRequest());
        }
        mvc.perform(edit(1, INPUT.replace(":2,", ":999999,"))).andExpect(status().isNotFound());
        mvc.perform(edit(999999, INPUT)).andExpect(status().isNotFound());
        assertThat(original()).isEqualTo(before);
        verifyNoInteractions(listener);
    }

    @ParameterizedTest
    @ValueSource(strings = {"UPDATE forum_post SET visibility='HIDDEN' WHERE id=1",
            "UPDATE forum_post SET visibility='DELETED' WHERE id=1",
            "UPDATE forum_board SET enabled=FALSE WHERE id=1",
            "UPDATE forum_board SET enabled=FALSE WHERE id=2"})
    void rejectsUnavailablePostsAndBoards(String change) throws Exception {
        jdbc.update(change);
        var before = original();
        mvc.perform(edit(1, INPUT)).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(original()).isEqualTo(before);
        verifyNoInteractions(listener);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void listenerFailureRollsBackAllFieldsAndTimestamp() throws Exception {
        var before = original();
        var move = new PostMoved(1, 2);
        doThrow(new IllegalStateException("scope update failed")).when(listener).moved(move);
        mvc.perform(edit(1, INPUT)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        verify(listener).moved(move);
        assertThat(original()).isEqualTo(before);
    }

    @Test
    void rechecksVisibilityUnderLockAfterAnotherTransactionHidesThePost() throws Exception {
        var before = original();
        try (var pool = Executors.newSingleThreadExecutor()) {
            pool.submit(() -> jdbc.update("UPDATE forum_post SET visibility='HIDDEN' WHERE id=1"))
                    .get(10, TimeUnit.SECONDS);
            mvc.perform(edit(1, INPUT)).andExpect(status().isNotFound());
            verifyNoInteractions(listener);
        } finally {
            TestTransaction.end();
            jdbc.update("UPDATE forum_post SET visibility=? WHERE id=1", before.get("visibility"));
        }
        assertThat(original()).isEqualTo(before);
    }
}
