package cn.edu.tongji.campusforum.membership;

import java.util.List;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
class PaymentChannels {
    record Option(PaymentChannel channel, boolean desktopEnabled, boolean mobileEnabled) {}

    private final List<Option> options;

    PaymentChannels(Environment environment) {
        // Only the local order flow exists so far. Never advertise a live payment adapter.
        boolean demo = environment.matchesProfiles("dev", "test") && !environment.matchesProfiles("prod");
        options = List.of(
                new Option(PaymentChannel.ALIPAY,
                        enabled(environment, "ALIPAY_DESKTOP_ENABLED", demo),
                        enabled(environment, "ALIPAY_MOBILE_ENABLED", demo)),
                new Option(PaymentChannel.WECHAT_PAY,
                        enabled(environment, "WECHAT_PAY_NATIVE_ENABLED", demo),
                        enabled(environment, "WECHAT_PAY_H5_ENABLED", demo)));
    }

    private static boolean enabled(Environment environment, String key, boolean demo) {
        boolean enabled = environment.getProperty(key, Boolean.class, demo);
        if (enabled && !demo) {
            throw new IllegalStateException(key + " requires a configured payment adapter");
        }
        return enabled;
    }

    List<Option> options() {
        return options;
    }

    boolean available(PaymentChannel channel) {
        return options.stream().anyMatch(option -> option.channel() == channel
                && (option.desktopEnabled() || option.mobileEnabled()));
    }
}
