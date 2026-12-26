package cn.edu.tongji.campusforum.membership;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.util.Base64;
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
        var wechat = wechat(env, json, clock);
        return AlipayLiveConfig.read(env)
                .<PaymentGateway>map(config -> new AlipayLiveGateway(config, wechat, json, clock))
                .orElseGet(() -> new PaymentGateway(alipay(env, clock), wechat));
    }

    private AlipayNotificationVerifier alipay(Environment env, Clock clock) {
        try {
            return new AlipayNotificationVerifier(required(env, "ALIPAY_APP_ID"), required(env, "ALIPAY_SELLER_ID"),
                    publicKey(required(env, "ALIPAY_PUBLIC_KEY_PATH")), clock);
        } catch (IOException | GeneralSecurityException | RuntimeException unavailable) {
            return null;
        }
    }

    private WechatNotificationVerifier wechat(Environment env, ObjectMapper json, Clock clock) {
        try {
            return new WechatNotificationVerifier(required(env, "WECHAT_PAY_APP_ID"), required(env, "WECHAT_PAY_MCH_ID"),
                    required(env, "WECHAT_PAY_PLATFORM_PUBLIC_KEY_ID"),
                    publicKey(required(env, "WECHAT_PAY_PLATFORM_PUBLIC_KEY_PATH")),
                    Files.readAllBytes(Path.of(required(env, "WECHAT_PAY_API_V3_KEY_PATH"))), json, clock);
        } catch (IOException | GeneralSecurityException | RuntimeException unavailable) {
            return null;
        }
    }

    private static String required(Environment env, String name) {
        String value = env.getRequiredProperty(name);
        PaymentVerificationException.require(!value.isBlank());
        return value;
    }

    private static PublicKey publicKey(String path) throws IOException, GeneralSecurityException {
        String pem = Files.readString(Path.of(path)).replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "").replaceAll("\\s", "");
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(pem)));
    }
}
