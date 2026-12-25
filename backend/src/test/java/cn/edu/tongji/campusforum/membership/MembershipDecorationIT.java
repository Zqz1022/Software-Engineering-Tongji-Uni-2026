package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.tongji.campusforum.membership.api.MembershipAdministration.ExpiryUpdate;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.moderation.AdminService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MembershipDecorationIT {
    static final Instant T = Instant.parse("2028-05-01T12:00:00.123Z");
    static final LocalDateTime NOW = LocalDateTime.ofInstant(T, ZoneOffset.UTC);
    static final String CATALOG = "/api/v1/membership/decorations";
    static final String SELECT = "/api/v1/membership/me/decoration";

    @TestConfiguration(proxyBeanMethods = false)
    static class Time {
        @Bean
        @Primary
        Clock decorationClock() {
            return Clock.fixed(T, ZoneOffset.UTC);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired MembershipReader reader;
    @Autowired AdminService admin;
    @Autowired ObjectMapper json;

    @BeforeEach
    void resetEntitlements() {
        db.update("DELETE FROM membership_entitlement WHERE user_id IN (1001, 1002, 1004, 1005)");
    }

    private void grantVip(long userId, LocalDateTime expiresAt) {
        db.update("""
                INSERT INTO membership_entitlement(user_id, expires_at, updated_at)
                VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE expires_at = ?, updated_at = ?
                """, userId, expiresAt, NOW, expiresAt, NOW);
    }

    private MockHttpServletRequestBuilder choose(String actor, String body) {
        return put(SELECT).with(user(actor)).with(csrf().asHeader())
                .contentType("application/json").content(body);
    }

    @Test
    void listsBuiltInDecorationsForActiveAccountsAndRejectsUnauthorizedOrExtraParams() throws Exception {
        mvc.perform(get(CATALOG)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        for (String actor : List.of("1001", "1002", "1005")) {
            mvc.perform(get(CATALOG).with(user(actor))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(4))
                    .andExpect(jsonPath("$.items[0].code").value("jiading-lake"))
                    .andExpect(jsonPath("$.items[0].previewPath").value("/decorations/jiading-lake.svg"))
                    .andExpect(jsonPath("$.items[0].vipOnly").value(true))
                    .andExpect(jsonPath("$.items[1].code").value("siping-sakura"))
                    .andExpect(jsonPath("$.items[2].code").value("tongji-gold"))
                    .andExpect(jsonPath("$.items[3].code").value("wutong-autumn"));
        }

        mvc.perform(get(CATALOG).with(user("1001")).queryParam("extra", "1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        db.update("UPDATE app_user SET status = 'RESTRICTED' WHERE id = 1004");
        mvc.perform(get(CATALOG).with(user("1004"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
    }

    @Test
    void activeVipSavesSwitchesAndClearsDecorationAndDisplaysGoldNameConsistently() throws Exception {
        LocalDateTime until = NOW.plusDays(30);
        grantVip(1001, until);

        mvc.perform(choose("1001", """
                {"decorationCode":"tongji-gold"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.goldName").value(true))
                .andExpect(jsonPath("$.decorationCode").value("tongji-gold"))
                .andExpect(jsonPath("$.expiresAt").value(until.toInstant(ZoneOffset.UTC).toString()));

        mvc.perform(get("/api/v1/membership/me").with(user("1001")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goldName").value(true))
                .andExpect(jsonPath("$.decorationCode").value("tongji-gold"));
        mvc.perform(get("/api/v1/users/me/profile").with(user("1001")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.goldName").value(true))
                .andExpect(jsonPath("$.membership.decorationCode").value("tongji-gold"));
        mvc.perform(get("/api/v1/users/1001/profile").with(user("1004")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.active").value(true))
                .andExpect(jsonPath("$.membership.goldName").value(true))
                .andExpect(jsonPath("$.membership.decorationCode").value("tongji-gold"));

        // Verify gold name and decoration propagate across forum posts, details, and comments.
        String postJson = mvc.perform(post("/api/v1/posts").with(user("1001")).with(csrf().asHeader())
                .contentType("application/json").content("""
                        {"title":"US-25 VIP 展示核对","body":"正文内容","boardId":1,"campus":"SIPING"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.author.membership.goldName").value(true))
                .andExpect(jsonPath("$.author.membership.decorationCode").value("tongji-gold"))
                .andReturn().getResponse().getContentAsString();
        long postId = json.readTree(postJson).get("id").asLong();

        mvc.perform(post("/api/v1/posts/" + postId + "/comments").with(user("1001")).with(csrf().asHeader())
                .contentType("application/json").content("""
                        {"body":"VIP 金名评论"}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.author.membership.goldName").value(true))
                .andExpect(jsonPath("$.author.membership.decorationCode").value("tongji-gold"));

        mvc.perform(get("/api/v1/posts/" + postId).with(user("1004")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.author.membership.goldName").value(true))
                .andExpect(jsonPath("$.author.membership.decorationCode").value("tongji-gold"));
        mvc.perform(get("/api/v1/posts/" + postId + "/comments").with(user("1004")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].author.membership.goldName").value(true))
                .andExpect(jsonPath("$.items[0].author.membership.decorationCode").value("tongji-gold"));

        // Switch to another built-in decoration, then clear back to null.
        mvc.perform(choose("1001", """
                {"decorationCode":"siping-sakura"}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decorationCode").value("siping-sakura"));
        mvc.perform(choose("1001", """
                {"decorationCode":null}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.goldName").value(true))
                .andExpect(jsonPath("$.decorationCode").isEmpty())
                .andExpect(jsonPath("$.expiresAt").value(until.toInstant(ZoneOffset.UTC).toString()));
    }

    @Test
    void rejectsOrdinaryExpiredModeratorAndAdminWithoutActiveVipAndAllowsClearing() throws Exception {
        // Ordinary user, board moderator, and platform administrator without VIP are all rejected.
        for (String actor : List.of("1001", "1002", "1005")) {
            mvc.perform(choose(actor, """
                    {"decorationCode":"tongji-gold"}
                    """))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("VIP_REQUIRED"));
        }
        assertThat(db.queryForObject(
                "SELECT COUNT(*) FROM membership_entitlement WHERE user_id IN (1001, 1002, 1005)",
                Integer.class)).isZero();

        // Exact expiry boundary (expires_at == now) and already expired cannot set decoration.
        grantVip(1001, NOW);
        mvc.perform(choose("1001", """
                {"decorationCode":"tongji-gold"}
                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VIP_REQUIRED"));

        // Previously saved decoration on an expired account can be cleared while preserving expiry.
        grantVip(1004, NOW.plusDays(5));
        mvc.perform(choose("1004", """
                {"decorationCode":"wutong-autumn"}
                """)).andExpect(status().isOk());
        grantVip(1004, NOW.minusSeconds(1));
        mvc.perform(choose("1004", """
                {"decorationCode":"jiading-lake"}
                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VIP_REQUIRED"));
        mvc.perform(choose("1004", """
                {"decorationCode":null}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.goldName").value(false))
                .andExpect(jsonPath("$.decorationCode").isEmpty())
                .andExpect(jsonPath("$.expiresAt").value(NOW.minusSeconds(1).toInstant(ZoneOffset.UTC).toString()));
        assertThat(db.queryForObject(
                "SELECT selected_decoration_code FROM membership_entitlement WHERE user_id = 1004",
                String.class)).isNull();

        // Ordinary user without any entitlement row can also clear idempotently.
        mvc.perform(choose("1002", """
                {"decorationCode":null}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.decorationCode").isEmpty());
    }

    @Test
    void rejectsUnknownCodesMarkupCssExtraFieldsMissingCsrfAndRestrictedAccounts() throws Exception {
        grantVip(1001, NOW.plusDays(10));
        mvc.perform(choose("1001", """
                {"decorationCode":"tongji-gold"}
                """)).andExpect(status().isOk());

        // Unknown catalog code returns 404 and preserves the existing selection.
        mvc.perform(choose("1001", """
                {"decorationCode":"nonexistent-theme"}
                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        // Missing required key, blank, HTML/CSS injection, overlong, type coercion, and extra fields -> 400.
        for (String invalid : List.of(
                "{}",
                "{\"decorationCode\":\"\"}",
                "{\"decorationCode\":\"   \"}",
                "{\"decorationCode\":\"<style>body{color:red}</style>\"}",
                "{\"decorationCode\":\"<script>alert(1)</script>\"}",
                "{\"decorationCode\":\"background:red;\"}",
                "{\"decorationCode\":\"https://evil.example/a.svg\"}",
                "{\"decorationCode\":\"UPPERCASE\"}",
                "{\"decorationCode\":\"a0123456789012345678901234567890123456789\"}",
                "{\"decorationCode\":123}",
                "{\"decorationCode\":true}",
                "{\"decorationCode\":\"tongji-gold\",\"active\":true}",
                "{\"decorationCode\":\"tongji-gold\",\"goldName\":true}",
                "{\"decorationCode\":\"tongji-gold\",\"userId\":1002}")) {
            mvc.perform(choose("1001", invalid))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }

        // Unexpected query parameters are rejected.
        mvc.perform(choose("1001", """
                {"decorationCode":"siping-sakura"}
                """).queryParam("userId", "1002"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        // Anonymous and missing CSRF are rejected.
        mvc.perform(put(SELECT).with(csrf().asHeader()).contentType("application/json")
                .content("{\"decorationCode\":\"siping-sakura\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(SELECT).with(user("1001")).contentType("application/json")
                .content("{\"decorationCode\":\"siping-sakura\"}"))
                .andExpect(status().isForbidden());

        // Restricted VIP cannot change or clear decoration.
        db.update("UPDATE app_user SET status = 'RESTRICTED' WHERE id = 1001");
        mvc.perform(choose("1001", """
                {"decorationCode":"siping-sakura"}
                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        mvc.perform(choose("1001", """
                {"decorationCode":null}
                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));

        // Existing valid selection stayed intact throughout all rejections.
        assertThat(reader.get(1001, T).decorationCode()).isEqualTo("tongji-gold");
    }

    @Test
    void adminTerminationHidesDecorationWithoutErasingItAndRegrantRestoresIt() throws Exception {
        Instant until = T.plusSeconds(10L * 86400);
        grantVip(1001, LocalDateTime.ofInstant(until, ZoneOffset.UTC));
        mvc.perform(choose("1001", """
                {"decorationCode":"jiading-lake"}
                """)).andExpect(status().isOk());

        admin.membership(1005, 1001, new ExpiryUpdate(until, null, "测试终止 VIP 装扮停用"));
        mvc.perform(get("/api/v1/users/1001/profile").with(user("1004")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.active").value(false))
                .andExpect(jsonPath("$.membership.goldName").value(false))
                .andExpect(jsonPath("$.membership.decorationCode").isEmpty());

        admin.membership(1005, 1001, new ExpiryUpdate(T, until, "重新恢复 VIP 期限"));
        mvc.perform(get("/api/v1/users/1001/profile").with(user("1004")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.active").value(true))
                .andExpect(jsonPath("$.membership.goldName").value(true))
                .andExpect(jsonPath("$.membership.decorationCode").value("jiading-lake"));
    }
}
