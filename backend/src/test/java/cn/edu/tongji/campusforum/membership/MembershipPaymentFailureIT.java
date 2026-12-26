package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentFixtures.wechat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

class MembershipPaymentFailureIT extends MembershipPaymentSupport {
    @MockitoSpyBean RenewalMapper renewals;

    private AtomicInteger failAfterFinish(String id, int failures, boolean transientFailure) {
        var calls = new AtomicInteger();
        var real = sql.getMapper(RenewalMapper.class);
        doAnswer(call -> {
            int updated = real.finish(id, call.getArgument(1), call.getArgument(2), call.getArgument(3));
            assertThat(updated).isOne();
            if (calls.incrementAndGet() <= failures) {
                if (transientFailure) throw new CannotAcquireLockException("busy");
                throw new IllegalStateException("injected failure");
            }
            return updated;
        }).when(renewals).finish(eq(id), any(LocalDateTime.class), any(LocalDateTime.class), any(LocalDateTime.class));
        return calls;
    }

    @Test
    void alipayRollsBackAllWritesAndAcknowledgesOnlyCommittedRetry() throws Exception {
        isolated(() -> {
            var id = ali(true);
            var form = signed(id, "TRADE_SUCCESS");
            var calls = failAfterFinish(id, 1, false);
            mvc.perform(form(form)).andExpect(status().isInternalServerError()).andExpect(content().string("failure"));
            state(id, "PENDING");
            noExpiry();
            notifyAli(form, "success");
            notifyAli(form, "success");
            assertThat(calls.get()).isEqualTo(2);
            state(id, "SUCCEEDED");
            expiry(30);
        });
    }

    @Test
    void wechatFailureDoesNotAcknowledgeAndRefreshRepairsOnce() throws Exception {
        isolated(() -> {
            var id = order(PaymentChannel.WECHAT_PAY, 1, true);
            var body = gateway.envelope(gateway.encryptWechat(wechat(id, "SUCCESS")));
            var headers = gateway.signWechat(body, clock.instant().getEpochSecond());
            failAfterFinish(id, 1, false);
            mvc.perform(wx(body, headers)).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("FAIL"));
            state(id, "PENDING");
            noExpiry();
            gateway.stubQuery(id, () -> gateway.verifyWechatNotification(body, headers));
            expectAction(id, "refresh", "SUCCEEDED");
            mvc.perform(wx(body, headers)).andExpect(status().isNoContent());
            state(id, "SUCCEEDED");
            expiry(30);
        });
    }

    @Test
    void twoTransientRollbacksThenThirdAttemptCommits() throws Exception {
        isolated(() -> {
            var id = ali(true);
            var calls = failAfterFinish(id, 2, true);
            notifyAli(signed(id, "TRADE_SUCCESS"), "success");
            assertThat(calls.get()).isEqualTo(3);
            state(id, "SUCCEEDED");
            expiry(30);
        });
    }

    @Test
    void thirdTransientRollbackStopsAndReturnsFailure() throws Exception {
        isolated(() -> {
            var id = ali(true);
            var calls = failAfterFinish(id, 3, true);
            mvc.perform(form(signed(id, "TRADE_SUCCESS"))).andExpect(status().isInternalServerError())
                    .andExpect(content().string("failure"));
            assertThat(calls.get()).isEqualTo(3);
            state(id, "PENDING");
            noExpiry();
        });
    }

    @Test
    void outagesAmbiguousCloseAndWrongOrderResponsesNeverChangeLocalState() throws Exception {
        isolated(() -> {
            var id = ali(true);
            for (String operation : List.of("refresh", "close")) unavailable(id, operation);
            stub(id, "WAIT_BUYER_PAY");
            unavailable(id, "close");
            gateway.stubClose(id, ProviderCloseOutcome.ALREADY_PAID);
            unavailable(id, "close");
            var other = ali(true);
            var wrong = gateway.verifyAlipayNotification(signed(other, "TRADE_SUCCESS"));
            gateway.stubQuery(id, () -> wrong);
            unavailable(id, "close");
            state(other, "PENDING");
            noExpiry();
        });
    }

    private void unavailable(String id, String operation) throws Exception {
        mvc.perform(action(id, operation)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("PROVIDER_UNAVAILABLE"));
        state(id, "PENDING");
    }

    @Test
    void outageDoesNotBlockLaterExpiredOrdersOrBoardAccess() throws Exception {
        isolated(() -> {
            var blocked = ali(true);
            clock.now = clock.now.plusSeconds(1);
            var next = ali(false);
            clock.now = clock.now.plusSeconds(1800);
            scheduler.reconcileExpiredOrders();
            state(blocked, "PENDING");
            state(next, "CLOSED");
            noExpiry();
            mvc.perform(get("/api/v1/boards").with(user(Long.toString(buyer)))).andExpect(status().isOk());
        });
    }
}
