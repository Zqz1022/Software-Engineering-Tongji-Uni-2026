package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentFixtures.alipay;
import static cn.edu.tongji.campusforum.membership.PaymentFixtures.wechat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class MembershipPaymentIdempotencyIT extends MembershipPaymentSupport {
    @Test
    void bothProvidersAcknowledgeCommittedReplaysOnlyOnce() throws Exception {
        isolated(() -> {
            var first = ali(true);
            var form = signed(first, "TRADE_SUCCESS");
            var second = order(PaymentChannel.WECHAT_PAY, 1, true);
            var body = gateway.envelope(gateway.encryptWechat(wechat(second, "SUCCESS")));
            var headers = gateway.signWechat(body, clock.instant().getEpochSecond());
            for (int attempt = 0; attempt < 2; attempt++) {
                notifyAli(form, "success");
                mvc.perform(wx(body, headers)).andExpect(status().isNoContent()).andExpect(content().string(""));
            }
            state(first, "SUCCEEDED");
            state(second, "SUCCEEDED");
            expiry(60);
            expectAction(first, "refresh", "SUCCEEDED");
            expectAction(second, "close", "SUCCEEDED");
            var conflict = alipay(first, 1000, "TRADE_SUCCESS");
            conflict.put("trade_no", "different-" + first);
            notifyAli(gateway.signAlipay(conflict), "failure");
            conflict.put("out_trade_no", ali(false));
            conflict.put("trade_no", form.get("trade_no"));
            notifyAli(gateway.signAlipay(conflict), "failure");
            state(conflict.get("out_trade_no"), "PENDING");
            expiry(60);
        });
    }

    @Test
    void onlyExactNotifyPostsArePublicAndExempt() throws Exception {
        isolated(() -> {
            for (String path : List.of(ALI, WX)) {
                mvc.perform(get(path)).andExpect(status().isUnauthorized());
                mvc.perform(put(path)).andExpect(status().isForbidden());
                mvc.perform(post(path + "/extra")).andExpect(status().isForbidden());
            }
            var id = ali(false);
            mvc.perform(post(ALI)).andExpect(status().isOk()).andExpect(content().string("failure"));
            mvc.perform(form(signed(id, "TRADE_SUCCESS")).contentType("application/json"))
                    .andExpect(status().isOk()).andExpect(content().string("failure"));
            mvc.perform(form(signed(id, "TRADE_SUCCESS")).param("trade_no", "another"))
                    .andExpect(status().isOk()).andExpect(content().string("failure"));
            rejectWx(post(WX).contentType("application/json").content("{}"));
            for (String operation : List.of("refresh", "close")) {
                var path = ORDER + id + "/" + operation;
                mvc.perform(post(path).with(csrf().asHeader())).andExpect(status().isUnauthorized());
                mvc.perform(post(path).with(user(Long.toString(buyer)))).andExpect(status().isForbidden());
                mvc.perform(post(path).with(user("1001")).with(csrf().asHeader())).andExpect(status().isNotFound());
                mvc.perform(action("BAD", operation)).andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
                mvc.perform(action(id, operation).queryParam("paid", "true")).andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            }
            db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=?", buyer);
            for (String operation : List.of("refresh", "close")) {
                mvc.perform(action(id, operation)).andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
            }
            state(id, "PENDING");
        });
    }

    @Test
    void untrustedAndMismatchedNotificationsLeaveBothOrdersUntouched() throws Exception {
        isolated(() -> {
            var first = ali(true);
            var second = order(PaymentChannel.WECHAT_PAY, 1, true);
            var invalid = signed(first, "TRADE_SUCCESS");
            invalid.put("sign", "bad");
            notifyAli(invalid, "failure");
            notifyAli(gateway.signAlipay(alipay(first, 1, "TRADE_SUCCESS")), "failure");
            notifyAli(signed(second, "TRADE_SUCCESS"), "failure");
            notifyAli(signed("0".repeat(32), "TRADE_SUCCESS"), "failure");
            var transaction = wechat(second, "SUCCESS");
            var resource = gateway.encryptWechat(transaction);
            var body = gateway.envelope(resource);
            var headers = gateway.signWechat(body, clock.instant().getEpochSecond());
            rejectWx(wx(body, new WechatNotificationHeaders(headers.timestamp(), headers.nonce(), headers.serial(), "bad")));
            rejectWx(wx(body, gateway.signWechat(body, clock.instant().getEpochSecond() - 301)));
            resource.put("associated_data", "changed");
            rejectWx(wx(gateway.envelope(resource)));
            for (var amount : List.of(Map.of("total", 1001, "currency", "CNY"), Map.of("total", 1000, "currency", "USD"))) {
                transaction.put("amount", amount);
                rejectWx(wx(gateway.envelope(gateway.encryptWechat(transaction))));
            }
            state(first, "PENDING");
            state(second, "PENDING");
            noExpiry();
        });
    }

    private void rejectWx(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FAIL"));
    }

    private void race(Scenario left, Scenario right) throws Exception {
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); left.run(); return true; });
            var second = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); right.run(); return true; });
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        }
    }

    @Test
    void duplicateNotificationsAndConcurrentRefreshGrantOncePerOrder() throws Exception {
        isolated(() -> {
            var first = ali(true);
            var form = signed(first, "TRADE_SUCCESS");
            race(() -> notifyAli(form, "success"), () -> notifyAli(form, "success"));
            state(first, "SUCCEEDED");
            expiry(30);
            var second = ali(true);
            stub(second, "TRADE_SUCCESS");
            var another = signed(second, "TRADE_SUCCESS");
            race(() -> notifyAli(another, "success"), () -> expectAction(second, "refresh", "SUCCEEDED"));
            state(second, "SUCCEEDED");
            expiry(60);
        });
    }

    @Test
    void concurrentFirstOrdersSerializeOnBuyerEvenWithoutEntitlement() throws Exception {
        isolated(() -> {
            var first = ali(true);
            var second = order(PaymentChannel.ALIPAY, 2, true);
            var monthly = signed(first, "TRADE_SUCCESS");
            var quarterly = gateway.signAlipay(alipay(second, 2700, "TRADE_FINISHED"));
            race(() -> notifyAli(monthly, "success"), () -> notifyAli(quarterly, "success"));
            state(first, "SUCCEEDED");
            state(second, "SUCCEEDED");
            expiry(120);
        });
    }

    @Test
    void refreshUsesFiveSecondWindowAndLocalExpiryOrVerifiedQuery() throws Exception {
        isolated(() -> {
            var local = ali(false);
            expectAction(local, "refresh", "PENDING");
            mvc.perform(action(local, "refresh")).andExpect(status().isTooManyRequests())
                    .andExpect(header().string("Retry-After", "5")).andExpect(jsonPath("$.code").value("RATE_LIMITED"));
            clock.now = clock.now.plusSeconds(5);
            expectAction(local, "refresh", "PENDING");
            clock.now = PaymentFixtures.NOW.plusSeconds(1800);
            expectAction(local, "refresh", "CLOSED");
            state(local, "CLOSED");
            var started = ali(true);
            stub(started, "TRADE_SUCCESS");
            expectAction(started, "refresh", "SUCCEEDED");
            state(started, "SUCCEEDED");
            expiry(30);
        });
    }

    @Test
    void trustedSuccessWinsBeforeDuringAndAfterClose() throws Exception {
        isolated(() -> {
            var late = ali(false);
            expectAction(late, "close", "CLOSED");
            notifyAli(signed(late, "WAIT_BUYER_PAY"), "success");
            state(late, "CLOSED");
            notifyAli(signed(late, "TRADE_SUCCESS"), "success");
            notifyAli(signed(late, "TRADE_CLOSED"), "success");
            notifyAli(signed(late, "WAIT_BUYER_PAY"), "success");
            expectAction(late, "close", "SUCCEEDED");
            state(late, "SUCCEEDED");
            var unpaid = ali(true);
            stub(unpaid, "WAIT_BUYER_PAY");
            gateway.stubClose(unpaid, ProviderCloseOutcome.CLOSED);
            expectAction(unpaid, "close", "CLOSED");
            var closed = ali(true);
            stub(closed, "TRADE_CLOSED");
            expectAction(closed, "close", "CLOSED");
            var paid = ali(true);
            stub(paid, "TRADE_SUCCESS");
            expectAction(paid, "close", "SUCCEEDED");
            var racing = ali(true);
            var pending = gateway.verifyAlipayNotification(signed(racing, "WAIT_BUYER_PAY"));
            var success = gateway.verifyAlipayNotification(signed(racing, "TRADE_SUCCESS"));
            var calls = new AtomicInteger();
            gateway.stubQuery(racing, () -> calls.getAndIncrement() == 0 ? pending : success);
            gateway.stubClose(racing, ProviderCloseOutcome.ALREADY_PAID);
            expectAction(racing, "close", "SUCCEEDED");
            assertThat(calls.get()).isEqualTo(2);
            state(racing, "SUCCEEDED");
            expiry(90);
        });
    }

    @Test
    void staleCloseConfirmationCannotOverwriteConcurrentSuccess() throws Exception {
        isolated(() -> {
            var id = ali(true);
            var pending = gateway.verifyAlipayNotification(signed(id, "WAIT_BUYER_PAY"));
            var success = signed(id, "TRADE_SUCCESS");
            var queried = new CyclicBarrier(2);
            var committed = new CyclicBarrier(2);
            gateway.stubQuery(id, () -> {
                try {
                    queried.await(5, TimeUnit.SECONDS);
                    committed.await(10, TimeUnit.SECONDS);
                    return pending;
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                }
            });
            gateway.stubClose(id, ProviderCloseOutcome.CLOSED);
            race(() -> expectAction(id, "close", "SUCCEEDED"), () -> {
                queried.await(5, TimeUnit.SECONDS);
                notifyAli(success, "success");
                committed.await(10, TimeUnit.SECONDS);
            });
            state(id, "SUCCEEDED");
            expiry(30);
        });
    }

    @Test
    void reconciliationProcessesOnlyExpiredPendingOrders() throws Exception {
        isolated(() -> {
            var local = ali(false);
            var paid = ali(true);
            var unpaid = ali(true);
            stub(paid, "TRADE_SUCCESS");
            stub(unpaid, "WAIT_BUYER_PAY");
            gateway.stubClose(unpaid, ProviderCloseOutcome.CLOSED);
            clock.now = clock.now.plusSeconds(1800);
            var fresh = ali(false);
            scheduler.reconcileExpiredOrders();
            scheduler.reconcileExpiredOrders();
            state(local, "CLOSED");
            state(paid, "SUCCEEDED");
            state(unpaid, "CLOSED");
            state(fresh, "PENDING");
            expiry(30);
        });
    }
}
