package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class PaymentChannelsTest {
    private final MockEnvironment environment = new MockEnvironment();

    @Test
    void noDemoCapabilitiesOutsideIsolatedProfiles() {
        for (String[] profiles : new String[][]{{}, {"prod"}, {"staging"}, {"dev", "prod"}}) {
            environment.setActiveProfiles(profiles);
            assertThat(new PaymentChannels(environment).options())
                    .containsExactly(new PaymentChannels.Option(PaymentChannel.ALIPAY, false, false),
                            new PaymentChannels.Option(PaymentChannel.WECHAT_PAY, false, false));
        }
    }

    @Test
    void cannotTurnAConfigurationFlagIntoAnUnimplementedLiveAdapter() {
        environment.setActiveProfiles("prod");
        environment.setProperty("WECHAT_PAY_H5_ENABLED", "true");
        assertThatThrownBy(() -> new PaymentChannels(environment))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("WECHAT_PAY_H5_ENABLED");
    }

    @Test
    void demoModesCanBeDisabledIndependently() {
        environment.setActiveProfiles("dev");
        environment.setProperty("ALIPAY_DESKTOP_ENABLED", "false");
        environment.setProperty("ALIPAY_MOBILE_ENABLED", "false");
        environment.setProperty("WECHAT_PAY_NATIVE_ENABLED", "false");
        var channels = new PaymentChannels(environment);
        assertThat(channels.available(PaymentChannel.ALIPAY)).isFalse();
        assertThat(channels.available(PaymentChannel.WECHAT_PAY)).isTrue();
        assertThat(channels.options().getLast().desktopEnabled()).isFalse();
    }
}
