package cn.edu.tongji.campusforum.membership;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import java.net.http.HttpHeaders;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;

class WechatPayApiSignerTest {
    private static final String ORIGIN = "https://forum.example.org";
    private static final String NOTIFY = ORIGIN + "/api/v1/payments/wechat/notify";
    private static final PaymentFixtures.TestClock CLOCK = new PaymentFixtures.TestClock();
    private static KeyPair merchant;
    private static KeyPair platform;
    private static WechatPayApiSigner signer;
    private static WechatPayLiveConfig config;

    @BeforeAll
    static void setup() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        merchant = generator.generateKeyPair();
        platform = generator.generateKeyPair();
        config = new WechatPayLiveConfig("app", "mch", "merchant-1", "platform-1",
                ORIGIN, merchant.getPrivate(), platform.getPublic(), new byte[32], Duration.ofSeconds(3),
                Duration.ofSeconds(5));
        signer = new WechatPayApiSigner(config, CLOCK);
    }

    @Test
    void decodesSparseWechatQueriesButRequiresCompleteSuccessEvidence() {
        var json = JsonMapper.builder().build();
        var gateway = new WechatPayLiveGateway(config, json, CLOCK);
        var now = LocalDateTime.ofInstant(CLOCK.instant(), ZoneOffset.UTC);
        var order = new Row("0123456789abcdef0123456789abcdef", PaymentChannel.WECHAT_PAY, 1, "VIP", 1000,
                "CNY", 30, "PENDING", "NOT_GRANTED", now, now.plusMinutes(15), null, null, null, 42, true);
        var result = json.createObjectNode().put("appid", config.appId()).put("mchid", config.mchId())
                .put("out_trade_no", order.id()).put("trade_state", "NOTPAY");
        assertThat(gateway.decodeQuery(order, 200, result).status()).isEqualTo(ProviderTradeStatus.PENDING);
        var amount = result.putObject("amount");
        assertThat(gateway.decodeQuery(order, 200, result).status()).isEqualTo(ProviderTradeStatus.PENDING);
        amount.put("total", order.priceFen() + 1);
        assertThatThrownBy(() -> gateway.decodeQuery(order, 200, result))
                .isInstanceOf(PaymentVerificationException.class);

        result.remove("amount");
        result.put("trade_state", "CLOSED");
        assertThat(gateway.decodeQuery(order, 200, result).status()).isEqualTo(ProviderTradeStatus.CLOSED);
        var missing = json.createObjectNode().put("code", "ORDERNOTEXIST");
        assertThat(gateway.decodeQuery(order, 404, missing).status()).isEqualTo(ProviderTradeStatus.PENDING);

        result.put("trade_state", "SUCCESS").put("transaction_id", "wechat-1")
                .put("success_time", CLOCK.instant().toString());
        assertThatThrownBy(() -> gateway.decodeQuery(order, 200, result))
                .isInstanceOf(PaymentVerificationException.class);
        result.putObject("amount").put("total", order.priceFen()).put("currency", order.currency());
        assertThat(gateway.decodeQuery(order, 200, result).status()).isEqualTo(ProviderTradeStatus.SUCCEEDED);
        result.remove("success_time");
        assertThatThrownBy(() -> gateway.decodeQuery(order, 200, result))
                .isInstanceOf(PaymentVerificationException.class);
    }

    @Test
    void signsExactRequestIncludingQueryAndFinalNewline() throws Exception {
        String path = "/v3/pay/transactions/native?example=1";
        String body = "{\"description\":\"月度会员\"}";
        String header = signer.authorization("POST", path, body);
        var match = Pattern.compile("WECHATPAY2-SHA256-RSA2048 mchid=\"mch\",nonce_str=\"([^\"]+)\","
                + "timestamp=\"([0-9]+)\",serial_no=\"merchant-1\",signature=\"([^\"]+)\"").matcher(header);
        assertThat(match.matches()).isTrue();
        assertThat(match.group(2)).isEqualTo(Long.toString(CLOCK.instant().getEpochSecond()));
        var verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(merchant.getPublic());
        verifier.update(("POST\n" + path + "\n" + match.group(2) + "\n" + match.group(1) + "\n" + body + "\n").getBytes(UTF_8));
        assertThat(verifier.verify(Base64.getDecoder().decode(match.group(3)))).isTrue();
    }

    private HttpHeaders signed(byte[] body, int offset, String serial) throws Exception {
        long timestamp = CLOCK.instant().getEpochSecond() + offset;
        var signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(platform.getPrivate());
        signature.update((timestamp + "\nnonce\n").getBytes(UTF_8));
        signature.update(body);
        signature.update((byte) '\n');
        return HttpHeaders.of(Map.of("Wechatpay-Timestamp", List.of(Long.toString(timestamp)),
                "Wechatpay-Nonce", List.of("nonce"), "Wechatpay-Serial", List.of(serial),
                "Wechatpay-Signature", List.of(Base64.getEncoder().encodeToString(signature.sign()))),
                (name, value) -> true);
    }

    @Test
    void verifiesOriginalBytesAndInclusiveTimeWindow() throws Exception {
        byte[] body = "{ \"msg\":\"成功\" }".getBytes(UTF_8);
        for (int direction : new int[]{-1, 1}) {
            var headers = signed(body, direction * 300, "platform-1");
            signer.verifyResponse(headers, body, false);
            assertThatThrownBy(() -> signer.verifyResponse(headers, "{\"msg\":\"成功\"}".getBytes(UTF_8), false))
                    .isInstanceOf(PaymentVerificationException.class);
            assertThatThrownBy(() -> signer.verifyResponse(signed(body, direction * 301, "platform-1"), body, false))
                    .isInstanceOf(PaymentVerificationException.class);
        }
        assertThatThrownBy(() -> signer.verifyResponse(signed(body, 0, "other"), body, false))
                .isInstanceOf(PaymentVerificationException.class);
        signer.verifyResponse(HttpHeaders.of(Map.of(), (name, value) -> true), new byte[0], true);
        var partial = HttpHeaders.of(Map.of("Wechatpay-Nonce", List.of("nonce")), (name, value) -> true);
        assertThatThrownBy(() -> signer.verifyResponse(partial, new byte[0], true))
                .isInstanceOf(PaymentVerificationException.class);
    }

    private void invalid(MockEnvironment env) {
        assertThat(WechatPayLiveConfig.read(env)).isEmpty();
        assertThatThrownBy(() -> new PaymentChannels(env)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("requires a configured payment adapter");
    }

    @Test
    void productionRequiresTrustedOriginAndAllKeys(@TempDir Path directory) throws Exception {
        var secret = Files.write(directory.resolve("secret"), new byte[32]);
        var env = new MockEnvironment().withProperty("APP_PUBLIC_ORIGIN", ORIGIN)
                .withProperty("WECHAT_PAY_NOTIFY_URL", NOTIFY).withProperty("WECHAT_PAY_MCH_ID", "mch")
                .withProperty("WECHAT_PAY_APP_ID", "app").withProperty("WECHAT_PAY_MERCHANT_SERIAL", "merchant-1")
                .withProperty("WECHAT_PAY_PLATFORM_PUBLIC_KEY_ID", "platform-1")
                .withProperty("WECHAT_PAY_API_V3_KEY_PATH", secret.toString())
                .withProperty("WECHAT_PAY_NATIVE_ENABLED", "true").withProperty("WECHAT_PAY_H5_ENABLED", "true");
        env.setActiveProfiles("prod");
        for (String type : List.of("PUBLIC", "PRIVATE")) {
            boolean external = type.equals("PUBLIC");
            var bytes = external ? platform.getPublic().getEncoded() : merchant.getPrivate().getEncoded();
            var file = Files.writeString(directory.resolve(type), "-----BEGIN " + type + " KEY-----\n"
                    + Base64.getEncoder().encodeToString(bytes) + "\n-----END " + type + " KEY-----");
            env.setProperty("WECHAT_PAY_" + (external ? "PLATFORM_" : "") + type + "_KEY_PATH", file.toString());
        }
        assertThat(WechatPayLiveConfig.isComplete(env)).isTrue();
        assertThat(WechatPayLiveConfig.read(env).orElseThrow().toString()).isEqualTo("WechatPayLiveConfig[redacted]");
        var channels = new PaymentChannels(env);
        assertThat(channels.available(PaymentChannel.ALIPAY)).isFalse();
        for (var type : CheckoutClientType.values()) assertThat(channels.modeAvailable(PaymentChannel.WECHAT_PAY, type)).isTrue();
        env.setProperty("WECHAT_PAY_NOTIFY_URL", NOTIFY + "?extra");
        invalid(env);
        env.setProperty("WECHAT_PAY_NOTIFY_URL", NOTIFY);
        Files.write(secret, new byte[31]);
        invalid(env);
        Files.write(secret, new byte[32]);
        env.setProperty("WECHAT_PAY_NATIVE_ENABLED", "false");
        env.setProperty("WECHAT_PAY_PRIVATE_KEY_PATH", directory.resolve("missing").toString());
        invalid(env);
    }
}
