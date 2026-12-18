package cn.edu.tongji.campusforum.forum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.tongji.campusforum.user.api.Campus;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ContentDeletionIT {
    private static final String POSTS = "/api/v1/posts";
    private static final String COMMENTS = "/api/v1/comments";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PostService posts;

    private void remove(String path, String actor) throws Exception {
        mvc.perform(delete(path).with(user(actor)).with(csrf()))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
    }

    @Test
    void removesOnlyThePostFromPublicReadsAndPreservesTheOriginalRows() throws Exception {
        var original = jdbc.queryForMap("SELECT * FROM forum_post WHERE id=1");
        var replies = jdbc.queryForList("SELECT * FROM forum_comment WHERE post_id=1 ORDER BY id");
        remove(POSTS + "/1", "1002");
        var deleted = jdbc.queryForMap("SELECT * FROM forum_post WHERE id=1");
        assertThat(deleted).containsEntry("visibility", "DELETED");
        original.keySet().removeAll(List.of("visibility", "updated_at"));
        assertThat(deleted).containsAllEntriesOf(original);
        remove(POSTS + "/1", "1002");
        assertThat(jdbc.queryForMap("SELECT * FROM forum_post WHERE id=1")).isEqualTo(deleted);
        assertThat(jdbc.queryForList("SELECT * FROM forum_comment WHERE post_id=1 ORDER BY id")).isEqualTo(replies);

        for (String actor : new String[]{"1002", "1003"}) {
            mvc.perform(get(POSTS).param("boardId", "1").with(user(actor)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.id == 1)]").isEmpty());
            mvc.perform(get(POSTS).param("keyword", "校园自习室预约工具").with(user(actor)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
            mvc.perform(get(POSTS + "/1").with(user(actor))).andExpect(status().isNotFound());
            mvc.perform(get(POSTS + "/1/comments").with(user(actor))).andExpect(status().isNotFound());
            mvc.perform(get(POSTS + "/5").with(user(actor))).andExpect(status().isOk());
        }
        mvc.perform(post(POSTS + "/1/comments").with(user("1003")).with(csrf())
                .contentType("application/json").content("{\"body\":\"迟到的评论\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void removesOnlyTheAuthorsCommentAndUpdatesAllCountsEvenWhenCommentingIsClosed() throws Exception {
        jdbc.update("UPDATE forum_post SET comments_enabled=FALSE WHERE id=1");
        var original = jdbc.queryForMap("SELECT * FROM forum_comment WHERE id=2");
        remove(COMMENTS + "/2", "1002");
        var deleted = jdbc.queryForMap("SELECT * FROM forum_comment WHERE id=2");
        assertThat(deleted).containsEntry("visibility", "DELETED");
        original.keySet().removeAll(List.of("visibility", "updated_at"));
        assertThat(deleted).containsAllEntriesOf(original);
        remove(COMMENTS + "/2", "1002");
        assertThat(jdbc.queryForMap("SELECT * FROM forum_comment WHERE id=2")).isEqualTo(deleted);
        mvc.perform(get(POSTS + "/1/comments").with(user("1001")))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[*].id").value(contains(1)));
        mvc.perform(get(POSTS + "/1").with(user("1002"))).andExpect(jsonPath("$.commentCount").value(1));
        mvc.perform(get(POSTS).with(user("1003")))
                .andExpect(jsonPath("$.items[?(@.id == 1)].commentCount").value(contains(1)));
        mvc.perform(get(POSTS + "/2/comments").with(user("1002")))
                .andExpect(jsonPath("$.items[*].id").value(contains(3)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"HIDDEN", "DELETED"})
    void allowsDeletionOfKnownHiddenContentWithoutRestoringItOrRequiringAVisibleParent(String state)
            throws Exception {
        jdbc.update("UPDATE forum_post SET visibility=? WHERE id=1", state);
        jdbc.update("UPDATE forum_comment SET visibility='HIDDEN' WHERE id=1");
        remove(COMMENTS + "/1", "1001");
        remove(COMMENTS + "/2", "1002");
        remove(POSTS + "/1", "1002");
        assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=1", String.class))
                .isEqualTo("DELETED");
        assertThat(jdbc.queryForList("SELECT visibility FROM forum_comment WHERE post_id=1", String.class))
                .containsExactly("DELETED", "DELETED");
        mvc.perform(get(POSTS + "/1/comments").with(user("1001"))).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @CsvSource({"posts,1002,1001", "comments,1001,1002"})
    void checksTheSessionAndOwnershipEvenForRetries(String resource, String author, String other) throws Exception {
        String path = "/api/v1/" + resource + "/1";
        mvc.perform(delete(path).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(delete(path).with(user(author))).andExpect(status().isForbidden());
        // The post author has no special authority over somebody else's reply.
        mvc.perform(delete(path).with(user(other)).with(csrf()).param("authorId", author))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(POSTS + "/1/comments").with(user("1003")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
        remove(path, author);
        mvc.perform(delete(path).with(user(other)).with(csrf()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @ParameterizedTest
    @CsvSource({"posts,1002", "comments,1001"})
    void rejectsRestrictedAuthorsBeforeDeleting(String resource, String author) throws Exception {
        String path = "/api/v1/" + resource + "/1";
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=?", author);
        mvc.perform(delete(path).with(user(author)).with(csrf()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        mvc.perform(get(POSTS + "/1/comments").with(user("1003")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {POSTS, COMMENTS})
    void distinguishesInvalidIdsAndMissingRows(String path) throws Exception {
        for (String id : new String[]{"abc", "0", "-1", "9007199254740992"}) {
            mvc.perform(delete(path + "/" + id).with(user("1001")).with(csrf()))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        mvc.perform(delete(path + "/9007199254740991").with(user("1001")).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void twoConcurrentRequestsBothSucceedAndLeaveOneDeletedRow() throws Exception {
        var post = posts.create(1001, new PostInput("并发删除", "只删除一次", 1L, Campus.JIADING));
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Void> request = () -> {
                start.await();
                remove(POSTS + "/" + post.id(), "1001");
                return null;
            };
            var first = pool.submit(request);
            var second = pool.submit(request);
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
            assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=?", String.class, post.id()))
                    .isEqualTo("DELETED");
        } finally {
            jdbc.update("DELETE FROM forum_post WHERE id=?", post.id());
        }
    }
}
