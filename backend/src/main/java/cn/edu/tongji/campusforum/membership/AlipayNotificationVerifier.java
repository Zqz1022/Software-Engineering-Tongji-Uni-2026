package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.math.BigDecimal;
import java.security.PublicKey;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

record AlipayNotificationVerifier(String appId, String sellerId, PublicKey key, Clock clock) {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    static byte[] canonical(Map<String, String> params) {
        return canonical(params, false);
    }

    static byte[] canonical(Map<String, String> params, boolean outbound) {
        return new TreeMap<>(params).entrySet().stream()
                .filter(entry -> !entry.getKey().equals("sign") && (outbound || !entry.getKey().equals("sign_type")))
                .filter(entry -> entry.getValue() != null && !entry.getValue().isEmpty())
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&")).getBytes(UTF_8);
    }

    VerifiedPayment verify(Map<String, String> params) {
        require(params != null && params.keySet().stream().noneMatch(name -> name == null || name.isBlank()));
        for (String field : new String[]{"sign", "sign_type", "app_id", "out_trade_no", "trade_no",
                "trade_status", "total_amount", "seller_id"}) {
            require(params.get(field) != null && !params.get(field).isBlank());
        }
        require("RSA2".equals(params.get("sign_type")) && params.get("app_id").equals(appId)
                && params.get("seller_id").equals(sellerId));
        PaymentSignature.verify(key, params.get("sign"), canonical(params));
        for (String field : new String[]{"receipt_currency", "trans_currency"}) {
            String currency = params.get(field);
            require(currency == null || currency.isBlank() || currency.equals("CNY"));
        }
        var status = switch (params.get("trade_status")) {
            case "TRADE_SUCCESS", "TRADE_FINISHED" -> ProviderTradeStatus.SUCCEEDED;
            case "WAIT_BUYER_PAY" -> ProviderTradeStatus.PENDING;
            case "TRADE_CLOSED" -> ProviderTradeStatus.CLOSED;
            default -> throw new PaymentVerificationException("未知交易状态");
        };
        String amount = params.get("total_amount");
        require(amount.matches("[0-9]+(?:\\.[0-9]{1,2})?"));
        try {
            long fen = new BigDecimal(amount).movePointRight(2).longValueExact();
            String time = params.get("gmt_payment");
            if (time == null || time.isBlank()) time = params.get("notify_time");
            var paidAt = time == null || time.isBlank() ? clock.instant() : LocalDateTime.parse(time, DATE)
                    .atZone(ZoneId.of("Asia/Shanghai")).toInstant();
            return new VerifiedPayment(PaymentChannel.ALIPAY, sellerId, appId, params.get("out_trade_no"),
                    params.get("trade_no"), fen, "CNY", status, paidAt.truncatedTo(ChronoUnit.MILLIS));
        } catch (ArithmeticException | NumberFormatException | DateTimeException invalid) {
            throw new PaymentVerificationException("支付金额或时间无效");
        }
    }
}
