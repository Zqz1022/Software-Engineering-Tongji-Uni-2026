package cn.edu.tongji.campusforum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
class CommentCreateIT {
    private static final String COMMENTS = "/api/v1/posts/{id}/comments";
    private static final String VALID = "{\"body\":\"我也参加\"}";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @MockitoSpyBean MembershipReader membership;

    private MockHttpServletRequestBuilder comment(String id, String input) {
        return post(COMMENTS, id).with(user("1004")).with(csrf()).contentType("application/json").content(input);
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM forum_comment", Integer.class);
    }

    @Test
    void publishesAsTheSessionUserAndMatchesHistoryDetailAndBoardCounts() throws Exception {
        int before = count();
        jdbc.update("UPDATE app_user SET display_name='评论者',campus='HUXI' WHERE id=1004");
        jdbc.update("INSERT INTO membership_entitlement VALUES (1004,'2099-01-01',NULL,UTC_TIMESTAMP(3))");
        jdbc.update("UPDATE forum_comment SET visibility='HIDDEN' WHERE id=1");
        jdbc.update("UPDATE forum_comment SET created_at='2000-01-01' WHERE id=2");
        String body = " <b>\n" + "😀".repeat(1994) + " ";
        var result = mvc.perform(comment("1", json.writeValueAsString(Map.of("body", body))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.postId").value(1))
                .andExpect(jsonPath("$.author.id").value(1004))
                .andExpect(jsonPath("$.author.displayName").value("评论者"))
                .andExpect(jsonPath("$.author.campus").value("HUXI"))
                .andExpect(jsonPath("$.author.membership.goldName").value(true))
                .andExpect(jsonPath("$.author.status").doesNotExist())
                .andExpect(jsonPath("$.body").value(body))
                .andExpect(jsonPath("$.canDelete").value(true))
                .andExpect(jsonPath("$.canReport").value(false))
                .andReturn().getResponse();
        var saved = json.readTree(result.getContentAsString());
        assertThat(count()).isEqualTo(before + 1);
        assertThat(Instant.parse(saved.get("createdAt").asString())).isCloseTo(Instant.now(),
                within(10, ChronoUnit.SECONDS));
        var history = mvc.perform(get(COMMENTS, 1).with(user("1004")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andReturn().getResponse();
        assertThat(json.readTree(history.getContentAsString()).get("items").get(1)).isEqualTo(saved);
        mvc.perform(get(COMMENTS, 1).with(user("1002")))
                .andExpect(jsonPath("$.items[1].canDelete").value(false))
                .andExpect(jsonPath("$.items[1].canReport").value(true));
        mvc.perform(get("/api/v1/posts/1").with(user("1002"))).andExpect(jsonPath("$.commentCount").value(2));
        mvc.perform(get("/api/v1/posts").param("boardId", "1").with(user("1002")))
                .andExpect(jsonPath("$.items[?(@.id == 1)].commentCount").value(contains(2)));
    }

    @Test
    void rejectsInvalidTextIdsAndForgedMetadataWithoutWriting() throws Exception {
        int before = count();
        for (String input : new String[]{"{}", "{\"body\":null}", "{\"body\":123}", "{\"body\":\"\"}",
                "{\"body\":\"　 \\n\"}", "{\"body\":\"" + "😀".repeat(2001) + "\"}",
                "{\"body\":\"好\",\"authorId\":1002}", "{\"body\":\"好\",\"postId\":2}",
                "{\"body\":\"好\",\"createdAt\":\"2000-01-01T00:00:00Z\"}"}) {
            mvc.perform(comment("1", input)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        for (String id : new String[]{"0", "-1", "abc", "9007199254740992"}) {
            mvc.perform(comment(id, VALID)).andExpect(status().isBadRequest());
        }
        assertThat(count()).isEqualTo(before);
    }

    @Test
    void refusesAnonymousMissingCsrfAndRestrictedAuthors() throws Exception {
        int before = count();
        mvc.perform(post(COMMENTS, 1).with(csrf()).contentType("application/json").content(VALID))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(COMMENTS, 1).with(user("1004")).contentType("application/json").content(VALID))
                .andExpect(status().isForbidden());
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1004");
        mvc.perform(comment("1", VALID)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        assertThat(count()).isEqualTo(before);
    }

    @Test
    void hidesInaccessibleParentsAndDistinguishesClosedComments() throws Exception {
        int before = count();
        jdbc.update("UPDATE forum_post SET comments_enabled=FALSE WHERE id IN (1,2)");
        jdbc.update("UPDATE forum_post SET visibility='HIDDEN' WHERE id=2");
        jdbc.update("UPDATE forum_post SET visibility='DELETED' WHERE id=3");
        jdbc.update("UPDATE forum_board SET enabled=FALSE WHERE code='study'");
        for (String id : new String[]{"2", "3", "4", "999999"}) {
            mvc.perform(comment(id, VALID)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
        mvc.perform(comment("1", VALID)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMENTS_CLOSED"));
        assertThat(count()).isEqualTo(before);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rollsBackTheInsertIfAuthorEnrichmentFails() throws Exception {
        int before = count();
        doThrow(new IllegalStateException("test failure")).when(membership).get(eq(1004L), any());
        mvc.perform(comment("1", VALID)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        assertThat(count()).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"VISIBLE,false,409,COMMENTS_CLOSED", "DELETED,true,404,NOT_FOUND"})
    void locksTheCurrentParentEvenWhenTheTransactionSnapshotAllowsComments(
            String visibility, boolean enabled, int expected, String code) throws Exception {
        int before = count();
        // The writer's repeatable-read snapshot predates the change committed by a second connection.
        assertThat(jdbc.queryForObject("""
                SELECT comments_enabled FROM forum_post WHERE id=3 AND visibility='VISIBLE'
                """, Boolean.class)).isTrue();
        try (var pool = Executors.newSingleThreadExecutor()) {
            pool.submit(() -> jdbc.update("""
                    UPDATE forum_post SET visibility=?, comments_enabled=? WHERE id=3
                    """, visibility, enabled)).get(10, TimeUnit.SECONDS);
            mvc.perform(comment("3", VALID)).andExpect(status().is(expected))
                    .andExpect(jsonPath("$.code").value(code));
            assertThat(count()).isEqualTo(before);
        } finally {
            TestTransaction.end();
            jdbc.update("UPDATE forum_post SET visibility='VISIBLE',comments_enabled=TRUE WHERE id=3");
        }
    }
}
