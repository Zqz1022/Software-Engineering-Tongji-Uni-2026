package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentFixtures.ID;
import static cn.edu.tongji.campusforum.membership.PaymentFixtures.wechat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

class WechatNotificationVerifierTest {
    private static final long NOW = PaymentFixtures.NOW.getEpochSecond();
    private static DevTestPaymentGateway gateway;

    @BeforeAll
    static void keys() throws Exception {
        gateway = new DevTestPaymentGateway(JsonMapper.builder().build(), new PaymentFixtures.TestClock());
    }

    @ParameterizedTest
    @CsvSource({"SUCCESS,SUCCEEDED", "USERPAYING,PENDING", "NOTPAY,PENDING", "CLOSED,CLOSED",
            "PAYERROR,CLOSED", "REVOKED,CLOSED"})
    void mapsSignedAndEncryptedStates(String state, ProviderTradeStatus expected) throws Exception {
        var transaction = wechat(ID, state);
        transaction.put("success_time", "2026-01-01T08:00:00.123456+08:00");
        var body = gateway.envelope(gateway.encryptWechat(transaction));
        var payment = gateway.verifyWechatNotification(body, gateway.signWechat(body, NOW));
        assertThat(payment.status()).isEqualTo(expected);
        assertThat(payment.paidAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00.123Z"));
        assertThat(payment.amountFen()).isEqualTo(1000);
    }

    @Test
    void explicitNullsAreAbsentButSuccessStillRequiresTransactionId() throws Exception {
        var transaction = wechat(ID, "NOTPAY");
        transaction.put("success_time", null);
        transaction.put("transaction_id", null);
        var resource = gateway.encryptWechat(transaction);
        resource.put("original_type", null);
        var body = gateway.envelope(resource);
        var payment = gateway.verifyWechatNotification(body, gateway.signWechat(body, NOW));
        assertThat(payment.status()).isEqualTo(ProviderTradeStatus.PENDING);
        assertThat(payment.paidAt()).isEqualTo(PaymentFixtures.NOW);

        transaction.put("trade_state", "SUCCESS");
        rejectTransaction(transaction);
    }

    @Test
    void checksExactBytesHeadersAndTimeWindowBeforeDecryption() throws Exception {
        var body = gateway.envelope(gateway.encryptWechat(wechat(ID, "SUCCESS")));
        for (int offset : new int[]{-300, 300}) {
            assertThat(gateway.verifyWechatNotification(body, gateway.signWechat(body, NOW + offset)).paidAt())
                    .isEqualTo(PaymentFixtures.NOW);
        }
        for (int offset : new int[]{-301, 301}) reject(body, gateway.signWechat(body, NOW + offset));
        var headers = gateway.signWechat(body, NOW);
        var modified = Arrays.copyOf(body, body.length + 1);
        modified[body.length] = ' ';
        reject(modified, headers);
        reject(body, new WechatNotificationHeaders(headers.timestamp(), null, headers.serial(), headers.signature()));
        reject(body, new WechatNotificationHeaders(headers.timestamp(), headers.nonce(), "unknown", headers.signature()));
        reject(body, new WechatNotificationHeaders(headers.timestamp(), headers.nonce(), headers.serial(), "bad"));
        reject(body, new WechatNotificationHeaders("9223372036854775807", headers.nonce(), headers.serial(), headers.signature()));
    }

    @Test
    void signedEnvelopeStillRequiresValidGcmTagNonceAndAad() throws Exception {
        for (String field : List.of("nonce", "associated_data", "algorithm", "ciphertext")) {
            var resource = gateway.encryptWechat(wechat(ID, "SUCCESS"));
            if (field.equals("ciphertext")) {
                var bytes = Base64.getDecoder().decode((String) resource.get(field));
                bytes[0] ^= 1;
                resource.put(field, Base64.getEncoder().encodeToString(bytes));
            } else {
                resource.put(field, "wrong-value!");
            }
            var body = gateway.envelope(resource);
            reject(body, gateway.signWechat(body, NOW));
        }
    }

    @Test
    void validEncryptionDoesNotAuthorizeInvalidBusinessFields() throws Exception {
        for (String field : List.of("appid", "mchid", "out_trade_no", "trade_state", "success_time", "transaction_id")) {
            var transaction = wechat(ID, "SUCCESS");
            transaction.put(field, field.equals("transaction_id") ? " " : "invalid");
            rejectTransaction(transaction);
        }
        for (Object total : List.of(0, -1, 100000001, 10.0, "1000", Long.MAX_VALUE)) {
            var transaction = wechat(ID, "SUCCESS");
            transaction.put("amount", Map.of("total", total, "currency", "CNY"));
            rejectTransaction(transaction);
        }
        var transaction = wechat(ID, "SUCCESS");
        transaction.put("amount", Map.of("total", 1000, "currency", "USD"));
        rejectTransaction(transaction);
    }

    private void rejectTransaction(Map<String, Object> transaction) throws Exception {
        var body = gateway.envelope(gateway.encryptWechat(transaction));
        reject(body, gateway.signWechat(body, NOW));
    }

    private void reject(byte[] body, WechatNotificationHeaders headers) {
        assertThatThrownBy(() -> gateway.verifyWechatNotification(body, headers))
                .isInstanceOf(PaymentVerificationException.class);
    }
}
