package cn.edu.tongji.campusforum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PostCreateIT {
    private static final String POSTS = "/api/v1/posts";
    private static final String VALID = """
            {"boardId":1,"campus":"JIADING","title":"标题","body":"正文"}
            """;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired SqlSession sql;
    @Autowired ObjectMapper json;
    @MockitoSpyBean MembershipReader membership;
    private Cookie session;
    private String token;

    @BeforeEach
    void login() throws Exception {
        var before = mvc.perform(get("/api/v1/auth/csrf")).andReturn().getResponse();
        session = mvc.perform(post("/api/v1/dev/session").cookie(before.getCookie("SESSION"))
                .header("X-CSRF-TOKEN", json.readTree(before.getContentAsString()).get("token").asString())
                .contentType("application/json").content("{\"userId\":1004}"))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        var after = mvc.perform(get("/api/v1/auth/csrf").cookie(session)).andReturn().getResponse();
        token = json.readTree(after.getContentAsString()).get("token").asString();
    }

    @AfterEach
    void logout() throws Exception {
        if (session != null) {
            mvc.perform(post("/api/v1/auth/logout").cookie(session).header("X-CSRF-TOKEN", token))
                    .andExpect(status().isNoContent());
        }
    }

    private MockHttpServletRequestBuilder publish(String content) {
        return post(POSTS).cookie(session).header("X-CSRF-TOKEN", token)
                .contentType("application/json").content(content);
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM forum_post", Integer.class);
    }

    @Test
    void createsOneVisiblePostWithSessionAuthorAndReturnsTheStoredDetail() throws Exception {
        jdbc.update("UPDATE app_user SET display_name='发布者', campus='HUXI' WHERE id=1004");
        int before = count();
        String body = " \n" + "😀".repeat(19997) + " ";
        var input = Map.of("boardId", 2, "campus", "HUBEI", "title", "　" + "😀".repeat(120) + " ", "body", body);
        var response = mvc.perform(publish(json.writeValueAsString(input)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("😀".repeat(120)))
                .andExpect(jsonPath("$.body").value(body))
                .andExpect(jsonPath("$.excerpt").value(" \n" + "😀".repeat(198)))
                .andExpect(jsonPath("$.author.id").value(1004))
                .andExpect(jsonPath("$.author.displayName").value("发布者"))
                .andExpect(jsonPath("$.author.campus").value("HUXI"))
                .andExpect(jsonPath("$.author.status").doesNotExist())
                .andExpect(jsonPath("$.author.membership.active").value(false))
                .andExpect(jsonPath("$.boardId").value(2))
                .andExpect(jsonPath("$.campus").value("HUBEI"))
                .andExpect(jsonPath("$.commentCount").value(0))
                .andExpect(jsonPath("$.commentsEnabled").value(true))
                .andExpect(jsonPath("$.permissions.canEdit").value(true))
                .andExpect(jsonPath("$.permissions.canDelete").value(true))
                .andExpect(jsonPath("$.permissions.canComment").value(true))
                .andExpect(jsonPath("$.permissions.canChatWithAuthor").value(false))
                .andReturn().getResponse();
        var post = json.readTree(response.getContentAsString());
        long id = post.get("id").asLong();
        assertThat(count()).isEqualTo(before + 1);
        assertThat(post.get("createdAt")).isEqualTo(post.get("updatedAt"));
        assertThat(Instant.parse(post.get("createdAt").asString())).isCloseTo(Instant.now(),
                within(10, ChronoUnit.SECONDS));
        var read = mvc.perform(get(POSTS + "/" + id).cookie(session))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(json.readTree(read.getContentAsString())).isEqualTo(post);
        mvc.perform(get(POSTS).cookie(session).param("boardId", "2").param("campus", "HUBEI"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value((int) id))
                .andExpect(jsonPath("$.items[0].author.id").value(1004));
    }

    @Test
    void rejectsInvalidAndForgedInputsWithoutCreatingRows() throws Exception {
        int before = count();
        for (String input : new String[]{"{}", VALID.replace("标题", "　 "), VALID.replace("正文", " "),
                VALID.replace("标题", "字".repeat(121)), VALID.replace("正文", "字".repeat(20001)),
                VALID.replace("JIADING", "UNKNOWN"), VALID.replace("\"JIADING\"", "1"),
                VALID.replace("\"标题\"", "123"), VALID.replace(":1,", ":0,"),
                VALID.replace(":1,", ":1.5,"), VALID.replace(":1,", ":\"1\","),
                VALID.replace("}", ",\"authorId\":1001}"), VALID.replace("}", ",\"visibility\":\"HIDDEN\"}")}) {
            mvc.perform(publish(input)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        jdbc.update("UPDATE forum_board SET enabled=FALSE WHERE id=1");
        for (String input : new String[]{VALID, VALID.replace(":1,", ":999999,")}) {
            mvc.perform(publish(input)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
        assertThat(count()).isEqualTo(before);
    }

    @Test
    void deniesAnonymousMissingCsrfAndRestrictedSessions() throws Exception {
        int before = count();
        var csrf = mvc.perform(get("/api/v1/auth/csrf")).andReturn().getResponse();
        mvc.perform(post(POSTS).cookie(csrf.getCookie("SESSION")).contentType("application/json")
                .header("X-CSRF-TOKEN", json.readTree(csrf.getContentAsString()).get("token").asString())
                .content(VALID)).andExpect(status().isUnauthorized());
        mvc.perform(post(POSTS).cookie(session).contentType("application/json").content(VALID))
                .andExpect(status().isForbidden());
        mvc.perform(get(POSTS + "/1")).andExpect(status().isUnauthorized());
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1004");
        // MockMvc calls share this test transaction. Discard MyBatis reads made before the JDBC fixture change.
        sql.clearCache();
        mvc.perform(publish(VALID)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        mvc.perform(get(POSTS + "/1").cookie(session)).andExpect(status().isForbidden());
        assertThat(count()).isEqualTo(before);
    }

    @Test
    void detailChecksVisibilityAndPermissionsOnEachRead() throws Exception {
        mvc.perform(get(POSTS + "/1").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions.canEdit").value(false))
                .andExpect(jsonPath("$.permissions.canDelete").value(false))
                .andExpect(jsonPath("$.permissions.canReport").value(true))
                .andExpect(jsonPath("$.permissions.canChatWithAuthor").value(true));
        jdbc.update("UPDATE forum_post SET comments_enabled=FALSE WHERE id=1");
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1002");
        sql.clearCache();
        mvc.perform(get(POSTS + "/1").cookie(session))
                .andExpect(jsonPath("$.permissions.canComment").value(false))
                .andExpect(jsonPath("$.permissions.canChatWithAuthor").value(false));
        jdbc.update("UPDATE forum_post SET visibility='HIDDEN' WHERE id=1");
        jdbc.update("UPDATE forum_post SET visibility='DELETED' WHERE id=2");
        jdbc.update("UPDATE forum_board SET enabled=FALSE WHERE code='study'");
        sql.clearCache();
        for (int id : new int[]{1, 2, 4, 999999}) {
            mvc.perform(get(POSTS + "/" + id).cookie(session)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND")).andExpect(jsonPath("$.body").doesNotExist());
        }
        for (String id : new String[]{"0", "-1", "abc", "9007199254740992"}) {
            mvc.perform(get(POSTS + "/" + id).cookie(session)).andExpect(status().isBadRequest());
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rollsBackWhenBuildingTheResponseFailsAfterInsert() throws Exception {
        int before = count();
        doThrow(new IllegalStateException("test membership lookup failed")).when(membership).get(eq(1004L), any());
        mvc.perform(publish(VALID)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        assertThat(count()).isEqualTo(before);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void stopsAfterThreeTransientFailuresAndRollsBackEveryInsert() throws Exception {
        int before = count();
        doThrow(new CannotAcquireLockException("test lock contention")).when(membership).get(eq(1004L), any());
        mvc.perform(publish(VALID)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        verify(membership, times(3)).get(eq(1004L), any());
        assertThat(count()).isEqualTo(before);
    }
}
