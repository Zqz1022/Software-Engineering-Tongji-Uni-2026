package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class WechatNotificationVerifier {
    private final String appId;
    private final String mchId;
    private final String serial;
    private final PublicKey key;
    private final SecretKeySpec apiKey;
    private final ObjectMapper json;
    private final Clock clock;

    WechatNotificationVerifier(String appId, String mchId, String serial, PublicKey key,
            byte[] secret, ObjectMapper json, Clock clock) {
        require(secret != null && secret.length == 32);
        this.appId = appId;
        this.mchId = mchId;
        this.serial = serial;
        this.key = key;
        this.apiKey = new SecretKeySpec(secret, "AES");
        this.json = json;
        this.clock = clock;
    }

    VerifiedPayment verify(byte[] body, WechatNotificationHeaders headers) {
        require(body != null && body.length > 0 && headers != null);
        for (String value : new String[]{headers.timestamp(), headers.nonce(), headers.serial(), headers.signature()}) {
            require(value != null && !value.isBlank() && value.length() <= 2048);
        }
        require(headers.serial().equals(serial) && headers.timestamp().matches("[0-9]+"));
        try {
            long timestamp = Long.parseLong(headers.timestamp());
            long now = clock.instant().getEpochSecond();
            require(timestamp >= now - 300 && timestamp <= now + 300);
            byte[] prefix = (headers.timestamp() + "\n" + headers.nonce() + "\n").getBytes(UTF_8);
            PaymentSignature.verify(key, headers.signature(), prefix, body, new byte[]{'\n'});
            var envelope = parse(body);
            for (String field : new String[]{"id", "event_type", "resource_type"}) {
                require(text(envelope, field).length() <= 255);
            }
            OffsetDateTime.parse(text(envelope, "create_time"));
            var resource = envelope.path("resource");
            require("AEAD_AES_256_GCM".equals(text(resource, "algorithm")));
            if (resource.hasNonNull("original_type")) text(resource, "original_type");
            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, apiKey, new GCMParameterSpec(128, text(resource, "nonce").getBytes(UTF_8)));
            var aad = resource.get("associated_data");
            if (aad != null && !aad.isNull()) {
                require(aad.isString());
                if (!aad.stringValue().isEmpty()) cipher.updateAAD(aad.stringValue().getBytes(UTF_8));
            }
            byte[] encrypted = Base64.getDecoder().decode(text(resource, "ciphertext"));
            return transaction(parse(cipher.doFinal(encrypted)));
        } catch (GeneralSecurityException | IllegalArgumentException | JacksonException | DateTimeException invalid) {
            throw new PaymentVerificationException("微信支付通知无效");
        }
    }

    private JsonNode parse(byte[] bytes) {
        JsonNode value = json.reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(bytes);
        require(value != null && value.isObject());
        return value;
    }

    private VerifiedPayment transaction(JsonNode payment) {
        require(text(payment, "appid").equals(appId) && text(payment, "mchid").equals(mchId));
        var amount = payment.path("amount");
        var total = amount.path("total");
        require(total.isIntegralNumber() && total.canConvertToLong());
        var status = switch (text(payment, "trade_state")) {
            case "SUCCESS" -> ProviderTradeStatus.SUCCEEDED;
            case "NOTPAY", "USERPAYING" -> ProviderTradeStatus.PENDING;
            case "CLOSED", "REVOKED", "PAYERROR" -> ProviderTradeStatus.CLOSED;
            default -> throw new PaymentVerificationException("未知交易状态");
        };
        var paidAt = payment.hasNonNull("success_time") ? OffsetDateTime.parse(text(payment, "success_time")).toInstant()
                : clock.instant();
        String trade = payment.hasNonNull("transaction_id") ? text(payment, "transaction_id") : null;
        return new VerifiedPayment(PaymentChannel.WECHAT_PAY, mchId, appId, text(payment, "out_trade_no"),
                trade, total.longValue(), text(amount, "currency"), status, paidAt.truncatedTo(ChronoUnit.MILLIS));
    }

    private static String text(JsonNode object, String field) {
        var value = object.path(field);
        require(value.isString() && !value.stringValue().isBlank());
        return value.stringValue();
    }
}
