package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

class MembershipAlipayCheckoutIT extends MembershipPaymentSupport {
    private static final String DESKTOP = "{\"clientType\":\"DESKTOP\"}";

    private MockHttpServletRequestBuilder checkout(String id) {
        return action(id, "checkout").contentType(MediaType.APPLICATION_JSON).content(DESKTOP);
    }

    private void launch(String id, CheckoutClientType type) throws Exception {
        var body = mvc.perform(checkout(id).content("{\"clientType\":\"" + type + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.orderId").value(id))
                .andExpect(jsonPath("$.mode").value("REDIRECT"))
                .andExpect(jsonPath("$.expiresAt").value(mapper.findOwned(id, buyer).expiresAtUtc().toString()))
                .andReturn().getResponse().getContentAsByteArray();
        var url = JsonMapper.builder().build().readTree(body).get("url").stringValue();
        assertThat(URI.create(url).getPath()).isEqualTo("/vip/orders/" + id);
        assertThat(AlipayCheckoutSignerTest.verified(url, gateway.alipayPublicKey()))
                .containsEntry("app_id", "dev-alipay-app").containsEntry("method",
                        type == CheckoutClientType.DESKTOP ? "alipay.trade.page.pay" : "alipay.trade.wap.pay");
        assertThat(mapper.findOwned(id, buyer).providerRequestStarted()).isTrue();
    }

    private void notPayable(String id) throws Exception {
        mvc.perform(checkout(id)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_NOT_PAYABLE"));
    }

    @Test
    void bothDevicesReuseOneOrderAndOnlyVerifiedNotificationGrants() throws Exception {
        isolated(() -> {
            var id = ali(false);
            launch(id, CheckoutClientType.DESKTOP);
            launch(id, CheckoutClientType.MOBILE);
            assertThat(mapper.countByBuyer(buyer)).isEqualTo(1);
            noExpiry();
            notifyAli(signed(id, "TRADE_SUCCESS"), "success");
            mvc.perform(get(ORDER + id).with(user(Long.toString(buyer)))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.grantStatus").value("GRANTED"));
            mvc.perform(get("/api/v1/membership/me").with(user(Long.toString(buyer)))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.active").value(true))
                    .andExpect(jsonPath("$.expiresAt").value("2001-01-31T00:00:00.123Z"));
            expiry(30);
            notPayable(id);
        });
    }

    @Test
    void returnQueryWinsBeforeNotificationAndCancelPreservesThatGrant() throws Exception {
        isolated(() -> {
            var id = ali(false);
            launch(id, CheckoutClientType.MOBILE);
            stub(id, "TRADE_SUCCESS");
            expectAction(id, "refresh", "SUCCEEDED");
            notifyAli(signed(id, "TRADE_SUCCESS"), "success");
            state(id, "SUCCEEDED");
            expiry(30);
            var cancel = ali(false);
            launch(cancel, CheckoutClientType.DESKTOP);
            stub(cancel, "WAIT_BUYER_PAY");
            gateway.stubClose(cancel, ProviderCloseOutcome.CLOSED);
            expectAction(cancel, "close", "CLOSED");
            state(cancel, "CLOSED");
            expiry(30);
            notPayable(cancel);
        });
    }

    @Test
    void rejectsUnsupportedAndExpiredBeforeMarkingButCommitsBeforeGatewayFailure() throws Exception {
        isolated(() -> {
            var wechat = order(PaymentChannel.WECHAT_PAY, 1, false);
            mvc.perform(checkout(wechat)).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("FEATURE_UNAVAILABLE"));
            assertThat(mapper.findOwned(wechat, buyer).providerRequestStarted()).isFalse();
            var id = ali(false);
            gateway.stubCheckoutFailure(id);
            mvc.perform(checkout(id)).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("PROVIDER_UNAVAILABLE"));
            assertThat(mapper.findOwned(id, buyer).providerRequestStarted()).isTrue();
            mvc.perform(action(id, "close")).andExpect(status().isServiceUnavailable());
            state(id, "PENDING");
            var expired = ali(false);
            clock.now = mapper.findOwned(expired, buyer).expiresAtUtc();
            notPayable(expired);
            assertThat(mapper.findOwned(expired, buyer).providerRequestStarted()).isFalse();
            noExpiry();
        });
    }

    @Test
    void rejectsInvalidOrUnauthorizedRequestsWithoutStartingPayment() throws Exception {
        isolated(() -> {
            var id = ali(false);
            var path = ORDER + id + "/checkout";
            for (var request : List.of(checkout("bad"), checkout("A".repeat(32)), checkout(id).param("paid", "true"),
                    checkout(id).content("{}"), checkout(id).content("{\"clientType\":1}"),
                    checkout(id).content("{\"clientType\":\"MOBILE\",\"amount\":1}"))) {
                mvc.perform(request).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            }
            mvc.perform(post(path).with(csrf().asHeader()).contentType(MediaType.APPLICATION_JSON).content(DESKTOP))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post(path).with(user(Long.toString(buyer))).contentType(MediaType.APPLICATION_JSON).content(DESKTOP))
                    .andExpect(status().isForbidden());
            String name = "other-" + UUID.randomUUID();
            db.update("INSERT INTO app_user(display_name) VALUES (?)", name);
            try {
                var other = db.queryForObject("SELECT id FROM app_user WHERE display_name=?", Long.class, name);
                mvc.perform(post(path).with(user(other.toString())).with(csrf().asHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(DESKTOP))
                        .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
            } finally {
                db.update("DELETE FROM app_user WHERE display_name=?", name);
            }
            db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=?", buyer);
            mvc.perform(checkout(id)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
            assertThat(mapper.findOwned(id, buyer).providerRequestStarted()).isFalse();
        });
    }
}
