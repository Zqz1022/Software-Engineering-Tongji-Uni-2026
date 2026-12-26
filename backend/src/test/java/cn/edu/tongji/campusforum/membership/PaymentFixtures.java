package cn.edu.tongji.campusforum.membership;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

final class PaymentFixtures {
    static final String ID = "1234567890abcdef1234567890abcdef";
    static final Instant NOW = Instant.parse("2001-01-01T00:00:00.123Z");

    static class TestClock extends Clock {
        volatile Instant now = NOW;
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    }

    static Map<String, String> alipay(String id, long fen, String status) {
        return new HashMap<>(Map.of("sign_type", "RSA2", "app_id", "dev-alipay-app", "seller_id", "dev-alipay-seller",
                "out_trade_no", id, "trade_no", "ali-" + id, "trade_status", status,
                "total_amount", BigDecimal.valueOf(fen, 2).toPlainString(), "subject", "会员 & VIP", "empty", ""));
    }

    static Map<String, Object> wechat(String id, String state) {
        return new HashMap<>(Map.of("appid", "dev-wechat-app", "mchid", "dev-wechat-mch", "out_trade_no", id,
                "transaction_id", "wx-" + id, "trade_state", state, "amount", Map.of("total", 1000, "currency", "CNY"),
                "extra", true));
    }
}
