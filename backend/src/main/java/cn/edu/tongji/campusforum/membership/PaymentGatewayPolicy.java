package cn.edu.tongji.campusforum.membership;

import java.security.GeneralSecurityException;
import java.time.Clock;
import java.util.EnumMap;
import java.util.Set;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
class PaymentGatewayPolicy {
    private static final String DOUBLE = "app.payments.test-double.enabled";

    @Bean
    static BeanFactoryPostProcessor validatePaymentEnvironment(Environment environment) {
        return factory -> validate(Set.of(environment.getActiveProfiles()),
                environment.getProperty(DOUBLE, Boolean.class, false));
    }

    static void validate(Set<String> profiles, boolean enabled) {
        if (enabled && (profiles.contains("prod") || !(profiles.contains("dev") || profiles.contains("test")))) {
            throw new IllegalStateException("Payment test double requires dev or test without prod");
        }
    }

    @Bean
    @ConditionalOnProperty(name = DOUBLE, havingValue = "true")
    DevTestPaymentGateway paymentDouble(ObjectMapper json, Clock clock, Environment env) throws GeneralSecurityException {
        return new DevTestPaymentGateway(json, clock, AlipayLiveConfig.publicOrigin(env));
    }

    @Bean
    @ConditionalOnProperty(name = DOUBLE, havingValue = "false", matchIfMissing = true)
    PaymentGateway paymentGateway(Environment env, ObjectMapper json, Clock clock) {
        var adapters = new EnumMap<PaymentChannel, PaymentGateway>(PaymentChannel.class);
        AlipayLiveConfig.read(env).ifPresent(config -> adapters.put(PaymentChannel.ALIPAY,
                new AlipayLiveGateway(config, null, json, clock)));
        WechatPayLiveConfig.read(env).ifPresent(config -> adapters.put(PaymentChannel.WECHAT_PAY,
                new WechatPayLiveGateway(config, json, clock)));
        return new PaymentGateway(adapters);
    }
}
