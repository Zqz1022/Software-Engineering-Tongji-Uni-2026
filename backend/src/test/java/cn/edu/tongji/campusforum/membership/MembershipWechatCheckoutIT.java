package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentFixtures.wechat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class MembershipWechatCheckoutIT extends MembershipPaymentSupport {
    private static final String DESKTOP = "{\"clientType\":\"DESKTOP\"}";

    private String create() { return order(PaymentChannel.WECHAT_PAY, 1, false); }

    private MockHttpServletRequestBuilder checkout(String id) {
        return action(id, "checkout").contentType(MediaType.APPLICATION_JSON).content(DESKTOP);
    }

    private void launch(String id) throws Exception {
        mvc.perform(checkout(id)).andExpect(status().isOk()).andExpect(jsonPath("$.orderId").value(id))
                .andExpect(jsonPath("$.mode").value("QR_CODE"))
                .andExpect(jsonPath("$.url").value("weixin://wxpay/bizpayurl?pr=dev" + id.substring(0, 16)))
                .andExpect(jsonPath("$.expiresAt").value(mapper.findOwned(id, buyer).expiresAtUtc().toString()));
        assertThat(mapper.findOwned(id, buyer).providerRequestStarted()).isTrue();
    }

    private void notPayable(String id) throws Exception {
        mvc.perform(checkout(id)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_NOT_PAYABLE"));
    }

    private byte[] envelope(Map<String, Object> transaction) throws Exception {
        return gateway.envelope(gateway.encryptWechat(transaction));
    }

    private void stubWechat(String id, String state) throws Exception {
        byte[] body = envelope(wechat(id, state));
        var verified = gateway.verifyWechatNotification(body, gateway.signWechat(body, clock.instant().getEpochSecond()));
        gateway.stubQuery(id, () -> verified);
    }

    @Test
    void nativeRetriesAndH5ShareOneOrderAndReplayGrantsOnlyOnce() throws Exception {
        isolated(() -> {
            var id = create();
            launch(id);
            launch(id);
            mvc.perform(checkout(id).content("{\"clientType\":\"MOBILE\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.orderId").value(id))
                    .andExpect(jsonPath("$.mode").value("REDIRECT"))
                    .andExpect(jsonPath("$.url").value("http://127.0.0.1:5173/vip/orders/" + id + "?from=wechat&mode=h5"));
            assertThat(mapper.findOwned(id, buyer).providerRequestStarted()).isTrue();
            assertThat(mapper.countByBuyer(buyer)).isEqualTo(1);
            noExpiry();
            byte[] body = envelope(wechat(id, "SUCCESS"));
            var headers = gateway.signWechat(body, clock.instant().getEpochSecond());
            mvc.perform(wx(body, headers)).andExpect(status().isNoContent());
            mvc.perform(get(ORDER + id).with(user(Long.toString(buyer)))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.grantStatus").value("GRANTED"));
            mvc.perform(get("/api/v1/membership/me").with(user(Long.toString(buyer)))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.active").value(true))
                    .andExpect(jsonPath("$.expiresAt").value("2001-01-31T00:00:00.123Z"));
            mvc.perform(wx(body, headers)).andExpect(status().isNoContent());
            state(id, "SUCCEEDED");
            expiry(30);
            notPayable(id);
        });
    }

    @Test
    void refreshWinsBeforeNotificationAndUnpaidTimeoutPreservesExistingExpiry() throws Exception {
        isolated(() -> {
            var paid = create();
            launch(paid);
            stubWechat(paid, "SUCCESS");
            expectAction(paid, "refresh", "SUCCEEDED");
            expiry(30);
            mvc.perform(wx(envelope(wechat(paid, "SUCCESS")))).andExpect(status().isNoContent());
            state(paid, "SUCCEEDED");
            expiry(30);
            var unpaid = create();
            launch(unpaid);
            stubWechat(unpaid, "NOTPAY");
            gateway.stubClose(unpaid, ProviderCloseOutcome.CLOSED);
            clock.now = mapper.findOwned(unpaid, buyer).expiresAtUtc();
            scheduler.reconcileExpiredOrders();
            state(unpaid, "CLOSED");
            notPayable(unpaid);
            clock.now = PaymentFixtures.NOW;
            expiry(30);
        });
    }

    private void reject(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FAIL"));
    }

    @Test
    void invalidSignaturesCiphertextAndBusinessFieldsCannotGrantAfterCheckoutFailure() throws Exception {
        isolated(() -> {
            var id = create();
            gateway.stubCheckoutFailure(id);
            mvc.perform(checkout(id)).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("PROVIDER_UNAVAILABLE"));
            assertThat(mapper.findOwned(id, buyer).providerRequestStarted()).isTrue();
            var transaction = wechat(id, "SUCCESS");
            byte[] body = envelope(transaction);
            long now = clock.instant().getEpochSecond();
            var headers = gateway.signWechat(body, now);
            reject(wx(envelope(transaction), headers));
            reject(wx(body, new WechatNotificationHeaders(headers.timestamp(), headers.nonce(), "other", headers.signature())));
            reject(wx(body, gateway.signWechat(body, now - 301)));
            var resource = gateway.encryptWechat(transaction);
            resource.put("associated_data", "changed");
            reject(wx(gateway.envelope(resource)));
            transaction.put("mchid", "foreign");
            reject(wx(envelope(transaction)));
            for (var amount : List.of(Map.of("total", 999, "currency", "CNY"), Map.of("total", 1000, "currency", "USD"))) {
                var wrong = wechat(id, "SUCCESS");
                wrong.put("amount", amount);
                reject(wx(envelope(wrong)));
            }
            state(id, "PENDING");
            noExpiry();
        });
    }

    @Test
    void rejectsInvalidOrUnauthorizedRequestsWithoutStartingPayment() throws Exception {
        isolated(() -> {
            var id = create();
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
