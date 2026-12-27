package cn.edu.tongji.campusforum.membership;

import static java.nio.charset.StandardCharsets.UTF_8;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.ProviderException;
import java.security.Signature;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import tools.jackson.databind.ObjectMapper;

final class AlipayCheckoutSigner {
    static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(java.time.format.ResolverStyle.STRICT).withZone(SHANGHAI);
    private final String appId;
    private final String origin;
    private final PrivateKey key;
    private final ObjectMapper json;
    private final Clock clock;

    AlipayCheckoutSigner(String appId, String origin, PrivateKey key, ObjectMapper json, Clock clock) {
        this.appId = appId;
        this.origin = origin;
        this.key = key;
        this.json = json;
        this.clock = clock;
    }

    PaymentCheckout checkout(Row order, CheckoutClientType type, String gateway) {
        boolean desktop = type == CheckoutClientType.DESKTOP;
        var params = parameters(desktop ? "alipay.trade.page.pay" : "alipay.trade.wap.pay", Map.of(
                "out_trade_no", order.id(), "product_code", desktop ? "FAST_INSTANT_TRADE_PAY" : "QUICK_WAP_WAY",
                "total_amount", BigDecimal.valueOf(order.priceFen(), 2).toPlainString(), "subject", order.planName(),
                "time_expire", DATE.format(order.expiresAtUtc())));
        params.put("notify_url", origin + AlipayLiveConfig.NOTIFY_PATH);
        params.put("return_url", origin + "/vip/orders/" + order.id() + "?from=alipay");
        String url = gateway + "?" + signed(params);
        if (url.length() > 4096) throw new PaymentGatewayUnavailableException();
        return new PaymentCheckout(order.id(), CheckoutMode.REDIRECT, url, order.expiresAtUtc());
    }

    String tradeRequest(String method, Row order) {
        return signed(parameters(method, Map.of("out_trade_no", order.id())));
    }

    private Map<String, String> parameters(String method, Map<String, String> business) {
        return new TreeMap<>(Map.of("app_id", appId, "method", method, "format", "JSON", "charset", "utf-8",
                "sign_type", "RSA2", "timestamp", DATE.format(clock.instant()), "version", "1.0",
                "biz_content", json.writeValueAsString(new TreeMap<>(business))));
    }

    private String signed(Map<String, String> params) {
        try {
            var signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key);
            signature.update(AlipayNotificationVerifier.canonical(params, true));
            params.put("sign", Base64.getEncoder().encodeToString(signature.sign()));
            return params.entrySet().stream().map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), UTF_8))
                    .collect(Collectors.joining("&"));
        } catch (GeneralSecurityException | ProviderException failure) {
            throw new PaymentGatewayUnavailableException();
        }
    }
}
