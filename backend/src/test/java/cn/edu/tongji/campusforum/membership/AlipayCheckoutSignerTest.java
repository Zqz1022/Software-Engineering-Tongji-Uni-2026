package cn.edu.tongji.campusforum.membership;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;

class AlipayCheckoutSignerTest {
    private static final String ORIGIN = "https://forum.example";
    private static final String GATEWAY = "https://openapi.alipay.com/gateway.do";
    private final JsonMapper json = JsonMapper.builder().build();
    private final PaymentFixtures.TestClock clock = new PaymentFixtures.TestClock();

    static Map<String, String> verified(String url, PublicKey key) {
        var params = new TreeMap<String, String>();
        for (String pair : URI.create(url).getRawQuery().split("&")) {
            var parts = pair.split("=", 2);
            assertThat(params.put(parts[0], URLDecoder.decode(parts[1], UTF_8))).isNull();
        }
        String signature = params.remove("sign");
        assertThat(params).containsEntry("sign_type", "RSA2");
        var text = params.entrySet().stream().map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&"));
        PaymentSignature.verify(key, signature, text.getBytes(UTF_8));
        return params;
    }

    @Test
    void signsSnapshotForBothProducts() throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var signer = new AlipayCheckoutSigner("app", ORIGIN, keys.getPrivate(), json, clock);
        var created = PaymentResultService.utc(clock.instant());
        for (var type : CheckoutClientType.values()) {
            boolean desktop = type == CheckoutClientType.DESKTOP;
            var order = new Row(PaymentFixtures.ID, PaymentChannel.ALIPAY, 1, "会员 & VIP", desktop ? 1 : 2700,
                    "CNY", 30, "PENDING", "NOT_GRANTED", created, created.plusMinutes(30), null, null, null, 42, true);
            var checkout = signer.checkout(order, type, GATEWAY);
            assertThat(checkout.url()).startsWith(GATEWAY + "?").hasSizeLessThanOrEqualTo(4096);
            assertThat(checkout.expiresAt()).isEqualTo(order.expiresAtUtc());
            var params = verified(checkout.url(), keys.getPublic());
            assertThat(params).containsEntry("app_id", "app").containsEntry("timestamp", "2001-01-01 08:00:00")
                    .containsEntry("method", desktop ? "alipay.trade.page.pay" : "alipay.trade.wap.pay")
                    .containsEntry("notify_url", ORIGIN + "/api/v1/payments/alipay/notify")
                    .containsEntry("return_url", ORIGIN + "/vip/orders/" + order.id() + "?from=alipay");
            var biz = json.readTree(params.get("biz_content"));
            assertThat(biz.get("out_trade_no").stringValue()).isEqualTo(order.id());
            assertThat(biz.get("subject").stringValue()).isEqualTo(order.planName());
            assertThat(biz.get("total_amount").stringValue()).isEqualTo(desktop ? "0.01" : "27.00");
            assertThat(biz.get("product_code").stringValue()).isEqualTo(desktop ? "FAST_INSTANT_TRADE_PAY" : "QUICK_WAP_WAY");
            assertThat(biz.get("time_expire").stringValue()).isEqualTo("2001-01-01 08:30:00");
        }
    }

    @Test
    void loadsInlineBase64KeysForSandboxAndFailsClosedOnBrokenPath(@TempDir Path directory) throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        String privateKey = Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded());
        String publicKey = Base64.getEncoder().encodeToString(keys.getPublic().getEncoded());
        var env = new MockEnvironment().withProperty("APP_PUBLIC_ORIGIN", ORIGIN)
                .withProperty("ALIPAY_GATEWAY", "https://openapi-sandbox.dl.alipaydev.com/gateway.do")
                .withProperty("ALIPAY_NOTIFY_URL", ORIGIN + AlipayLiveConfig.NOTIFY_PATH)
                .withProperty("ALIPAY_APP_ID", "app").withProperty("ALIPAY_SELLER_ID", "seller")
                .withProperty("ALIPAY_DESKTOP_ENABLED", "true").withProperty("ALIPAY_MOBILE_ENABLED", "true")
                .withProperty("ALIPAY_PRIVATE_KEY", privateKey).withProperty("ALIPAY_PUBLIC_KEY", publicKey);
        env.setActiveProfiles("prod");
        assertThat(AlipayLiveConfig.isComplete(env)).isTrue();
        var channels = new PaymentChannels(env);
        assertThat(channels.modeAvailable(PaymentChannel.ALIPAY, CheckoutClientType.DESKTOP)).isTrue();
        assertThat(channels.modeAvailable(PaymentChannel.ALIPAY, CheckoutClientType.MOBILE)).isTrue();
        assertThat(channels.available(PaymentChannel.WECHAT_PAY)).isFalse();

        var config = AlipayLiveConfig.read(env).orElseThrow();
        var gateway = new AlipayLiveGateway(config, null, json, clock);
        String field = "alipay_trade_query_response";
        String payload = "{\"code\":\"10000\"}";
        var signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(config.privateKey());
        signature.update(payload.getBytes(UTF_8));
        String body = "{\"" + field + "\":" + payload + ",\"sign\":\"" + Base64.getEncoder().encodeToString(signature.sign()) + "\"}";
        assertThat(gateway.verifiedResponse(body.getBytes(UTF_8), field).get("code").stringValue()).isEqualTo("10000");

        env.setProperty("ALIPAY_PRIVATE_KEY_PATH", "");
        env.setProperty("ALIPAY_PUBLIC_KEY_PATH", "");
        env.setProperty("ALIPAY_PRIVATE_KEY", "-----BEGIN PRIVATE KEY-----\n" + privateKey + "\n-----END PRIVATE KEY-----");
        env.setProperty("ALIPAY_PUBLIC_KEY", "-----BEGIN PUBLIC KEY-----\n" + publicKey + "\n-----END PUBLIC KEY-----");
        assertThat(AlipayLiveConfig.isComplete(env)).isTrue();
        env.setProperty("ALIPAY_PRIVATE_KEY", "not-base64!");
        assertThat(AlipayLiveConfig.isComplete(env)).isFalse();
        assertThatThrownBy(() -> new PaymentChannels(env)).isInstanceOf(IllegalStateException.class);

        env.setProperty("ALIPAY_PRIVATE_KEY", privateKey);
        env.setProperty("ALIPAY_PRIVATE_KEY_PATH", directory.resolve("missing.pem").toString());
        assertThat(AlipayLiveConfig.isComplete(env)).isFalse();
    }

    @Test
    void pinsGatewayAndCallbackAndVerifiesOriginalResponseBytes(@TempDir Path directory) throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var env = new MockEnvironment().withProperty("APP_PUBLIC_ORIGIN", ORIGIN).withProperty("ALIPAY_GATEWAY", GATEWAY)
                .withProperty("ALIPAY_NOTIFY_URL", ORIGIN + AlipayLiveConfig.NOTIFY_PATH)
                .withProperty("ALIPAY_APP_ID", "app").withProperty("ALIPAY_SELLER_ID", "seller")
                .withProperty("ALIPAY_DESKTOP_ENABLED", "true");
        env.setActiveProfiles("prod");
        for (var type : new String[]{"PRIVATE", "PUBLIC"}) {
            var bytes = type.equals("PRIVATE") ? keys.getPrivate().getEncoded() : keys.getPublic().getEncoded();
            var path = Files.writeString(directory.resolve(type), "-----BEGIN " + type + " KEY-----\n"
                    + Base64.getEncoder().encodeToString(bytes) + "\n-----END " + type + " KEY-----");
            env.setProperty("ALIPAY_" + type + "_KEY_PATH", path.toString());
        }
        assertThat(new PaymentChannels(env).modeAvailable(PaymentChannel.ALIPAY, CheckoutClientType.DESKTOP)).isTrue();
        var gateway = new AlipayLiveGateway(AlipayLiveConfig.read(env).orElseThrow(), null, json, clock);
        String field = "alipay_trade_query_response";
        String payload = "{ \"msg\":\"成功 }\", \"code\":\"10000\" }";
        var signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(keys.getPrivate());
        signature.update(payload.getBytes(UTF_8));
        String body = "{\"" + field + "\":" + payload + ",\"sign\":\"" + Base64.getEncoder().encodeToString(signature.sign()) + "\"}";
        assertThat(gateway.verifiedResponse(body.getBytes(UTF_8), field).get("code").stringValue()).isEqualTo("10000");
        assertThatThrownBy(() -> gateway.verifiedResponse(body.replace("10000", "40004").getBytes(UTF_8), field))
                .isInstanceOf(PaymentVerificationException.class);
        env.setProperty("ALIPAY_GATEWAY", "https://openapi.alipay.com.example/gateway.do");
        assertThat(AlipayLiveConfig.isComplete(env)).isFalse();
        env.setProperty("ALIPAY_GATEWAY", GATEWAY);
        env.setProperty("ALIPAY_NOTIFY_URL", "https://other.example" + AlipayLiveConfig.NOTIFY_PATH);
        assertThat(AlipayLiveConfig.isComplete(env)).isFalse();
        assertThatThrownBy(() -> new PaymentChannels(env)).isInstanceOf(IllegalStateException.class);
    }
}
