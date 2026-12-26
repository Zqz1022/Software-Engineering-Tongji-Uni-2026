package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

final class AlipayLiveGateway extends PaymentGateway {
    private final AlipayLiveConfig config;
    private final AlipayCheckoutSigner signer;
    private final HttpClient client;
    private final ObjectMapper json;

    AlipayLiveGateway(AlipayLiveConfig config, WechatNotificationVerifier wechat, ObjectMapper json, Clock clock) {
        super(new AlipayNotificationVerifier(config.appId(), config.sellerId(), config.publicKey(), clock), wechat);
        this.config = config;
        this.json = json;
        signer = new AlipayCheckoutSigner(config.appId(), config.origin(), config.privateKey(), json, clock);
        client = HttpClient.newBuilder().connectTimeout(config.connectTimeout()).build();
    }

    @Override
    PaymentCheckout createAlipayCheckout(Row order, CheckoutClientType type) {
        if (order.channel() != PaymentChannel.ALIPAY) throw new PaymentGatewayUnavailableException();
        return signer.checkout(order, type, config.gateway().toString());
    }

    @Override
    VerifiedPayment queryOrder(Row order) {
        return execute(order, "alipay.trade.query", result -> {
            require("10000".equals(result.path("code").stringValue()));
            require(order.id().equals(result.path("out_trade_no").stringValue()));
            String amount = result.path("total_amount").stringValue();
            require(amount != null && amount.matches("[0-9]+(?:\\.[0-9]{1,2})?"));
            long fen = new BigDecimal(amount).movePointRight(2).longValueExact();
            require(fen == order.priceFen() && "CNY".equals(order.currency()));
            var status = switch (result.path("trade_status").stringValue()) {
                case "TRADE_SUCCESS", "TRADE_FINISHED" -> ProviderTradeStatus.SUCCEEDED;
                case "WAIT_BUYER_PAY" -> ProviderTradeStatus.PENDING;
                case "TRADE_CLOSED" -> ProviderTradeStatus.CLOSED;
                default -> throw new PaymentGatewayUnavailableException();
            };
            Instant paidAt = status == ProviderTradeStatus.SUCCEEDED
                    ? LocalDateTime.parse(result.path("send_pay_date").stringValue(), AlipayCheckoutSigner.DATE)
                            .atZone(AlipayCheckoutSigner.SHANGHAI).toInstant() : null;
            return new VerifiedPayment(PaymentChannel.ALIPAY, config.sellerId(), config.appId(), order.id(),
                    result.path("trade_no").stringValue(), fen, "CNY", status, paidAt);
        });
    }

    @Override
    ProviderCloseOutcome closeOrder(Row order) {
        return execute(order, "alipay.trade.close", result -> {
            if ("10000".equals(result.path("code").stringValue())) {
                require(order.id().equals(result.path("out_trade_no").stringValue()));
                return ProviderCloseOutcome.CLOSED;
            }
            require("40004".equals(result.path("code").stringValue()));
            return switch (result.path("sub_code").stringValue()) {
                case "ACQ.TRADE_NOT_EXIST" -> ProviderCloseOutcome.CLOSED;
                case "ACQ.TRADE_STATUS_ERROR" -> ProviderCloseOutcome.ALREADY_PAID;
                default -> throw new PaymentGatewayUnavailableException();
            };
        });
    }

    private <Result> Result execute(Row order, String method, Function<JsonNode, Result> decode) {
        try {
            require(order.channel() == PaymentChannel.ALIPAY);
            var request = HttpRequest.newBuilder(config.gateway()).timeout(config.readTimeout())
                    .header("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(signer.tradeRequest(method, order))).build();
            var pending = client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray());
            try {
                var response = pending.get(config.readTimeout().toMillis(), TimeUnit.MILLISECONDS);
                require(response.statusCode() == 200);
                var result = verifiedResponse(response.body(), method.replace('.', '_') + "_response");
                checkIfPresent(result, "out_trade_no", order.id());
                checkIfPresent(result, "app_id", config.appId());
                checkIfPresent(result, "seller_id", config.sellerId());
                checkIfPresent(result, "trans_currency", "CNY");
                checkIfPresent(result, "receipt_currency", "CNY");
                return decode.apply(result);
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

    private static void checkIfPresent(JsonNode result, String field, String expected) {
        require(!result.has(field) || expected.equals(result.get(field).stringValue()));
    }

    JsonNode verifiedResponse(byte[] body, String field) {
        byte[] signed = null;
        String signature = null;
        try (var parser = json.createParser(body)) {
            require(parser.nextToken() == JsonToken.START_OBJECT);
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                String name = parser.currentName();
                var token = parser.nextToken();
                if (field.equals(name)) {
                    require(signed == null && token == JsonToken.START_OBJECT);
                    int start = Math.toIntExact(parser.currentTokenLocation().getByteOffset());
                    parser.skipChildren();
                    int end = Math.toIntExact(parser.currentTokenLocation().getByteOffset()) + 1;
                    signed = Arrays.copyOfRange(body, start, end);
                } else if ("sign".equals(name)) {
                    require(signature == null && token == JsonToken.VALUE_STRING);
                    signature = parser.getString();
                } else {
                    parser.skipChildren();
                }
            }
            require(parser.currentToken() == JsonToken.END_OBJECT && parser.nextToken() == null);
        }
        require(signed != null && signature != null);
        PaymentSignature.verify(config.publicKey(), signature, signed);
        return json.reader().with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(signed);
    }
}
