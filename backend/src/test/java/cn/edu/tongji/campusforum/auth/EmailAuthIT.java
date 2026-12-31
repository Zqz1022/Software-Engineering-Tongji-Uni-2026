package cn.edu.tongji.campusforum.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.common.BusinessException;
import jakarta.servlet.http.Cookie;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {"app.email-auth.enabled=true", "app.email-auth.code-secret=test-only-32-character-verification-secret",
        "spring.mail.username=test@example.com", "spring.mail.password=test-only-not-a-real-credential"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EmailAuthIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    @Autowired EmailAuthService auth;
    @Autowired AuthRateLimiter limits;
    @MockitoBean EmailCodeSender sender;
    private final Map<String,String> delivered = new ConcurrentHashMap<>();
    private static final String EMAIL = "email-auth@example.com";
    private static final String PASSWORD = "course-account-password";

    @BeforeEach void setup() {
        clean();
        doAnswer(call -> {
            delivered.put(call.getArgument(0) + ":" + call.getArgument(1), call.getArgument(2));
            return null;
        }).when(sender).send(anyString(), any(), anyString());
    }
    @AfterEach void clean() {
        jdbc.update("DELETE FROM SPRING_SESSION");
        var ids = jdbc.queryForList("SELECT user_id FROM email_credential", Long.class);
        jdbc.update("DELETE FROM email_credential");
        for (Long id : ids) jdbc.update("DELETE FROM app_user WHERE id=?", id);
        jdbc.update("DELETE FROM email_verification");
        jdbc.update("DELETE FROM auth_rate_limit");
        delivered.clear();
    }

    @Test void registersOrdinaryUserAndRotatesSessionAndCsrfWithoutLeakingEmailOrPassword() throws Exception {
        send("  EMAIL-AUTH@EXAMPLE.COM  ", "REGISTER").andExpect(status().isAccepted());
        String code = code("REGISTER");
        assertThat(code).matches("[0-9]{6}");
        assertThat(jdbc.queryForObject("SELECT code_hash FROM email_verification WHERE email=?",String.class,EMAIL)).doesNotContain(code);
        Csrf before = csrf(null);
        var result = post("register", registration(code), before).andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName").value("测试同学"))
                .andExpect(jsonPath("$.email").doesNotExist()).andExpect(jsonPath("$.password").doesNotExist()).andReturn();
        Cookie session = result.getResponse().getCookie("SESSION");
        assertThat(session).isNotNull();
        assertThat(session.getValue()).isNotEqualTo(before.cookie().getValue());
        assertThat(session.isHttpOnly()).isTrue();
        mvc.perform(get("/api/v1/auth/me").cookie(session)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/auth/permissions").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.administrator").value(false)).andExpect(jsonPath("$.moderatedBoardIds.length()").value(0));
        mvc.perform(get("/api/v1/users/me/profile").cookie(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.membership.active").value(false));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/logout").cookie(session).header("X-CSRF-TOKEN",before.token()))
                .andExpect(status().isForbidden());
        String hash = jdbc.queryForObject("SELECT password_hash FROM email_credential WHERE email=?",String.class,EMAIL);
        assertThat(hash).doesNotContain(PASSWORD);
        assertThat(passwords.matches(PASSWORD,hash)).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_verification",Integer.class)).isZero();
        post("register",registration(code)).andExpect(status().isBadRequest());
    }

    @Test void validatesRequestsAndRequiresCsrfBeforeSendingMail() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/email/codes").contentType("application/json")
                .content(json.writeValueAsString(Map.of("email",EMAIL,"purpose","REGISTER"))))
                .andExpect(status().isForbidden());
        post("codes",Map.of("email","not-an-email","purpose","REGISTER")).andExpect(status().isBadRequest());
        post("codes",Map.of("email",EMAIL,"purpose","LOGIN")).andExpect(status().isBadRequest());
        var elevated = new HashMap<>(registration("123456")); elevated.put("administrator",true);
        post("register",elevated).andExpect(status().isBadRequest());
        var shortPassword = new HashMap<>(registration("123456")); shortPassword.put("password","short");
        post("register",shortPassword).andExpect(status().isBadRequest());
        verifyNoInteractions(sender);
    }

    @Test void countsFailedCodesAcrossTransactionsAndCapsAttempts() throws Exception {
        send(EMAIL,"REGISTER");
        String real = code("REGISTER");
        String wrong = real.equals("000000") ? "999999" : "000000";
        for(int i=0;i<5;i++) post("register",registration(wrong)).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT attempts FROM email_verification WHERE email=?",Integer.class,EMAIL)).isEqualTo(5);
        post("register",registration(real)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_CODE"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_credential",Integer.class)).isZero();
    }

    @Test void rejectsExpiredWrongEmailAndWrongPurposeCodes() throws Exception {
        send(EMAIL,"REGISTER");
        String code = code("REGISTER");
        post("password-reset",Map.of("email",EMAIL,"code",code,"password",PASSWORD)).andExpect(status().isBadRequest());
        var other = new HashMap<>(registration(code)); other.put("email","another@example.com");
        post("register",other).andExpect(status().isBadRequest());
        jdbc.update("UPDATE email_verification SET expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND");
        post("register",registration(code)).andExpect(status().isBadRequest());
    }

    @Test void enforcesCooldownAcrossPurposesAndReturnsRetryAfter() throws Exception {
        send(EMAIL,"REGISTER").andExpect(status().isAccepted());
        send(EMAIL,"RESET_PASSWORD").andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        verify(sender,times(1)).send(eq(EMAIL),any(),anyString());
    }

    @Test void preservesPreviousCodeOnMailFailureAndReplacesItAfterSuccessfulResend() throws Exception {
        send(EMAIL,"REGISTER");
        String old = jdbc.queryForObject("SELECT code_hash FROM email_verification WHERE email=?",String.class,EMAIL);
        jdbc.update("DELETE FROM auth_rate_limit");
        doThrow(new BusinessException(503,"MAIL_UNAVAILABLE","邮件暂时发送失败，请稍后重试"))
                .when(sender).send(anyString(),any(),anyString());
        send(EMAIL,"REGISTER").andExpect(status().isServiceUnavailable());
        assertThat(jdbc.queryForObject("SELECT code_hash FROM email_verification WHERE email=?",String.class,EMAIL)).isEqualTo(old);
        send(EMAIL,"REGISTER").andExpect(status().isTooManyRequests());
    }

    @Test void successfulResendInvalidatesPreviousCode() throws Exception {
        send(EMAIL,"REGISTER"); String first = code("REGISTER");
        jdbc.update("DELETE FROM auth_rate_limit");
        send(EMAIL,"REGISTER"); String second = code("REGISTER");
        if (!first.equals(second)) post("register",registration(first)).andExpect(status().isBadRequest());
        post("register",registration(second)).andExpect(status().isCreated());
    }

    @Test void unknownResetTargetGetsGenericReceiptWithoutCreatingAccount() throws Exception {
        send(EMAIL,"RESET_PASSWORD").andExpect(status().isAccepted()).andExpect(jsonPath("$.retryAfterSeconds").value(60));
        verifyNoInteractions(sender);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_credential",Integer.class)).isZero();
    }

    @Test void registeredEmailGetsExplicitConflictWithoutAnotherCodeOrAccount() throws Exception {
        register();
        jdbc.update("DELETE FROM auth_rate_limit");
        clearInvocations(sender);
        send("  EMAIL-AUTH@EXAMPLE.COM  ","REGISTER").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_REGISTERED"))
                .andExpect(jsonPath("$.message").value("此邮箱已注册，请登录或找回密码"));
        verifyNoInteractions(sender);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_verification",Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_credential",Integer.class)).isEqualTo(1);
        send(EMAIL,"REGISTER").andExpect(status().isTooManyRequests());
    }

    @Test void logsInWithoutOverwritingProfileAndRejectsRestrictedAccounts() throws Exception {
        register();
        jdbc.update("UPDATE app_user SET display_name='修改后的昵称' WHERE id=(SELECT user_id FROM email_credential WHERE email=?)",EMAIL);
        post("login",Map.of("email","EMAIL-AUTH@EXAMPLE.COM","password",PASSWORD)).andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("修改后的昵称"));
        post("login",Map.of("email",EMAIL,"password","wrong-password")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        post("login",Map.of("email","absent@example.com","password",PASSWORD)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=(SELECT user_id FROM email_credential WHERE email=?)",EMAIL);
        post("login",Map.of("email",EMAIL,"password",PASSWORD)).andExpect(status().isForbidden());
    }

    @Test void throttlesInvalidPasswordAttemptsEvenWhenAccountDoesNotExist() throws Exception {
        for(int i=0;i<10;i++) post("login",Map.of("email",EMAIL,"password",PASSWORD)).andExpect(status().isUnauthorized());
        post("login",Map.of("email",EMAIL,"password",PASSWORD)).andExpect(status().isTooManyRequests());
    }

    @Test void resetsPasswordRevokesAllSessionsAndPreventsCodeReplay() throws Exception {
        Cookie first = register();
        Cookie second = post("login",Map.of("email",EMAIL,"password",PASSWORD)).andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
        jdbc.update("DELETE FROM auth_rate_limit");
        send(EMAIL,"RESET_PASSWORD");
        var reset = Map.of("email",EMAIL,"code",code("RESET_PASSWORD"),"password","new-account-password");
        post("password-reset",reset).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/auth/me").cookie(first)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").cookie(second)).andExpect(status().isUnauthorized());
        post("password-reset",reset).andExpect(status().isBadRequest());
        post("login",Map.of("email",EMAIL,"password",PASSWORD)).andExpect(status().isUnauthorized());
        post("login",Map.of("email",EMAIL,"password","new-account-password")).andExpect(status().isOk());
    }

    @Test void rejectsStaleSessionEvenIfSavedAfterPasswordReset() throws Exception {
        Cookie first=register();
        // Simulate a delayed session save racing with reset: the old row remains but version advances.
        jdbc.update("UPDATE email_credential SET version=version+1 WHERE email=?",EMAIL);
        mvc.perform(get("/api/v1/auth/me").cookie(first)).andExpect(status().isUnauthorized());
    }

    @Test void concurrentRegistrationConsumesCodeOnlyOnce() throws Exception {
        send(EMAIL,"REGISTER"); String code=code("REGISTER");
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()) {
            var start=new CountDownLatch(1);
            var tasks=new ArrayList<Future<Boolean>>();
            for(int i=0;i<2;i++) tasks.add(executor.submit(() -> {
                start.await();
                try { auth.register(EMAIL,code,PASSWORD,"并发同学"); return true; }
                catch(BusinessException failure) { assertThat(failure.code()).isEqualTo("INVALID_VERIFICATION_CODE"); return false; }
            }));
            start.countDown();
            int successes=0;
            for(var task:tasks) if(task.get(10,TimeUnit.SECONDS)) successes++;
            assertThat(successes).isEqualTo(1);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_credential",Integer.class)).isEqualTo(1);
    }

    @Test void databaseLimiterSerializesConcurrentAttemptsAndReopensExpiredWindows() throws Exception {
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks=new ArrayList<Future<Boolean>>();
            for(int i=0;i<8;i++) tasks.add(executor.submit(() -> {
                try { limits.acquire("concurrent-test",2,60); return true; }
                catch(BusinessException failure) { assertThat(failure.status()).isEqualTo(429); return false; }
            }));
            int successes=0;
            for(var task:tasks) if(task.get(10,TimeUnit.SECONDS)) successes++;
            assertThat(successes).isEqualTo(2);
        }
        jdbc.update("UPDATE auth_rate_limit SET window_start=UTC_TIMESTAMP(3)-INTERVAL 61 SECOND");
        limits.acquire("concurrent-test",2,60);
        assertThat(jdbc.queryForObject("SELECT hits FROM auth_rate_limit",Integer.class)).isEqualTo(1);
    }

    private String code(String purpose) { return delivered.get(EMAIL+":"+purpose); }
    private Map<String,Object> registration(String code) { return Map.of("email",EMAIL,"password",PASSWORD,"code",code,"displayName","  测试同学  "); }
    private Cookie register() throws Exception {
        send(EMAIL,"REGISTER").andExpect(status().isAccepted());
        return post("register",registration(code("REGISTER"))).andExpect(status().isCreated()).andReturn().getResponse().getCookie("SESSION");
    }
    private ResultActions send(String email,String purpose) throws Exception { return post("codes",Map.of("email",email,"purpose",purpose)); }
    private ResultActions post(String path,Object body) throws Exception { return post(path,body,csrf(null)); }
    private ResultActions post(String path,Object body,Csrf csrf) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/email/"+path)
                .cookie(csrf.cookie()).header("X-CSRF-TOKEN",csrf.token()).contentType("application/json").content(json.writeValueAsString(body)));
    }
    private Csrf csrf(Cookie cookie) throws Exception {
        var request=get("/api/v1/auth/csrf"); if(cookie!=null) request.cookie(cookie);
        var result=mvc.perform(request).andExpect(status().isOk()).andReturn();
        Cookie saved=result.getResponse().getCookie("SESSION");
        return new Csrf(saved==null?cookie:saved,json.readTree(result.getResponse().getContentAsString()).get("token").asString());
    }
    private record Csrf(Cookie cookie,String token) {}
}
