package cn.edu.tongji.campusforum.membership;

import static java.nio.charset.StandardCharsets.UTF_8;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.time.Clock;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import tools.jackson.databind.ObjectMapper;

final class DevTestPaymentGateway extends PaymentGateway {
    static final String SERIAL = "dev-wechat-serial-1";
    private final Set<String> checkoutFailures = ConcurrentHashMap.newKeySet();
    private final AlipayCheckoutSigner signer;
    private final String origin;
    private final KeyPair alipayKeys;
    private final KeyPair wechatKeys;
    private final byte[] secret;
    private final ObjectMapper json;
    private final Clock clock;
    private final Map<String, Supplier<VerifiedPayment>> queries = new ConcurrentHashMap<>();
    private final Map<String, ProviderCloseOutcome> closes = new ConcurrentHashMap<>();

    DevTestPaymentGateway(ObjectMapper json, Clock clock) throws GeneralSecurityException {
        this(json, clock, "http://127.0.0.1:5173");
    }

    DevTestPaymentGateway(ObjectMapper json, Clock clock, String origin) throws GeneralSecurityException {
        this(json, clock, origin, keys(), keys(), new SecureRandom().generateSeed(32));
    }

    private DevTestPaymentGateway(ObjectMapper json, Clock clock, String origin, KeyPair alipayKeys,
            KeyPair wechatKeys, byte[] secret) {
        super(new AlipayNotificationVerifier("dev-alipay-app", "dev-alipay-seller", alipayKeys.getPublic(), clock),
                new WechatNotificationVerifier("dev-wechat-app", "dev-wechat-mch", SERIAL,
                        wechatKeys.getPublic(), secret, json, clock));
        this.origin = origin;
        this.signer = new AlipayCheckoutSigner("dev-alipay-app", origin, alipayKeys.getPrivate(), json, clock);
        this.alipayKeys = alipayKeys;
        this.wechatKeys = wechatKeys;
        this.secret = secret;
        this.json = json;
        this.clock = clock;
    }

    private static KeyPair keys() throws GeneralSecurityException {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    void reset() {
        checkoutFailures.clear();
        queries.clear();
        closes.clear();
    }

    PublicKey alipayPublicKey() { return alipayKeys.getPublic(); }
    void stubCheckoutFailure(String orderId) { checkoutFailures.add(orderId); }

    @Override
    PaymentCheckout createCheckout(Row order, CheckoutClientType type) {
        if (checkoutFailures.contains(order.id())) throw new PaymentGatewayUnavailableException();
        if (order.channel() == PaymentChannel.WECHAT_PAY) {
            return type == CheckoutClientType.DESKTOP
                    ? new PaymentCheckout(order.id(), CheckoutMode.QR_CODE,
                            "weixin://wxpay/bizpayurl?pr=dev" + order.id().substring(0, 16), order.expiresAtUtc())
                    : new PaymentCheckout(order.id(), CheckoutMode.REDIRECT,
                            origin + "/vip/orders/" + order.id() + "?from=wechat&mode=h5", order.expiresAtUtc());
        }
        return signer.checkout(order, type, origin + "/vip/orders/" + order.id());
    }

    void stubQuery(String id, Supplier<VerifiedPayment> result) { queries.put(id, result); }
    void stubClose(String id, ProviderCloseOutcome outcome) { closes.put(id, outcome); }

    @Override
    VerifiedPayment queryOrder(Row order) {
        var stub = queries.get(order.id());
        if (stub == null) throw new PaymentGatewayUnavailableException();
        return stub.get();
    }

    @Override
    ProviderCloseOutcome closeOrder(Row order) {
        var outcome = closes.get(order.id());
        if (outcome == null) throw new PaymentGatewayUnavailableException();
        return outcome;
    }

    Map<String, String> signAlipay(Map<String, String> fields) throws GeneralSecurityException {
        var form = new HashMap<>(fields);
        form.put("sign", sign(alipayKeys, AlipayNotificationVerifier.canonical(form)));
        return form;
    }

    Map<String, Object> encryptWechat(Map<String, Object> transaction) throws GeneralSecurityException {
        byte[] random = new byte[9];
        new SecureRandom().nextBytes(random);
        String nonce = Base64.getEncoder().encodeToString(random);
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(secret, "AES"), new GCMParameterSpec(128, nonce.getBytes(UTF_8)));
        cipher.updateAAD("transaction".getBytes(UTF_8));
        var encrypted = cipher.doFinal(json.writeValueAsBytes(transaction));
        return new HashMap<>(Map.of("algorithm", "AEAD_AES_256_GCM", "nonce", nonce,
                "associated_data", "transaction", "original_type", "transaction",
                "ciphertext", Base64.getEncoder().encodeToString(encrypted)));
    }

    byte[] envelope(Map<String, Object> resource) {
        return json.writeValueAsBytes(Map.of("id", UUID.randomUUID().toString(), "create_time", clock.instant().toString(),
                "event_type", "TRANSACTION.SUCCESS", "resource_type", "encrypt-resource", "resource", resource,
                "summary", "test"));
    }

    WechatNotificationHeaders signWechat(byte[] body, long seconds) throws GeneralSecurityException {
        String nonce = UUID.randomUUID().toString();
        var signature = sign(wechatKeys, (seconds + "\n" + nonce + "\n").getBytes(UTF_8), body, new byte[]{'\n'});
        return new WechatNotificationHeaders(Long.toString(seconds), nonce, SERIAL, signature);
    }

    private static String sign(KeyPair keys, byte[]... parts) throws GeneralSecurityException {
        var signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(keys.getPrivate());
        for (byte[] part : parts) signer.update(part);
        return Base64.getEncoder().encodeToString(signer.sign());
    }
}
