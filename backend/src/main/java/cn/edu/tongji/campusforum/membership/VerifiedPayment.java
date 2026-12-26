package cn.edu.tongji.campusforum.membership;

import static cn.edu.tongji.campusforum.membership.PaymentVerificationException.require;

import java.time.Instant;
import java.util.regex.Pattern;

record VerifiedPayment(PaymentChannel channel, String merchantId, String appId, String orderId,
        String providerTradeId, long amountFen, String currency, ProviderTradeStatus status, Instant paidAt) {
    static final Pattern ORDER_ID = Pattern.compile("[0-9a-f]{32}");

    VerifiedPayment {
        require(channel != null && status != null && validId(merchantId) && validId(appId));
        require(orderId != null && ORDER_ID.matcher(orderId).matches());
        require(amountFen >= 1 && amountFen <= 100_000_000 && "CNY".equals(currency));
        if (status == ProviderTradeStatus.SUCCEEDED) require(validId(providerTradeId) && paidAt != null);
    }

    private static boolean validId(String value) {
        return value != null && value.matches("[!-~]{1,128}");
    }

    void checkSnapshot(MembershipOrderMapper.Row order) {
        if (!order.id().equals(orderId) || order.channel() != channel || order.priceFen() != amountFen
                || !order.currency().equals(currency)) {
            throw new PaymentVerificationException("订单业务字段不匹配");
        }
    }
}
