package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentFixtures.ID;
import static cn.edu.tongji.campusforum.membership.PaymentFixtures.alipay;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

class AlipayNotificationVerifierTest {
    private static DevTestPaymentGateway gateway;

    @BeforeAll
    static void keys() throws Exception {
        gateway = new DevTestPaymentGateway(JsonMapper.builder().build(), new PaymentFixtures.TestClock());
    }

    @ParameterizedTest
    @CsvSource({"TRADE_SUCCESS,SUCCEEDED", "TRADE_FINISHED,SUCCEEDED", "WAIT_BUYER_PAY,PENDING", "TRADE_CLOSED,CLOSED"})
    void signedStatusAndShanghaiTime(String status, ProviderTradeStatus expected) throws Exception {
        var form = alipay(ID, 1001, status);
        form.put("notify_time", "2026-12-01 08:00:00");
        var payment = gateway.verifyAlipayNotification(gateway.signAlipay(form));
        assertThat(payment.status()).isEqualTo(expected);
        assertThat(payment.amountFen()).isEqualTo(1001);
        assertThat(payment.paidAt()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        form.put("gmt_payment", "2026-12-01 07:59:59");
        assertThat(gateway.verifyAlipayNotification(gateway.signAlipay(form)).paidAt())
                .isEqualTo(payment.paidAt().minusSeconds(1));
    }

    @Test
    void blankTimesFallBackToNotificationTimeThenClock() throws Exception {
        var form = alipay(ID, 1000, "TRADE_SUCCESS");
        form.put("gmt_payment", "");
        form.put("notify_time", "2026-12-01 08:00:00");
        assertThat(gateway.verifyAlipayNotification(gateway.signAlipay(form)).paidAt())
                .isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        form.remove("gmt_payment");
        form.put("notify_time", "");
        assertThat(gateway.verifyAlipayNotification(gateway.signAlipay(form)).paidAt())
                .isEqualTo(PaymentFixtures.NOW);
    }

    @Test
    void canonicalFormAndEveryRequiredFieldAreChecked() throws Exception {
        assertThat(new String(AlipayNotificationVerifier.canonical(Map.of("z", "中文", "a", "1", "sign", "s",
                "sign_type", "RSA2", "empty", "")), java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("a=1&z=中文");
        for (String field : new String[]{"sign", "sign_type", "trade_status", "out_trade_no", "trade_no",
                "app_id", "seller_id", "total_amount"}) {
            var form = gateway.signAlipay(alipay(ID, 1000, "TRADE_SUCCESS"));
            form.remove(field);
            reject(form);
        }
        for (String field : new String[]{"subject", "sign", "total_amount"}) {
            var form = gateway.signAlipay(alipay(ID, 1000, "TRADE_SUCCESS"));
            form.put(field, "1.00");
            reject(form);
        }
    }

    @ParameterizedTest
    @CsvSource({"sign_type,RSA", "app_id,wrong", "seller_id,wrong", "trade_status,UNKNOWN", "out_trade_no,ABC",
            "receipt_currency,USD", "trans_currency,EUR", "total_amount,0", "total_amount,-1", "total_amount,1.123",
            "total_amount,1e2", "total_amount,1000000.01", "total_amount,9223372036854775808", "gmt_payment,invalid"})
    void evenSignedInvalidFieldsFail(String field, String value) throws Exception {
        var form = alipay(ID, 1000, "TRADE_SUCCESS");
        form.put(field, value);
        reject(gateway.signAlipay(form));
    }

    private void reject(Map<String, String> form) {
        assertThatThrownBy(() -> gateway.verifyAlipayNotification(form)).isInstanceOf(PaymentVerificationException.class);
    }
}
