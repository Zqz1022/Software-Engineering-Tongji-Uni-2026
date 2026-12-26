package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentFixtures.alipay;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class MembershipOrderQueryIT extends MembershipPaymentSupport {
    private static final String LIST = "/api/v1/membership/orders";
    private static final String ME = "/api/v1/membership/me";

    private MockHttpServletRequestBuilder read(String path) {
        return get(path).with(user(Long.toString(buyer)));
    }

    @Test
    void pagesOnlyOwnedSnapshotsWithDeterministicTies() throws Exception {
        isolated(() -> {
            var name = "other-" + UUID.randomUUID();
            db.update("INSERT INTO app_user(display_name) VALUES (?)", name);
            long other = db.queryForObject("SELECT id FROM app_user WHERE display_name=?", Long.class, name);
            try {
                var foreign = orders.createOrder(other,
                        new OrderInput(1L, PaymentChannel.ALIPAY, UUID.randomUUID().toString())).id();
                mvc.perform(read(LIST)).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty())
                        .andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.page").value(1))
                        .andExpect(jsonPath("$.size").value(20));
                var ties = Stream.of(ali(true), ali(true)).sorted(Comparator.reverseOrder()).toList();
                clock.now = clock.now.plusMillis(1);
                var newest = ali(true);
                gateway.stubQuery(newest, () -> { throw new AssertionError("GET must not query payment provider"); });
                mvc.perform(read(LIST).param("size", "2")).andExpect(status().isOk())
                        .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.size").value(2))
                        .andExpect(jsonPath("$.items.length()").value(2))
                        .andExpect(jsonPath("$.items[0].id").value(newest))
                        .andExpect(jsonPath("$.items[1].id").value(ties.getFirst()));
                mvc.perform(read(LIST).param("size", "2").param("page", "2")).andExpect(status().isOk())
                        .andExpect(jsonPath("$.page").value(2)).andExpect(jsonPath("$.total").value(3))
                        .andExpect(jsonPath("$.items.length()").value(1))
                        .andExpect(jsonPath("$.items[0].id").value(ties.getLast()));
                for (var page : List.of("3", "9007199254740991")) {
                    mvc.perform(read(LIST).param("page", page).param("size", "2")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.page").value(Long.parseLong(page)))
                            .andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.total").value(3));
                }
                snapshot(newest, "PENDING");
                noExpiry();
                for (var id : List.of(foreign, "0".repeat(32))) {
                    mvc.perform(read(ORDER + id)).andExpect(status().isNotFound())
                            .andExpect(jsonPath("$.code").value("NOT_FOUND"));
                }
            } finally {
                db.update("DELETE FROM membership_order WHERE buyer_id=?", other);
                db.update("DELETE FROM app_user WHERE id=? AND display_name=?", other, name);
            }
        });
    }

    @Test
    void rejectsInvalidInputAndRequiresActiveSession() throws Exception {
        isolated(() -> {
            var path = ORDER + ali(true);
            for (var request : List.of(read(LIST).param("buyerId", "1001"), read(LIST).param("page", "1", "2"),
                    read(LIST).param("size", "10", "20"), read(LIST).param("page", "0"),
                    read(LIST).param("size", "101"), read(LIST).param("page", "+1"),
                    read(ORDER + "bad"), read(ORDER + "A".repeat(32)), read(path).param("paid", "true"),
                    read(path).param("buyerId", Long.toString(buyer)))) {
                mvc.perform(request).andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            }
            db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=?", buyer);
            for (var endpoint : List.of(LIST, path)) {
                mvc.perform(get(endpoint)).andExpect(status().isUnauthorized());
                mvc.perform(read(endpoint)).andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
            }
        });
    }

    @Test
    void delayedPaymentsKeepHistoricalGrantSeparateFromTotal() throws Exception {
        isolated(() -> {
            var first = ali(true);
            stub(first, "TRADE_SUCCESS");
            expectAction(first, "refresh", "SUCCEEDED");
            checkExpiry(first, 30, 30);
            var second = order(PaymentChannel.ALIPAY, 2, true);
            var payment = gateway.verifyAlipayNotification(gateway.signAlipay(alipay(second, 2700, "TRADE_SUCCESS")));
            gateway.stubQuery(second, () -> payment);
            expectAction(second, "refresh", "SUCCEEDED");
            gateway.reset();
            checkExpiry(second, 120, 120);
            checkExpiry(first, 30, 120);
            state(first, "SUCCEEDED");
            state(second, "SUCCEEDED");
        });
    }

    private void checkExpiry(String id, int grantedDays, int totalDays) throws Exception {
        mvc.perform(read(ORDER + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.grantStatus").value("GRANTED"))
                .andExpect(jsonPath("$.grantedUntil").value(clock.instant().plus(grantedDays, ChronoUnit.DAYS).toString()));
        mvc.perform(read(ME)).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.expiresAt").value(clock.instant().plus(totalDays, ChronoUnit.DAYS).toString()));
    }

    private String snapshot(String id, String expected) throws Exception {
        return mvc.perform(read(ORDER + id)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.paymentStatus").value(expected)).andExpect(jsonPath("$.buyerId").doesNotExist())
                .andExpect(jsonPath("$.plan.priceFen").value(1000)).andReturn().getResponse().getContentAsString();
    }

    @Test
    void readsClosedAndPendingWithoutReconciliationEvenAfterFailures() throws Exception {
        isolated(() -> {
            var closed = ali(true);
            stub(closed, "TRADE_CLOSED");
            expectAction(closed, "refresh", "CLOSED");
            gateway.reset();
            snapshot(closed, "CLOSED");
            var pending = ali(true);
            var saved = snapshot(pending, "PENDING");
            mvc.perform(action(pending, "refresh")).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("PROVIDER_UNAVAILABLE"));
            assertThat(snapshot(pending, "PENDING")).isEqualTo(saved);
            mvc.perform(action(pending, "refresh")).andExpect(status().isTooManyRequests())
                    .andExpect(header().string("Retry-After", "5")).andExpect(jsonPath("$.code").value("RATE_LIMITED"));
            assertThat(snapshot(pending, "PENDING")).isEqualTo(saved);
            state(pending, "PENDING");
            state(closed, "CLOSED");
            noExpiry();
        });
    }
}
