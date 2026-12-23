package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipAdministration.ExpiryUpdate;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.moderation.AdminService;
import cn.edu.tongji.campusforum.moderation.AuditWriter;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MembershipAdministrationIT {
    static final Instant NOW = Instant.parse("2028-01-01T00:00:00.123Z");
    static final Instant UNTIL = Instant.parse("2028-02-01T00:00:00.123Z");
    static final String PATH = "/api/v1/admin/users/1001/membership";
    @TestConfiguration(proxyBeanMethods = false)
    static class Time {
        @Bean @Primary Clock administrationClock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    }
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired AdminService admin;
    @Autowired MembershipReader reader;
    @Autowired MembershipOrderService orders;
    @Autowired MembershipRenewalService renewal;
    @Autowired TransactionTemplate tx;
    @MockitoSpyBean AuditWriter audits;

    MockHttpServletRequestBuilder update(String actor, Instant expected, Instant until) throws Exception {
        return put(PATH).with(user(actor)).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(new ExpiryUpdate(expected, until, "人工核准会员期限")));
    }
    @BeforeEach void prepare() {
        // Transactional fixtures never overwrite a developer's database.
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            db.update("DELETE FROM membership_entitlement WHERE user_id=1001");
    }
    long auditCount(long target) {
        return db.queryForObject("SELECT COUNT(*) FROM audit_event WHERE action='ADJUST_MEMBERSHIP_EXPIRY' AND target_id=?",
                Long.class, Long.toString(target));
    }
    @Test void opensExtendsShortensAndTerminatesWithAtomicBeforeAfterAudit() throws Exception {
        mvc.perform(update("1005", null, UNTIL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true)).andExpect(jsonPath("$.expiresAt").value(UNTIL.toString()));
        mvc.perform(get("/api/v1/admin/users?keyword=开发用户一").with(user("1005")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].membership.active").value(true));
        var extended = UNTIL.plusSeconds(86400);
        mvc.perform(update("1005", UNTIL, extended)).andExpect(status().isOk());
        mvc.perform(update("1005", extended, UNTIL)).andExpect(status().isOk());
        mvc.perform(update("1005", UNTIL, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.expiresAt").value(NOW.toString()));
        assertThat(auditCount(1001)).isEqualTo(4);
        mvc.perform(get("/api/v1/admin/audit-events?targetType=USER").with(user("1005")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].previousExpiresAt").value(UNTIL.toString()))
                .andExpect(jsonPath("$.items[0].newExpiresAt").value(NOW.toString()))
                .andExpect(jsonPath("$.items[0].reason").value("人工核准会员期限"));
        mvc.perform(update("1005", NOW, NOW)).andExpect(status().isOk());
        assertThat(auditCount(1001)).isEqualTo(4);
    }
    @Test void rejectsAnonymousOrdinaryVipModeratorRestrictedAndRevokedAdministrators() throws Exception {
        mvc.perform(put(PATH).with(csrf()).contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
        db.update("INSERT INTO membership_entitlement(user_id,expires_at,updated_at) VALUES(1004,'2099-01-01',UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE expires_at='2099-01-01'");
        for (String actor : List.of("1001", "1002", "1004"))
            mvc.perform(update(actor, null, UNTIL)).andExpect(status().isForbidden());
        mvc.perform(put(PATH).with(user("1005")).contentType("application/json")
                .content(json.writeValueAsString(new ExpiryUpdate(null, UNTIL, "缺少CSRF"))))
                .andExpect(status().isForbidden());
        db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1006");
        mvc.perform(update("1006", null, UNTIL)).andExpect(status().isForbidden());
        db.update("UPDATE app_user SET administrator=FALSE WHERE id=1005");
        mvc.perform(update("1005", null, UNTIL)).andExpect(status().isForbidden());
        assertThat(reader.get(1001, NOW).expiresAt()).isNull();
        assertThat(auditCount(1001)).isZero();
    }
    @Test void anAdministratorCanStillAdjustTheirOwnVipDeadline() throws Exception {
        db.update("DELETE FROM membership_entitlement WHERE user_id=1005");
        mvc.perform(put("/api/v1/admin/users/1005/membership").with(user("1005")).with(csrf()).contentType("application/json")
            .content(json.writeValueAsString(new ExpiryUpdate(null, UNTIL, "调整本人期限"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.expiresAt").value(UNTIL.toString()));
        assertThat(auditCount(1005)).isEqualTo(1);
    }

    @Test void rejectsMissingFieldsInvalidDatesAndUnknownTargets() throws Exception {
        for (String body : List.of(
                "{}", "{\"expiresAt\":null,\"reason\":\"missing expected\"}",
                "{\"expectedExpiresAt\":null,\"reason\":\"missing until\"}",
                "{\"expectedExpiresAt\":null,\"expiresAt\":null,\"reason\":\" \"}",
                "{\"expectedExpiresAt\":null,\"expiresAt\":\"not a date\",\"reason\":\"test\"}",
                "{\"expectedExpiresAt\":null,\"expiresAt\":12345,\"reason\":\"test\"}",
                "{\"expectedExpiresAt\":null,\"expiresAt\":\"2028-01-01T00:00:00.123456Z\",\"reason\":\"test\"}",
                "{\"expectedExpiresAt\":null,\"expiresAt\":\"1969-12-31T00:00:00Z\",\"reason\":\"test\"}",
                "{\"expectedExpiresAt\":null,\"expiresAt\":null,\"reason\":\"test\",\"active\":true}")) {
            mvc.perform(put(PATH).with(user("1005")).with(csrf()).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(put("/api/v1/admin/users/999999999/membership").with(user("1005")).with(csrf())
                .contentType("application/json").content(json.writeValueAsString(new ExpiryUpdate(null, UNTIL, "测试"))))
                .andExpect(status().isNotFound());
        assertThat(auditCount(1001)).isZero();
    }
    @Test void keepsDecorationsRolesAndPaymentHistoryAndRejectsStaleDates() throws Exception {
        db.update("INSERT INTO membership_decoration VALUES('admin-test','测试装扮','/test.png',TRUE)");
        db.update("INSERT INTO membership_entitlement(user_id,expires_at,selected_decoration_code,updated_at) VALUES(1001,?,'admin-test',UTC_TIMESTAMP(3))", LocalDateTime.ofInstant(UNTIL, ZoneOffset.UTC));
        db.update("UPDATE app_user SET administrator=TRUE WHERE id=1001");
        var order = orders.createOrder(1001, new OrderInput(1L, PaymentChannel.ALIPAY, UUID.randomUUID().toString()));
        var before = db.queryForMap("SELECT * FROM membership_order WHERE id=?", order.id());
        mvc.perform(update("1001", null, UNTIL)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBERSHIP_STATE_CHANGED"));
        mvc.perform(update("1001", UNTIL, NOW.minusSeconds(1))).andExpect(status().isOk())
                .andExpect(jsonPath("$.goldName").value(false)).andExpect(jsonPath("$.decorationCode").isEmpty());
        mvc.perform(update("1001", NOW.minusSeconds(1), UNTIL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.decorationCode").value("admin-test"));
        assertThat(db.queryForMap("SELECT * FROM membership_order WHERE id=?", order.id())).isEqualTo(before);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM payment_transaction WHERE order_id=?", Integer.class, order.id())).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_grant WHERE order_id=?", Integer.class, order.id())).isZero();
        assertThat(db.queryForObject("SELECT administrator FROM app_user WHERE id=1001", Boolean.class)).isTrue();
    }
    @Test void paidRenewalUsesAdjustedExpiryAndReplayNeverOverwritesLaterAdjustment() throws Exception {
        mvc.perform(update("1005", null, UNTIL)).andExpect(status().isOk());
        String order = orders.createOrder(1001, new OrderInput(1L, PaymentChannel.ALIPAY, UUID.randomUUID().toString())).id();
        verifyPayment(order);
        var renewed = UNTIL.plusSeconds(30L * 86400);
        assertThat(renewal.applyVerifiedOrder(order)).isEqualTo(LocalDateTime.ofInstant(renewed, ZoneOffset.UTC));
        var grant = db.queryForMap("SELECT * FROM membership_grant WHERE order_id=?", order);
        var payment = db.queryForMap("SELECT * FROM membership_order WHERE id=?", order);
        mvc.perform(update("1005", UNTIL, UNTIL)).andExpect(status().isConflict());
        mvc.perform(update("1005", renewed, NOW)).andExpect(status().isOk());
        renewal.applyVerifiedOrder(order);
        assertThat(reader.get(1001, NOW).expiresAt()).isEqualTo(NOW);
        assertThat(db.queryForMap("SELECT * FROM membership_grant WHERE order_id=?", order)).isEqualTo(grant);
        assertThat(db.queryForMap("SELECT * FROM membership_order WHERE id=?", order)).isEqualTo(payment);
    }
    void verifyPayment(String order) {
        db.update("""
                INSERT INTO payment_transaction(order_id,channel,merchant_id,app_id,provider_trade_id,amount_fen,currency,paid_at,verified_at)
                SELECT id,channel,'test-merchant','test-app',id,price_fen,currency,?,? FROM membership_order WHERE id=?
                """, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), order);
    }
    long temporaryUser() {
        long id = 700000000L + new Random().nextInt(100000000);
        db.update("INSERT INTO app_user(id,display_name) VALUES(?, '改期并发测试')", id);
        return id;
    }
    void cleanup(long id) {
        db.update("DELETE FROM membership_grant WHERE user_id=?", id);
        db.update("DELETE FROM payment_transaction WHERE order_id IN (SELECT id FROM membership_order WHERE buyer_id=?)", id);
        db.update("DELETE FROM membership_order WHERE buyer_id=?", id);
        db.update("DELETE FROM membership_entitlement WHERE user_id=?", id);
        db.update("DELETE FROM audit_event WHERE target_type='USER' AND target_id=?", Long.toString(id));
        db.update("DELETE FROM app_user WHERE id=?", id);
    }
    @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void auditFailureRollsBackTheEntitlementAndNoAuditSurvives() {
        long id = temporaryUser();
        AuditWriter auditTarget = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(audits);
        try {
            doThrow(new IllegalStateException("audit unavailable")).when(auditTarget)
                    .appendMembership(eq(1005L), eq(id), anyString(), isNull(), any());
            assertThatThrownBy(() -> admin.membership(1005, id, new ExpiryUpdate(null, UNTIL, "故障回滚")))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(reader.get(id, NOW).expiresAt()).isNull();
            assertThat(auditCount(id)).isZero();
        } finally { reset(auditTarget); cleanup(id); }
    }
    @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentAdministratorsCannotBothOverwriteTheSameOriginalDeadline() throws Exception {
        long id = temporaryUser();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var tasks = List.of(1005L, 1006L).stream().map(actor -> pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try { admin.membership(actor, id, new ExpiryUpdate(null, UNTIL.plusSeconds(actor), "并发改期")); return "OK"; }
                catch (BusinessException failure) { return failure.code(); }
            })).toList();
            assertThat(List.of(tasks.get(0).get(15, TimeUnit.SECONDS), tasks.get(1).get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("OK", "MEMBERSHIP_STATE_CHANGED");
            assertThat(auditCount(id)).isEqualTo(1);
        } finally { cleanup(id); }
    }
    @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentPaymentAndManualAdjustmentSerializeWithoutLosingPaidTime() throws Exception {
        long id = temporaryUser();
        try {
            admin.membership(1005, id, new ExpiryUpdate(null, UNTIL, "初始期限"));
            String order = orders.createOrder(id, new OrderInput(1L, PaymentChannel.ALIPAY, UUID.randomUUID().toString())).id();
            verifyPayment(order);
            var barrier = new CyclicBarrier(2);
            try (var pool = Executors.newFixedThreadPool(2)) {
                var payment = pool.submit(() -> { barrier.await(10, TimeUnit.SECONDS); return tx.execute(s -> renewal.applyVerifiedOrder(order)); });
                var adjustment = pool.submit(() -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    try { admin.membership(1005, id, new ExpiryUpdate(UNTIL, UNTIL.plusSeconds(86400), "并发续费")); return true; }
                    catch (BusinessException failure) { assertThat(failure.code()).isEqualTo("MEMBERSHIP_STATE_CHANGED"); return false; }
                });
                payment.get(15, TimeUnit.SECONDS);
                boolean adjusted = adjustment.get(15, TimeUnit.SECONDS);
                assertThat(reader.get(id, NOW).expiresAt()).isEqualTo(UNTIL.plusSeconds((adjusted ? 31L : 30L) * 86400));
            }
        } finally { cleanup(id); }
    }
}
