package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MembershipOrderRecoveryService {
    private final MembershipOrderMapper orders;
    private final AccountPolicy accounts;
    private final PaymentGateway gateway;
    private final PaymentResultService results;
    private final PaymentRefreshRateLimiter limiter;
    private final Clock clock;

    MembershipOrderRecoveryService(MembershipOrderMapper orders, AccountPolicy accounts, PaymentGateway gateway,
            PaymentResultService results, PaymentRefreshRateLimiter limiter, Clock clock) {
        this.orders = orders;
        this.accounts = accounts;
        this.gateway = gateway;
        this.results = results;
        this.limiter = limiter;
        this.clock = clock;
    }

    public MembershipOrder refreshOrder(long buyerId, String orderId) {
        var order = owned(buyerId, orderId);
        limiter.checkAndRecord(buyerId, orderId);
        if (order.successful()) return order.view();
        if (!order.providerRequestStarted()) {
            if (clock.instant().isBefore(order.expiresAtUtc())) return order.view();
            order = results.closeLocally(order, false);
            if (!order.providerRequestStarted() || order.successful()) return order.view();
        }
        try {
            return results.applyVerifiedResult(query(order));
        } catch (PaymentGatewayUnavailableException | PaymentVerificationException failure) {
            throw unavailable();
        }
    }

    private Row owned(long buyerId, String orderId) {
        if (orderId == null || !VerifiedPayment.ORDER_ID.matcher(orderId).matches()) {
            throw new BusinessException(400, "INVALID_REQUEST", "订单编号格式不正确");
        }
        accounts.requireActive(buyerId);
        var order = orders.findOwned(orderId, buyerId);
        if (order == null) throw new BusinessException(404, "NOT_FOUND", "订单不存在");
        return order;
    }

    public MembershipOrder closeOrder(long buyerId, String orderId) {
        return closeOrderInternal(owned(buyerId, orderId));
    }

    public void reconcileExpiredOrder(Row order) {
        if (!clock.instant().isBefore(order.expiresAtUtc())) closeOrderInternal(order);
    }

    private MembershipOrder closeOrderInternal(Row order) {
        if (order.successful() || "CLOSED".equals(order.paymentStatus())) return order.view();
        if (!order.providerRequestStarted()) {
            order = results.closeLocally(order, false);
            if (!"PENDING".equals(order.paymentStatus())) return order.view();
        }
        try {
            var payment = query(order);
            if (payment.status() != ProviderTradeStatus.PENDING) return results.applyVerifiedResult(payment);
            if (gateway.closeOrder(order) == ProviderCloseOutcome.CLOSED) {
                return results.closeLocally(order, true).view();
            }
            var confirmed = query(order);
            if (confirmed.status() != ProviderTradeStatus.SUCCEEDED) throw unavailable();
            return results.applyVerifiedResult(confirmed);
        } catch (PaymentGatewayUnavailableException | PaymentVerificationException failure) {
            throw unavailable();
        }
    }

    private VerifiedPayment query(Row order) {
        var payment = gateway.queryOrder(order);
        payment.checkSnapshot(order);
        return payment;
    }

    private static BusinessException unavailable() {
        return new BusinessException(503, "PROVIDER_UNAVAILABLE", "支付渠道暂时不可用，请稍后重试");
    }
}
