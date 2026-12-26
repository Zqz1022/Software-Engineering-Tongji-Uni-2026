package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class MembershipCheckoutService {
    private final AccountPolicy accounts;
    private final MembershipOrderMapper orders;
    private final PaymentResultService results;
    private final PaymentChannels channels;
    private final PaymentGateway gateway;
    private final Clock clock;

    MembershipCheckoutService(AccountPolicy accounts, MembershipOrderMapper orders, PaymentResultService results,
            PaymentChannels channels, PaymentGateway gateway, Clock clock) {
        this.accounts = accounts;
        this.orders = orders;
        this.results = results;
        this.channels = channels;
        this.gateway = gateway;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PaymentCheckout checkoutOrder(long buyerId, String orderId, CheckoutInput input) {
        if (orderId == null || !VerifiedPayment.ORDER_ID.matcher(orderId).matches()) {
            throw new BusinessException(400, "INVALID_REQUEST", "订单编号格式不正确");
        }
        accounts.requireActive(buyerId);
        if (orders.findOwned(orderId, buyerId) == null) throw missing();
        Row snapshot;
        try {
            snapshot = results.locked(orderId, order -> {
                accounts.requireActive(buyerId);
                if (order.buyerId() != buyerId) throw missing();
                if (!"PENDING".equals(order.paymentStatus()) || !clock.instant().isBefore(order.expiresAtUtc())) {
                    throw notPayable();
                }
                if (order.channel() != PaymentChannel.ALIPAY || !channels.modeAvailable(order.channel(), input.clientType())) {
                    throw new BusinessException(503, "FEATURE_UNAVAILABLE", "当前设备的支付入口暂未开放");
                }
                if (order.providerRequestStarted()) return order;
                if (orders.markProviderRequestStarted(orderId) != 1) throw notPayable();
                return orders.lockOrderForUpdate(orderId);
            });
        } catch (PaymentVerificationException absent) {
            throw missing();
        }
        try {
            return gateway.createAlipayCheckout(snapshot, input.clientType());
        } catch (PaymentGatewayUnavailableException failure) {
            throw new BusinessException(503, "PROVIDER_UNAVAILABLE", "支付宝支付服务暂时不可用，请稍后重试或刷新订单");
        }
    }

    private static BusinessException missing() {
        return new BusinessException(404, "NOT_FOUND", "订单不存在");
    }

    private static BusinessException notPayable() {
        return new BusinessException(409, "ORDER_NOT_PAYABLE", "该订单当前不可支付，请刷新订单状态");
    }
}
