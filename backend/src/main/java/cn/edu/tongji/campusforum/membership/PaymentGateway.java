package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import java.util.Map;

class PaymentGateway {
    private final Map<PaymentChannel, PaymentGateway> adapters;
    private final AlipayNotificationVerifier alipay;
    private final WechatNotificationVerifier wechat;

    PaymentGateway(AlipayNotificationVerifier alipay, WechatNotificationVerifier wechat) {
        this.adapters = Map.of();
        this.alipay = alipay;
        this.wechat = wechat;
    }

    PaymentGateway(Map<PaymentChannel, PaymentGateway> adapters) {
        this.adapters = Map.copyOf(adapters);
        var ali = adapters.get(PaymentChannel.ALIPAY);
        var wx = adapters.get(PaymentChannel.WECHAT_PAY);
        alipay = ali == null ? null : ali.alipay;
        wechat = wx == null ? null : wx.wechat;
    }

    private PaymentGateway adapter(Row order) {
        var adapter = adapters.get(order.channel());
        if (adapter == null) throw new PaymentGatewayUnavailableException();
        return adapter;
    }

    VerifiedPayment verifyAlipayNotification(Map<String, String> params) {
        PaymentVerificationException.require(alipay != null);
        return alipay.verify(params);
    }

    VerifiedPayment verifyWechatNotification(byte[] rawBody, WechatNotificationHeaders headers) {
        PaymentVerificationException.require(wechat != null);
        return wechat.verify(rawBody, headers);
    }

    PaymentCheckout createCheckout(Row order, CheckoutClientType clientType) {
        return adapter(order).createCheckout(order, clientType);
    }

    VerifiedPayment queryOrder(Row order) { return adapter(order).queryOrder(order); }

    ProviderCloseOutcome closeOrder(Row order) { return adapter(order).closeOrder(order); }
}
