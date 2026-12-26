package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.util.function.Function;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;

class MembershipCheckoutServiceTest {
    @ParameterizedTest
    @CsvSource({"ALIPAY,DESKTOP,ALIPAY_DESKTOP_ENABLED", "ALIPAY,MOBILE,ALIPAY_MOBILE_ENABLED",
            "WECHAT_PAY,DESKTOP,WECHAT_PAY_NATIVE_ENABLED", "WECHAT_PAY,MOBILE,WECHAT_PAY_H5_ENABLED"})
    void disabledModeDoesNotStartPayment(PaymentChannel channel, CheckoutClientType type, String flag) {
        var env = new MockEnvironment().withProperty(flag, "false");
        env.setActiveProfiles("test");
        var orders = mock(MembershipOrderMapper.class);
        var results = mock(PaymentResultService.class);
        var gateway = mock(PaymentGateway.class);
        var clock = new PaymentFixtures.TestClock();
        var service = new MembershipCheckoutService(mock(AccountPolicy.class), orders, results,
                new PaymentChannels(env), gateway, clock);
        var now = PaymentResultService.utc(clock.instant());
        var id = PaymentFixtures.ID;
        var row = new Row(id, channel, 1, "VIP", 1000, "CNY", 30, "PENDING", "NOT_GRANTED", now,
                now.plusMinutes(15), null, null, null, 42, false);
        when(orders.findOwned(id, 42)).thenReturn(row);
        when(results.locked(eq(id), any())).thenAnswer(call -> call.<Function<Row, Row>>getArgument(1).apply(row));
        assertThatThrownBy(() -> service.checkoutOrder(42, id, new CheckoutInput(type)))
                .isInstanceOfSatisfying(BusinessException.class, failure -> {
                    assertThat(failure.status()).isEqualTo(503);
                    assertThat(failure.code()).isEqualTo("FEATURE_UNAVAILABLE");
                });
        verify(orders, never()).markProviderRequestStarted(any());
        verifyNoInteractions(gateway);
    }
}
