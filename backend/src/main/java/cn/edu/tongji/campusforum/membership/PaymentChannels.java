package cn.edu.tongji.campusforum.membership;

import java.util.List;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
class PaymentChannels {
    record Option(PaymentChannel channel, boolean desktopEnabled, boolean mobileEnabled) {}

    private final List<Option> options;

    PaymentChannels(Environment environment) {
        boolean demo = environment.matchesProfiles("dev", "test") && !environment.matchesProfiles("prod");
        boolean live = !demo && AlipayLiveConfig.isComplete(environment);
        boolean wechat = !demo && WechatPayLiveConfig.isComplete(environment);
        options = List.of(
                new Option(PaymentChannel.ALIPAY,
                        enabled(environment, "ALIPAY_DESKTOP_ENABLED", demo, live),
                        enabled(environment, "ALIPAY_MOBILE_ENABLED", demo, live)),
                new Option(PaymentChannel.WECHAT_PAY,
                        enabled(environment, "WECHAT_PAY_NATIVE_ENABLED", demo, wechat),
                        enabled(environment, "WECHAT_PAY_H5_ENABLED", demo, wechat)));
    }

    private static boolean enabled(Environment environment, String key, boolean demo, boolean live) {
        boolean enabled = environment.getProperty(key, Boolean.class, demo);
        if (enabled && !demo && !live) {
            throw new IllegalStateException(key + " requires a configured payment adapter");
        }
        return enabled;
    }

    List<Option> options() {
        return options;
    }

    boolean modeAvailable(PaymentChannel channel, CheckoutClientType clientType) {
        return options.stream().anyMatch(option -> option.channel() == channel
                && (clientType == CheckoutClientType.DESKTOP ? option.desktopEnabled() : option.mobileEnabled()));
    }

    boolean available(PaymentChannel channel) {
        return options.stream().anyMatch(option -> option.channel() == channel
                && (option.desktopEnabled() || option.mobileEnabled()));
    }
}
