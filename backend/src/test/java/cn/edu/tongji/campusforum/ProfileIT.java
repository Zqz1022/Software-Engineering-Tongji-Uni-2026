package cn.edu.tongji.campusforum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.user.api.UserDirectory;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired UserDirectory directory;

    @BeforeEach
    @AfterEach
    void restoreFixtures() {
        jdbc.update("DELETE FROM SPRING_SESSION");
        jdbc.update("DELETE FROM membership_entitlement WHERE user_id BETWEEN 1001 AND 1004");
        jdbc.update("DELETE FROM membership_decoration WHERE code = 'test-campus'");
        jdbc.update("""
                UPDATE app_user SET status = 'ACTIVE', campus = NULL, avatar_url = NULL,
                  display_name = CASE id WHEN 1001 THEN '开发用户一' WHEN 1002 THEN '开发用户二'
                    WHEN 1003 THEN '开发用户三' ELSE '开发用户四' END
                WHERE id BETWEEN 1001 AND 1004
                """);
    }

    @Test
    void persistsOnlyOwnProfileAcrossRequestsAndNewSessions() throws Exception {
        Cookie session = login(1001);
        mvc.perform(get("/api/v1/users/me/profile").cookie(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.campus").isEmpty())
                .andExpect(jsonPath("$.membership.active").value(false));
        update(session, Map.of("displayName", "  同济😀同学  ", "campus", "JIADING"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("同济😀同学"))
                .andExpect(jsonPath("$.campus").value("JIADING"));
        mvc.perform(get("/api/v1/users/me/profile").cookie(login(1001)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("同济😀同学"))
                .andExpect(jsonPath("$.campus").value("JIADING"));
        mvc.perform(get("/api/v1/auth/me").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("同济😀同学"));
        assertThat(jdbc.queryForObject("SELECT display_name FROM app_user WHERE id=1002", String.class))
                .isEqualTo("开发用户二");
        assertThat(directory.getBatch(Set.of(1001L, 1002L, 9000L))).containsOnlyKeys(1001L, 1002L);
        assertThat(directory.getBatch(Set.of())).isEmpty();
    }

    @Test
    void acceptsFortyEmojiAndReturnsSharedCampusOrder() throws Exception {
        Cookie session = login(1001);
        update(session, Map.of("displayName", "😀".repeat(40), "campus", "HUXI"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("😀".repeat(40)));
        MvcResult result = mvc.perform(get("/api/v1/campuses").cookie(session))
                .andExpect(status().isOk()).andReturn();
        assertThat(json.readTree(result.getResponse().getContentAsString())).isEqualTo(json.readTree("""
                {"items":[{"code":"SIPING","name":"四平路"},{"code":"JIADING","name":"嘉定"},
                  {"code":"HUXI","name":"沪西"},{"code":"HUBEI","name":"沪北"}]}
                """));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"displayName\":\"同济\"}", "{\"campus\":\"JIADING\"}",
            "{\"displayName\":null,\"campus\":\"JIADING\"}", "{\"displayName\":\"同济\",\"campus\":null}",
            "{\"displayName\":\"😀\",\"campus\":\"JIADING\"}", "{\"displayName\":\"　 \",\"campus\":\"JIADING\"}",
            "{\"displayName\":\"同济\",\"campus\":\"OTHER\"}", "{\"displayName\":\"同济\",\"campus\":0}",
            "{\"displayName\":1234,\"campus\":\"JIADING\"}"})
    void rejectsInvalidOrIncompleteBodiesWithoutWriting(String body) throws Exception {
        Cookie session = login(1001);
        mvc.perform(patch("/api/v1/users/me/profile").cookie(session).header("X-CSRF-TOKEN", token(session))
                .contentType("application/json").content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertUnchanged();
    }

    @Test
    void rejectsTooManyCodePoints() throws Exception {
        update(login(1001), Map.of("displayName", "😀".repeat(41), "campus", "JIADING"))
                .andExpect(status().isBadRequest());
        assertUnchanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "userId", "avatarUrl", "status", "provider", "subject", "externalIdentity",
            "membership", "expiresAt", "administrator", "roles", "moderatedBoardIds"})
    void rejectsProtectedAndUnknownFields(String field) throws Exception {
        update(login(1001), Map.of("displayName", "不应保存", "campus", "JIADING", field, "forged"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertUnchanged();
    }

    @Test
    void noSessionNoCsrfAndExpiredSessionCannotSave() throws Exception {
        for (String path : new String[]{"/users/me/profile", "/users/1001/profile", "/campuses"}) {
            mvc.perform(get("/api/v1" + path)).andExpect(status().isUnauthorized());
        }
        MvcResult anonymous = mvc.perform(get("/api/v1/auth/csrf")).andReturn();
        Cookie anon = anonymous.getResponse().getCookie("SESSION");
        mvc.perform(patch("/api/v1/users/me/profile").cookie(anon).header("X-CSRF-TOKEN", token(anon))
                .contentType("application/json").content("{\"displayName\":\"同济\",\"campus\":\"JIADING\"}"))
                .andExpect(status().isUnauthorized());
        Cookie session = login(1001);
        mvc.perform(patch("/api/v1/users/me/profile").cookie(session).contentType("application/json")
                .content("{\"displayName\":\"同济\",\"campus\":\"JIADING\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/logout").cookie(session).header("X-CSRF-TOKEN", token(session)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/users/me/profile").cookie(session)).andExpect(status().isUnauthorized());
        assertUnchanged();
    }

    @Test
    void rejectsRestrictionAppliedAfterLoginOnEveryProfileOperation() throws Exception {
        Cookie session = login(1001);
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1001");
        for (String path : new String[]{"/users/me/profile", "/users/1002/profile", "/campuses", "/auth/me"}) {
            mvc.perform(get("/api/v1" + path).cookie(session)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        }
        update(session, Map.of("displayName", "不应保存", "campus", "JIADING"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        assertUnchanged();
    }

    @Test
    void publicProjectionRetainsRestrictedAuthorsButNeverExposesPrivateFields() throws Exception {
        Cookie session = login(1001);
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1002");
        MvcResult result = mvc.perform(get("/api/v1/users/1002/profile").cookie(session))
                .andExpect(status().isOk()).andReturn();
        var body = json.readTree(result.getResponse().getContentAsString());
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("id", "displayName", "avatarUrl", "campus", "membership");
        mvc.perform(get("/api/v1/users/9000/profile").cookie(session)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        for (String id : new String[]{"0", "-1", "9007199254740992", "invalid"}) {
            mvc.perform(get("/api/v1/users/" + id + "/profile").cookie(session))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        mvc.perform(patch("/api/v1/users/1002/profile").cookie(session).header("X-CSRF-TOKEN", token(session))
                .contentType("application/json").content("{}"))
                .andExpect(status().isMethodNotAllowed());
        assertThat(jdbc.queryForObject("SELECT display_name FROM app_user WHERE id=1002", String.class)).isEqualTo("开发用户二");
    }

    @Test
    void editingDoesNotOverwriteAvatarStatusOrExistingMembership() throws Exception {
        jdbc.update("UPDATE app_user SET avatar_url='https://example.com/avatar.png' WHERE id=1001");
        jdbc.update("INSERT INTO membership_decoration VALUES ('test-campus', '校园', '/test.png', TRUE)");
        jdbc.update("INSERT INTO membership_entitlement VALUES (1001, '2099-01-01 00:00:00.000', 'test-campus', UTC_TIMESTAMP(3))");
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM membership_entitlement WHERE user_id=1001");
        update(login(1001), Map.of("displayName", "改个昵称", "campus", "HUBEI"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.avatarUrl").value("https://example.com/avatar.png"))
                .andExpect(jsonPath("$.membership.goldName").value(true))
                .andExpect(jsonPath("$.membership.decorationCode").value("test-campus"));
        assertThat(jdbc.queryForMap("SELECT * FROM membership_entitlement WHERE user_id=1001")).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT status FROM app_user WHERE id=1001", String.class)).isEqualTo("ACTIVE");
    }

    private void assertUnchanged() {
        assertThat(jdbc.queryForObject("SELECT display_name FROM app_user WHERE id=1001", String.class)).isEqualTo("开发用户一");
        assertThat(jdbc.queryForObject("SELECT campus FROM app_user WHERE id=1001", String.class)).isNull();
    }

    private org.springframework.test.web.servlet.ResultActions update(Cookie session, Object body) throws Exception {
        return mvc.perform(patch("/api/v1/users/me/profile").cookie(session).header("X-CSRF-TOKEN", token(session))
                .contentType("application/json").content(json.writeValueAsString(body)));
    }

    private String token(Cookie session) throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/auth/csrf").cookie(session)).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("token").asString();
    }

    private Cookie login(int id) throws Exception {
        Cookie anonymous = mvc.perform(get("/api/v1/auth/csrf")).andReturn().getResponse().getCookie("SESSION");
        return mvc.perform(post("/api/v1/dev/session").cookie(anonymous).header("X-CSRF-TOKEN", token(anonymous))
                .contentType("application/json").content(json.writeValueAsString(Map.of("userId", id))))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
    }
}
