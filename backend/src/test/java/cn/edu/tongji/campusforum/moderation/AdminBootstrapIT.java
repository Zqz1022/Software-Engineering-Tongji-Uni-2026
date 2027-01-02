package cn.edu.tongji.campusforum.moderation;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.auth.EmailAuthService;
import cn.edu.tongji.campusforum.auth.EmailCodeSender;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.AccountAdministration.RoleUpdate;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "app.email-auth.enabled=true",
        "app.email-auth.code-secret=test-only-32-character-verification-secret",
        "spring.mail.username=test@example.com",
        "spring.mail.password=test-only-not-a-real-credential"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminBootstrapIT {
    private static final String EMAIL = "admin-bootstrap@example.com";
    private static final String OTHER_EMAIL = "admin-bootstrap-other@example.com";
    private static final String PASSWORD = "bootstrap-test-password";
    private static final String OPERATOR = "测试运维：初始化首位管理员";

    @Autowired JdbcTemplate db;
    @Autowired EmailAuthService auth;
    @Autowired AdminService admin;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean EmailCodeSender sender;
    @MockitoSpyBean AuditMapper audits;

    private final Map<String, String> codes = new ConcurrentHashMap<>();
    private final List<Long> createdUsers = new ArrayList<>();
    private List<Long> originalAdministrators;

    @BeforeEach
    void setUp() {
        originalAdministrators = db.queryForList(
                "SELECT id FROM app_user WHERE administrator=TRUE", Long.class);
        db.update("UPDATE app_user SET administrator=FALSE");
        doAnswer(call -> {
            codes.put(call.getArgument(0), call.getArgument(2));
            return null;
        }).when(sender).send(anyString(), any(), anyString());
    }

    @AfterEach
    void cleanUp() {
        reset(audits);
        for (long id : createdUsers) {
            db.update("DELETE FROM SPRING_SESSION WHERE PRINCIPAL_NAME=?", Long.toString(id));
            db.update("DELETE FROM audit_event WHERE actor_id=?", id);
            db.update("DELETE FROM email_credential WHERE user_id=?", id);
            db.update("DELETE FROM app_user WHERE id=?", id);
        }
        db.update("DELETE FROM email_verification WHERE email IN (?,?)", EMAIL, OTHER_EMAIL);
        db.update("DELETE FROM auth_rate_limit WHERE bucket=SHA2(?,256)", "login:" + EMAIL);
        for (long id : originalAdministrators) {
            db.update("UPDATE app_user SET administrator=TRUE WHERE id=?", id);
        }
    }

    private long register(String email) {
        auth.sendCode(email, EmailAuthService.Purpose.REGISTER);
        long id = auth.register(email, codes.get(email), PASSWORD, "邮箱注册同学").user().id();
        createdUsers.add(id);
        return id;
    }

    private long activeAdministrators() {
        return db.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE administrator=TRUE AND status='ACTIVE'", Long.class);
    }

    private long initializationAudits() {
        return db.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE action='INITIALIZE_ADMINISTRATOR' AND reason=?",
                Long.class, OPERATOR);
    }

    private void assertUnavailable(long userId) {
        assertThatThrownBy(() -> admin.initialize(userId, OPERATOR))
                .isInstanceOfSatisfying(BusinessException.class, failure -> {
                    assertThat(failure.status()).isEqualTo(409);
                    assertThat(failure.code()).isEqualTo("ADMIN_BOOTSTRAP_UNAVAILABLE");
                });
    }

    @Test
    void verifiedEmailAccountCanBootstrapAndExistingSessionSeesAdminRights() throws Exception {
        long id = register(EMAIL);
        Cookie session = mvc.perform(post("/api/v1/auth/email/login").with(csrf())
                        .contentType("application/json")
                        .content(json.writeValueAsString(Map.of("email", EMAIL, "password", PASSWORD))))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        assertThat(session).isNotNull();
        mvc.perform(get("/api/v1/admin/users").cookie(session)).andExpect(status().isForbidden());

        admin.initialize(id, OPERATOR);

        assertThat(activeAdministrators()).isEqualTo(1);
        mvc.perform(get("/api/v1/auth/permissions").cookie(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.administrator").value(true));
        mvc.perform(get("/api/v1/admin/users").cookie(session)).andExpect(status().isOk());
        var audit = db.queryForMap("""
                SELECT actor_id,target_type,target_id,reason,result FROM audit_event
                WHERE action='INITIALIZE_ADMINISTRATOR' AND actor_id=?
                """, id);
        assertThat(audit).containsEntry("actor_id", id).containsEntry("target_type", "USER")
                .containsEntry("target_id", Long.toString(id)).containsEntry("reason", OPERATOR)
                .containsEntry("result", "SUCCEEDED");
        assertUnavailable(id);
        assertThat(initializationAudits()).isEqualTo(1);

        assertThatThrownBy(() -> admin.roles(id, id,
                new RoleUpdate(false, List.of(), "尝试撤回最后管理员")))
                .isInstanceOfSatisfying(BusinessException.class, failure ->
                        assertThat(failure.code()).isEqualTo("LAST_ADMIN_PROTECTED"));
        assertThat(activeAdministrators()).isEqualTo(1);
    }

    @Test
    void requestedCodeDoesNotQualifyAnUnverifiedDevelopmentAccount() {
        auth.sendCode(EMAIL, EmailAuthService.Purpose.REGISTER);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM email_verification WHERE email=?",
                Long.class, EMAIL)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM email_credential WHERE user_id=1001",
                Long.class)).isZero();
        assertUnavailable(1001);
        assertThat(activeAdministrators()).isZero();
        assertThat(initializationAudits()).isZero();
    }

    @Test
    void existingActiveAdministratorPreventsBootstrappingAnotherVerifiedAccount() {
        long id = register(EMAIL);
        db.update("UPDATE app_user SET administrator=TRUE WHERE id=1005");
        assertUnavailable(id);
        assertThat(db.queryForObject("SELECT administrator FROM app_user WHERE id=?",
                Boolean.class, id)).isFalse();
        assertThat(activeAdministrators()).isEqualTo(1);
        assertThat(initializationAudits()).isZero();
    }

    @Test
    void restrictedEmailAccountCannotBecomeTheFirstAdministrator() {
        long id = register(EMAIL);
        db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=?", id);
        assertUnavailable(id);
        assertThat(db.queryForObject("SELECT administrator FROM app_user WHERE id=?",
                Boolean.class, id)).isFalse();
        assertThat(initializationAudits()).isZero();
    }

    @Test
    void failedAuditRollsBackGrantAndAllowsRetry() {
        long id = register(EMAIL);
        doThrow(new IllegalStateException("test audit failure")).when(audits).insert(any());
        assertThatThrownBy(() -> admin.initialize(id, OPERATOR))
                .isInstanceOf(IllegalStateException.class).hasMessage("test audit failure");
        assertThat(activeAdministrators()).isZero();
        assertThat(initializationAudits()).isZero();
        reset(audits);
        admin.initialize(id, OPERATOR);
        assertThat(activeAdministrators()).isEqualTo(1);
        assertThat(initializationAudits()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void concurrentBootstrapGrantsExactlyOnce(boolean sameAccount) throws Exception {
        long first = register(EMAIL);
        long second = sameAccount ? first : register(OTHER_EMAIL);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var tasks = List.of(first, second).stream().map(id -> pool.submit(() -> {
                ready.countDown();
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                try {
                    admin.initialize(id, OPERATOR);
                    return true;
                } catch (BusinessException failure) {
                    assertThat(failure.code()).isEqualTo("ADMIN_BOOTSTRAP_UNAVAILABLE");
                    return false;
                }
            })).toList();
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(tasks.get(0).get(15, TimeUnit.SECONDS), tasks.get(1).get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(activeAdministrators()).isEqualTo(1);
        assertThat(initializationAudits()).isEqualTo(1);
        Long winner = db.queryForObject("SELECT id FROM app_user WHERE administrator=TRUE AND status='ACTIVE'", Long.class);
        assertThat(winner).isIn(first, second);
        assertThat(db.queryForObject("""
                SELECT actor_id FROM audit_event WHERE action='INITIALIZE_ADMINISTRATOR' AND reason=?
                """, Long.class, OPERATOR)).isEqualTo(winner);
    }
}
