package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Optional;
import org.springframework.core.env.Environment;

record WechatPayLiveConfig(String appId, String mchId, String merchantSerial, String platformPublicKeyId,
        String origin, PrivateKey privateKey, PublicKey platformPublicKey, byte[] apiKey,
        Duration connectTimeout, Duration readTimeout) {
    static final String HOST = "https://api.mch.weixin.qq.com";
    static final String NOTIFY_PATH = "/api/v1/payments/wechat/notify";

    static boolean isComplete(Environment env) { return read(env).isPresent(); }

    private static String identifier(Environment env, String name) {
        String value = env.getRequiredProperty("WECHAT_PAY_" + name);
        require(value.matches("[A-Za-z0-9_-]{1,128}"));
        return value;
    }

    static Optional<WechatPayLiveConfig> read(Environment env) {
        try {
            String origin = AlipayLiveConfig.publicOrigin(env);
            require((origin + NOTIFY_PATH).equals(env.getRequiredProperty("WECHAT_PAY_NOTIFY_URL")));
            int connect = env.getProperty("OUTBOUND_CONNECT_TIMEOUT_MS", Integer.class, 3000);
            int read = env.getProperty("OUTBOUND_READ_TIMEOUT_MS", Integer.class, 5000);
            require(connect > 0 && read > 0);
            byte[] secret = Files.readAllBytes(Path.of(env.getRequiredProperty("WECHAT_PAY_API_V3_KEY_PATH")));
            require(secret.length == 32 && secret[31] != 10 && secret[31] != 13);
            var factory = KeyFactory.getInstance("RSA");
            var merchant = factory.generatePrivate(new PKCS8EncodedKeySpec(
                    AlipayLiveConfig.pem(env, "WECHAT_PAY_PRIVATE_KEY_PATH", "PRIVATE")));
            var platform = factory.generatePublic(new X509EncodedKeySpec(
                    AlipayLiveConfig.pem(env, "WECHAT_PAY_PLATFORM_PUBLIC_KEY_PATH", "PUBLIC")));
            return Optional.of(new WechatPayLiveConfig(identifier(env, "APP_ID"), identifier(env, "MCH_ID"),
                    identifier(env, "MERCHANT_SERIAL"), identifier(env, "PLATFORM_PUBLIC_KEY_ID"), origin,
                    merchant, platform, secret, Duration.ofMillis(connect), Duration.ofMillis(read)));
        } catch (IOException | GeneralSecurityException | RuntimeException invalid) {
            return Optional.empty();
        }
    }

    @Override
    public String toString() { return "WechatPayLiveConfig[redacted]"; }
}
