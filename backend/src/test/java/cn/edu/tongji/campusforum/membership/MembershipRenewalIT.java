package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MembershipRenewalIT {
    static final Instant T = Instant.parse("2028-02-29T16:00:00.123Z");
    static final LocalDateTime NOW = LocalDateTime.ofInstant(T, ZoneOffset.UTC);
    static final String ME = "/api/v1/membership/me";

    @TestConfiguration(proxyBeanMethods = false)
    static class Time {
        @Bean @Primary
        Clock renewalClock() { return Clock.fixed(T, ZoneOffset.UTC); }
    }

    @Autowired MembershipOrderService orders;
    @Autowired MembershipRenewalService service;
    @Autowired MembershipReader reader;
    @Autowired AccountPolicy accounts;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired TransactionTemplate tx;

    private String order(long userId, long plan) {
        return orders.createOrder(userId, new OrderInput(plan, PaymentChannel.ALIPAY,
                UUID.randomUUID().toString())).id();
    }

    // Only the test fixture plays the role of an upstream verifier.
    private void verified(String orderId) {
        db.update("""
                INSERT INTO payment_transaction
                    (order_id, channel, merchant_id, app_id, provider_trade_id, amount_fen, currency, paid_at, verified_at)
                SELECT id, channel, 'fixture-merchant', 'fixture-app', id, price_fen, currency, ?, ?
                FROM membership_order WHERE id=?
                """, NOW.minusSeconds(1), NOW, orderId);
    }

    private void existing(long id, LocalDateTime expiresAt) {
        db.update("""
                INSERT INTO membership_entitlement(user_id, expires_at, updated_at) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE expires_at=?
                """, id, expiresAt, NOW, expiresAt);
    }

    @Test
    void usesTheSnapshotAndPreservesTheOriginalGrantOnReplay() {
        existing(1001, NOW.plusHours(2));
        var first = order(1001, 1);
        var second = order(1001, 2);
        db.update("UPDATE membership_plan SET duration_days=1, enabled=FALSE WHERE id=1");
        verified(first);
        verified(second);
        var original = NOW.plusHours(2).plusDays(30);
        assertThat(service.applyVerifiedOrder(first)).isEqualTo(original);
        assertThat(service.applyVerifiedOrder(second)).isEqualTo(original.plusDays(90));
        assertThat(service.applyVerifiedOrder(first)).isEqualTo(original);
        assertThat(reader.get(1001, T).expiresAt()).isEqualTo(original.plusDays(90).toInstant(ZoneOffset.UTC));
        assertThat(db.queryForObject("SELECT previous_expires_at FROM membership_grant WHERE order_id=?",
                LocalDateTime.class, second)).isEqualTo(original);
    }

    @Test
    void expiredTimeStartsAtGrantAndUnverifiedOrMismatchedOrdersCannotGrant() {
        existing(1001, NOW.minusDays(5));
        var id = order(1001, 1);
        verified(id);
        assertThat(service.applyVerifiedOrder(id)).isEqualTo(NOW.plusHours(30 * 24));
        var unpaid = order(1001, 2);
        assertThatThrownBy(() -> service.applyVerifiedOrder(unpaid)).isInstanceOf(IllegalStateException.class);
        verified(unpaid);
        db.update("UPDATE payment_transaction SET amount_fen=1 WHERE order_id=?", unpaid);
        assertThatThrownBy(() -> service.applyVerifiedOrder(unpaid)).isInstanceOf(IllegalStateException.class);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_grant WHERE order_id=?",
                Integer.class, unpaid)).isZero();
        assertThat(reader.get(1001, T).expiresAt()).isEqualTo(T.plusSeconds(30L * 86400));
    }

    @Test
    void expiryStopsPresentationAtTheExactMillisecondButRetainsAccountAndSelection() throws Exception {
        existing(1002, NOW);
        db.update("INSERT INTO membership_decoration VALUES ('us26', '测试装扮', '/test.png', TRUE)");
        db.update("UPDATE membership_entitlement SET selected_decoration_code='us26' WHERE user_id=1002");
        var before = reader.get(1002, T.minusMillis(1));
        assertThat(before.goldName()).isTrue();
        assertThat(before.decorationCode()).isEqualTo("us26");
        for (var now : new Instant[]{T, T.plusMillis(1)}) {
            var view = reader.get(1002, now);
            assertThat(view.active()).isFalse();
            assertThat(view.goldName()).isFalse();
            assertThat(view.decorationCode()).isNull();
        }
        mvc.perform(get(ME).with(user("1002"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.expiresAt").value(T.toString()));
        mvc.perform(get("/api/v1/boards").with(user("1002"))).andExpect(status().isOk());
        assertThat(accounts.permissions(1002).canModerate()).isTrue();
        var id = order(1002, 1);
        verified(id);
        assertThat(service.applyVerifiedOrder(id)).isEqualTo(NOW.plusDays(30));
        assertThat(reader.get(1002, T).decorationCode()).isEqualTo("us26");
    }

    @Test
    void sessionDeterminesWhoseMembershipIsReturned() throws Exception {
        existing(1001, NOW.plusDays(1));
        mvc.perform(get(ME)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).with(user("1001")).queryParam("userId", "1002"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.goldName").value(true));
        db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1004");
        mvc.perform(get(ME).with(user("1004"))).andExpect(status().isForbidden());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void rollbackAndConcurrentFirstGrantsPreserveExactlyBothDurations() throws Exception {
        var name = "续费测试" + UUID.randomUUID();
        db.update("INSERT INTO app_user(display_name) VALUES (?)", name);
        long buyer = db.queryForObject("SELECT id FROM app_user WHERE display_name=?", Long.class, name);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = order(buyer, 1);
            var b = order(buyer, 2);
            tx.executeWithoutResult(status -> {
                verified(a);
                service.applyVerifiedOrder(a);
                status.setRollbackOnly();
            });
            assertThat(reader.get(buyer, T).expiresAt()).isNull();
            var barrier = new CyclicBarrier(2);
            var left = pool.submit(() -> grantAtBarrier(a, barrier));
            var right = pool.submit(() -> grantAtBarrier(b, barrier));
            left.get(15, TimeUnit.SECONDS);
            right.get(15, TimeUnit.SECONDS);
            assertThat(reader.get(buyer, T).expiresAt()).isEqualTo(T.plusSeconds(120L * 86400));
            assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_grant WHERE user_id=?",
                    Integer.class, buyer)).isEqualTo(2);
        } finally {
            db.update("DELETE FROM membership_grant WHERE user_id=?", buyer);
            db.update("DELETE FROM payment_transaction WHERE order_id IN " +
                    "(SELECT id FROM membership_order WHERE buyer_id=?)", buyer);
            db.update("DELETE FROM membership_order WHERE buyer_id=?", buyer);
            db.update("DELETE FROM membership_entitlement WHERE user_id=?", buyer);
            db.update("DELETE FROM app_user WHERE id=?", buyer);
        }
    }

    private LocalDateTime grantAtBarrier(String id, CyclicBarrier barrier) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        return tx.execute(status -> {
            verified(id);
            return service.applyVerifiedOrder(id);
        });
    }
}
