package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import java.util.Map;

class PaymentGateway {
    private final AlipayNotificationVerifier alipay;
    private final WechatNotificationVerifier wechat;

    PaymentGateway(AlipayNotificationVerifier alipay, WechatNotificationVerifier wechat) {
        this.alipay = alipay;
        this.wechat = wechat;
    }

    VerifiedPayment verifyAlipayNotification(Map<String, String> params) {
        PaymentVerificationException.require(alipay != null);
        return alipay.verify(params);
    }

    VerifiedPayment verifyWechatNotification(byte[] rawBody, WechatNotificationHeaders headers) {
        PaymentVerificationException.require(wechat != null);
        return wechat.verify(rawBody, headers);
    }

    PaymentCheckout createAlipayCheckout(Row order, CheckoutClientType clientType) {
        throw new PaymentGatewayUnavailableException();
    }

    VerifiedPayment queryOrder(Row order) { throw new PaymentGatewayUnavailableException(); }

    ProviderCloseOutcome closeOrder(Row order) { throw new PaymentGatewayUnavailableException(); }
}
