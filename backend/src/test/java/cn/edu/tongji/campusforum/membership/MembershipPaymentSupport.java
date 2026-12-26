package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentFixtures.alipay;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(MembershipPaymentSupport.Time.class)
abstract class MembershipPaymentSupport {
    static final String ALI = "/api/v1/payments/alipay/notify";
    static final String WX = "/api/v1/payments/wechat/notify";
    static final String ORDER = "/api/v1/membership/orders/";

    @TestConfiguration(proxyBeanMethods = false)
    static class Time {
        @Bean @Primary
        PaymentFixtures.TestClock paymentClock() { return new PaymentFixtures.TestClock(); }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired SqlSession sql;
    @Autowired PaymentFixtures.TestClock clock;
    @Autowired DevTestPaymentGateway gateway;
    @Autowired PaymentRefreshRateLimiter limiter;
    @Autowired MembershipOrderService orders;
    @Autowired MembershipOrderReconciliationScheduler scheduler;
    @MockitoSpyBean MembershipOrderMapper mapper;
    long buyer;

    interface Scenario { void run() throws Exception; }

    void isolated(Scenario scenario) throws Exception {
        clock.now = PaymentFixtures.NOW;
        gateway.reset();
        limiter.clear();
        var name = "payment-" + UUID.randomUUID();
        db.update("INSERT INTO app_user(display_name) VALUES (?)", name);
        buyer = db.queryForObject("SELECT id FROM app_user WHERE display_name=?", Long.class, name);
        try {
            var real = sql.getMapper(MembershipOrderMapper.class);
            doAnswer(call -> real.expired(call.getArgument(0), call.getArgument(1), call.getArgument(2))
                    .stream().filter(row -> row.buyerId() == buyer).toList())
                    .when(mapper).expired(any(LocalDateTime.class), any(LocalDateTime.class), any(String.class));
            scenario.run();
        } finally {
            gateway.reset();
            limiter.clear();
            clock.now = PaymentFixtures.NOW;
            db.update("DELETE FROM membership_grant WHERE user_id=?", buyer);
            db.update("DELETE FROM payment_transaction WHERE order_id IN (SELECT id FROM membership_order WHERE buyer_id=?)", buyer);
            db.update("DELETE FROM membership_order WHERE buyer_id=?", buyer);
            db.update("DELETE FROM membership_entitlement WHERE user_id=?", buyer);
            db.update("DELETE FROM app_user WHERE id=? AND display_name=?", buyer, name);
        }
    }

    String order(PaymentChannel channel, long plan, boolean started) {
        var id = orders.createOrder(buyer, new OrderInput(plan, channel, UUID.randomUUID().toString())).id();
        if (started) db.update("UPDATE membership_order SET provider_request_started=TRUE WHERE id=?", id);
        return id;
    }

    String ali(boolean started) { return order(PaymentChannel.ALIPAY, 1, started); }

    Map<String, String> signed(String id, String state) throws Exception {
        return gateway.signAlipay(alipay(id, 1000, state));
    }

    void stub(String id, String state) throws Exception {
        var payment = gateway.verifyAlipayNotification(signed(id, state));
        gateway.stubQuery(id, () -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return payment;
        });
    }

    MockHttpServletRequestBuilder form(Map<String, String> params) {
        var request = post(ALI).contentType(MediaType.APPLICATION_FORM_URLENCODED);
        params.forEach((name, value) -> request.param(name, value));
        return request;
    }

    void notifyAli(Map<String, String> params, String expected) throws Exception {
        mvc.perform(form(params)).andExpect(status().isOk()).andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string(expected));
    }

    MockHttpServletRequestBuilder wx(byte[] body, WechatNotificationHeaders headers) {
        return post(WX).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("Wechatpay-Timestamp", headers.timestamp()).header("Wechatpay-Nonce", headers.nonce())
                .header("Wechatpay-Serial", headers.serial()).header("Wechatpay-Signature", headers.signature());
    }

    MockHttpServletRequestBuilder wx(byte[] body) throws Exception {
        return wx(body, gateway.signWechat(body, clock.instant().getEpochSecond()));
    }

    MockHttpServletRequestBuilder action(String id, String operation) {
        return post(ORDER + id + "/" + operation).with(user(Long.toString(buyer))).with(csrf().asHeader());
    }

    void expectAction(String id, String operation, String expected) throws Exception {
        mvc.perform(action(id, operation)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.paymentStatus").value(expected))
                .andExpect(jsonPath("$.grantStatus").value(expected.equals("SUCCEEDED") ? "GRANTED" : "NOT_GRANTED"));
    }

    void state(String id, String expected) {
        var row = mapper.findOwned(id, buyer);
        boolean paid = expected.equals("SUCCEEDED");
        assertThat(row.paymentStatus()).isEqualTo(expected);
        assertThat(row.grantStatus()).isEqualTo(paid ? "GRANTED" : "NOT_GRANTED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM payment_transaction WHERE order_id=?", Integer.class, id))
                .isEqualTo(paid ? 1 : 0);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_grant WHERE order_id=?", Integer.class, id))
                .isEqualTo(paid ? 1 : 0);
        if (!paid) {
            assertThat(row.paidAt()).isNull();
            assertThat(row.grantedAt()).isNull();
            assertThat(row.grantedUntil()).isNull();
        }
    }

    void noExpiry() {
        assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_entitlement WHERE user_id=?", Integer.class, buyer))
                .isZero();
    }

    void expiry(int days) {
        assertThat(db.queryForObject("SELECT expires_at FROM membership_entitlement WHERE user_id=?", LocalDateTime.class, buyer))
                .isEqualTo(PaymentResultService.utc(clock.instant()).plusDays(days));
    }
}
