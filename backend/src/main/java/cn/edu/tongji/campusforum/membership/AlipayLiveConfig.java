package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import org.springframework.core.env.Environment;

record AlipayLiveConfig(URI gateway, String appId, String sellerId, PrivateKey privateKey, PublicKey publicKey,
        String origin, Duration connectTimeout, Duration readTimeout) {
    static final String NOTIFY_PATH = "/api/v1/payments/alipay/notify";
    private static final Set<String> GATEWAYS = Set.of("https://openapi.alipay.com/gateway.do",
            "https://openapi-sandbox.dl.alipaydev.com/gateway.do");

    static boolean isComplete(Environment env) {
        return read(env).isPresent();
    }

    static String publicOrigin(Environment env) {
        boolean prod = env.matchesProfiles("prod");
        String origin = prod ? env.getRequiredProperty("APP_PUBLIC_ORIGIN")
                : env.getProperty("APP_PUBLIC_ORIGIN", env.getProperty("app.chat.public-origin", "http://127.0.0.1:5173"));
        URI uri = URI.create(origin);
        require(uri.getHost() != null && uri.getUserInfo() == null && uri.getPort() <= 65535
                && origin.equals(uri.getScheme() + "://" + uri.getRawAuthority())
                && ("https".equals(uri.getScheme()) || (!prod && "http".equals(uri.getScheme()))));
        return origin;
    }

    static Optional<AlipayLiveConfig> read(Environment env) {
        try {
            String gateway = env.getRequiredProperty("ALIPAY_GATEWAY");
            require(GATEWAYS.contains(gateway));
            String origin = publicOrigin(env);
            require((origin + NOTIFY_PATH).equals(env.getRequiredProperty("ALIPAY_NOTIFY_URL")));
            String app = env.getRequiredProperty("ALIPAY_APP_ID");
            String seller = env.getRequiredProperty("ALIPAY_SELLER_ID");
            require(app.matches("[A-Za-z0-9_-]{1,128}") && seller.matches("[A-Za-z0-9_-]{1,128}"));
            var factory = KeyFactory.getInstance("RSA");
            var privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(
                    keyBytes(env, "ALIPAY_PRIVATE_KEY_PATH", "ALIPAY_PRIVATE_KEY", "PRIVATE")));
            var publicKey = factory.generatePublic(new X509EncodedKeySpec(
                    keyBytes(env, "ALIPAY_PUBLIC_KEY_PATH", "ALIPAY_PUBLIC_KEY", "PUBLIC")));
            int connect = env.getProperty("OUTBOUND_CONNECT_TIMEOUT_MS", Integer.class, 3000);
            int read = env.getProperty("OUTBOUND_READ_TIMEOUT_MS", Integer.class, 5000);
            require(connect > 0 && read > 0);
            return Optional.of(new AlipayLiveConfig(URI.create(gateway), app, seller, privateKey, publicKey,
                    origin, Duration.ofMillis(connect), Duration.ofMillis(read)));
        } catch (IOException | GeneralSecurityException | RuntimeException invalid) {
            return Optional.empty();
        }
    }

    private static byte[] keyBytes(Environment env, String pathProp, String inlineProp, String type) throws IOException {
        String path = env.getProperty(pathProp);
        if (path != null && !path.isBlank()) {
            return pem(env, pathProp, type);
        }
        String inline = env.getProperty(inlineProp);
        require(inline != null && !inline.isBlank());
        String trimmed = inline.strip();
        if (trimmed.startsWith("-----BEGIN ")) {
            return decodePem(trimmed, type);
        }
        String compact = trimmed.replaceAll("\\s+", "");
        require(!compact.isEmpty());
        return Base64.getDecoder().decode(compact);
    }

    static byte[] pem(Environment env, String property, String type) throws IOException {
        String text = Files.readString(Path.of(env.getRequiredProperty(property))).strip();
        return decodePem(text, type);
    }

    private static byte[] decodePem(String text, String type) {
        String begin = "-----BEGIN " + type + " KEY-----";
        String end = "-----END " + type + " KEY-----";
        require(text.startsWith(begin) && text.endsWith(end));
        return Base64.getDecoder().decode(text.substring(begin.length(), text.length() - end.length()).replaceAll("\\s", ""));
    }

    @Override
    public String toString() { return "AlipayLiveConfig[redacted]"; }
}
