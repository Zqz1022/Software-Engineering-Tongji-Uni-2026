package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;
import static java.nio.charset.StandardCharsets.UTF_8;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

final class WechatPayLiveGateway extends PaymentGateway {
    private static final String TRANSACTIONS = "/v3/pay/transactions/";
    private final WechatPayLiveConfig config;
    private final ObjectMapper json;
    private final Clock clock;
    private final HttpClient client;
    private final WechatPayApiSigner signer;
    private final WechatNotificationVerifier verifier;

    WechatPayLiveGateway(WechatPayLiveConfig config, ObjectMapper json, Clock clock) {
        this(config, json, clock, new WechatNotificationVerifier(config.appId(), config.mchId(),
                config.platformPublicKeyId(), config.platformPublicKey(), config.apiKey(), json, clock));
    }

    private WechatPayLiveGateway(WechatPayLiveConfig config, ObjectMapper json, Clock clock,
            WechatNotificationVerifier verifier) {
        super(null, verifier);
        this.config = config;
        this.json = json;
        this.clock = clock;
        this.verifier = verifier;
        signer = new WechatPayApiSigner(config, clock);
        client = HttpClient.newBuilder().connectTimeout(config.connectTimeout()).build();
    }

    @Override
    PaymentCheckout createCheckout(Row order, CheckoutClientType type) {
        boolean mobile = type == CheckoutClientType.MOBILE;
        var fields = new LinkedHashMap<String, Object>();
        fields.put("appid", config.appId());
        fields.put("mchid", config.mchId());
        fields.put("description", order.planName());
        fields.put("out_trade_no", order.id());
        fields.put("time_expire", order.expiresAtUtc().truncatedTo(ChronoUnit.SECONDS)
                .atOffset(ZoneOffset.ofHours(8)).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        fields.put("notify_url", config.origin() + WechatPayLiveConfig.NOTIFY_PATH);
        fields.put("amount", Map.of("total", order.priceFen(), "currency", "CNY"));
        if (mobile) fields.put("scene_info", Map.of("payer_client_ip", "127.0.0.1", "h5_info", Map.of("type", "Wap")));
        return execute(order, mobile ? "h5" : "native", fields, (status, result) -> {
            require(status == 200);
            String url = result.path(mobile ? "h5_url" : "code_url").stringValue();
            require(url != null && !url.isBlank() && url.length() <= 4096);
            URI uri = URI.create(url);
            require(uri.getHost() != null && uri.getUserInfo() == null && uri.getPort() <= 65535
                    && ("https".equalsIgnoreCase(uri.getScheme()) || (!mobile && "weixin".equalsIgnoreCase(uri.getScheme()))));
            if (mobile) {
                require(uri.getRawFragment() == null);
                String back = config.origin() + "/vip/orders/" + order.id() + "?from=wechat";
                url += (uri.getRawQuery() == null ? "?" : "&") + "redirect_url=" + URLEncoder.encode(back, UTF_8);
                require(url.length() <= 4096);
            }
            return new PaymentCheckout(order.id(), mobile ? CheckoutMode.REDIRECT : CheckoutMode.QR_CODE,
                    url, order.expiresAtUtc());
        });
    }

    @Override
    VerifiedPayment queryOrder(Row order) {
        return execute(order, "out-trade-no/" + order.id() + "?mchid=" + config.mchId(), null,
                (status, result) -> decodeQuery(order, status, result));
    }

    VerifiedPayment decodeQuery(Row order, int status, JsonNode result) {
        if (status == 404 && "ORDERNOTEXIST".equals(result.path("code").stringValue())) {
            return new VerifiedPayment(PaymentChannel.WECHAT_PAY, config.mchId(), config.appId(), order.id(),
                    null, order.priceFen(), order.currency(), ProviderTradeStatus.PENDING,
                    clock.instant().truncatedTo(ChronoUnit.MILLIS));
        }
        require(status == 200);
        String state = result.path("trade_state").stringValue();
        if ("SUCCESS".equals(state)) {
            var payment = verifier.transaction(result);
            payment.checkSnapshot(order);
            require(result.hasNonNull("success_time"));
            return payment;
        }
        require(config.appId().equals(result.path("appid").stringValue())
                && config.mchId().equals(result.path("mchid").stringValue())
                && order.id().equals(result.path("out_trade_no").stringValue()));
        var tradeStatus = switch (state) {
            case "NOTPAY", "USERPAYING" -> ProviderTradeStatus.PENDING;
            case "CLOSED", "REVOKED", "PAYERROR" -> ProviderTradeStatus.CLOSED;
            case null, default -> throw new PaymentVerificationException("未知交易状态");
        };
        var amount = result.path("amount");
        if (amount.hasNonNull("total")) {
            var total = amount.path("total");
            require(total.isIntegralNumber() && total.canConvertToLong() && total.longValue() == order.priceFen());
        }
        if (amount.hasNonNull("currency")) require("CNY".equals(amount.path("currency").stringValue()));
        String trade = null;
        if (result.hasNonNull("transaction_id")) {
            trade = result.path("transaction_id").stringValue();
            require(trade != null && !trade.isBlank());
        }
        var payment = new VerifiedPayment(PaymentChannel.WECHAT_PAY, config.mchId(), config.appId(), order.id(),
                trade, order.priceFen(), "CNY", tradeStatus, clock.instant().truncatedTo(ChronoUnit.MILLIS));
        payment.checkSnapshot(order);
        return payment;
    }

    @Override
    ProviderCloseOutcome closeOrder(Row order) {
        return execute(order, "out-trade-no/" + order.id() + "/close", Map.of("mchid", config.mchId()), (status, result) -> {
            if (status == 204) return ProviderCloseOutcome.CLOSED;
            String code = result.path("code").stringValue();
            if ((status == 400 || status == 404) && ("ORDER_CLOSED".equals(code) || "ORDERNOTEXIST".equals(code))) {
                return ProviderCloseOutcome.CLOSED;
            }
            if ((status == 400 || status == 403) && "ORDERPAID".equals(code)) return ProviderCloseOutcome.ALREADY_PAID;
            throw new PaymentGatewayUnavailableException();
        });
    }

    private <Result> Result execute(Row order, String resource, Map<String, Object> fields,
            BiFunction<Integer, JsonNode, Result> decode) {
        try {
            require(order.channel() == PaymentChannel.WECHAT_PAY && VerifiedPayment.ORDER_ID.matcher(order.id()).matches());
            String path = TRANSACTIONS + resource;
            String body = fields == null ? "" : json.writeValueAsString(fields);
            var builder = HttpRequest.newBuilder(URI.create(WechatPayLiveConfig.HOST + path)).timeout(config.readTimeout())
                    .header("Accept", "application/json")
                    .header("Authorization", signer.authorization(fields == null ? "GET" : "POST", path, body));
            if (fields != null) {
                builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body, UTF_8));
            }
            var pending = client.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            try {
                var response = pending.get(config.readTimeout().toMillis(), TimeUnit.MILLISECONDS);
                int status = response.statusCode();
                byte[] bytes = response.body();
                require(status != 204 || (resource.endsWith("/close") && bytes.length == 0));
                signer.verifyResponse(response.headers(), bytes, status == 204);
                return decode.apply(status, status == 204 ? null : verifier.parse(bytes));
            } finally {
                pending.cancel(true);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new PaymentGatewayUnavailableException();
        } catch (ExecutionException | TimeoutException | RuntimeException invalid) {
            throw new PaymentGatewayUnavailableException();
        }
    }
}
