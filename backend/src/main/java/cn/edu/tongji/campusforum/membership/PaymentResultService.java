package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.membership.MembershipOrderMapper.Row;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class PaymentResultService {
    private static final Logger LOG = LoggerFactory.getLogger(PaymentResultService.class);
    private final AccountPolicy accounts;
    private final RenewalMapper renewals;
    private final MembershipOrderMapper orders;
    private final PaymentTransactionMapper trades;
    private final MembershipRenewalService renewalService;
    private final Clock clock;
    private final TransactionTemplate transaction;

    PaymentResultService(AccountPolicy accounts, RenewalMapper renewals, MembershipOrderMapper orders,
            PaymentTransactionMapper trades, MembershipRenewalService renewalService, Clock clock,
            PlatformTransactionManager manager) {
        this.accounts = accounts;
        this.renewals = renewals;
        this.orders = orders;
        this.trades = trades;
        this.renewalService = renewalService;
        this.clock = clock;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    MembershipOrder applyVerifiedResult(VerifiedPayment payment) {
        return locked(payment.orderId(), order -> {
            payment.checkSnapshot(order);
            return switch (payment.status()) {
                case PENDING -> order;
                case CLOSED -> close(order);
                case SUCCEEDED -> succeed(order, payment);
            };
        }).view();
    }

    Row closeLocally(Row expected, boolean providerConfirmed) {
        return locked(expected.id(), order -> {
            PaymentVerificationException.require(order.buyerId() == expected.buyerId());
            if (order.providerRequestStarted() && !providerConfirmed) return order;
            return close(order);
        });
    }

    private Row locked(String orderId, Function<Row, Row> operation) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transaction.execute(status -> {
                    Long buyer = renewals.buyer(orderId);
                    if (buyer == null) throw new PaymentVerificationException("未知订单");
                    accounts.lockUsers(Set.of(buyer));
                    renewals.lockExpiry(buyer);
                    var order = orders.lockOrderForUpdate(orderId);
                    if (order == null || order.buyerId() != buyer) throw new PaymentVerificationException("未知订单");
                    return operation.apply(order);
                });
            } catch (TransientDataAccessException failure) {
                if (attempt == 3) throw failure;
            }
        }
    }

    private Row close(Row order) {
        if (order.successful() || "CLOSED".equals(order.paymentStatus())) return order;
        if (orders.closePending(order.id()) != 1) throw new IllegalStateException("Order close failed");
        return orders.lockOrderForUpdate(order.id());
    }

    private Row succeed(Row order, VerifiedPayment payment) {
        var existing = trades.lockTrade(order.id());
        if (existing != null) {
            if (!existing.matches(payment)) throw new PaymentVerificationException("交易信息冲突");
            if (order.successful()) return order;
        } else {
            var owner = trades.tradeOwner(payment);
            if (owner != null && !owner.equals(order.id())) {
                throw new PaymentVerificationException("渠道交易号已关联其他订单");
            }
            try {
                trades.insert(payment, utc(payment.paidAt()), utc(clock.instant()));
            } catch (DuplicateKeyException conflict) {
                throw new PaymentVerificationException("渠道交易号已关联其他订单");
            }
        }
        if ("CLOSED".equals(order.paymentStatus())) {
            LOG.info("Late verified success for closed order orderId={} channel={}", order.id(), order.channel());
        }
        renewalService.applyVerifiedOrder(order.id());
        return orders.lockOrderForUpdate(order.id());
    }

    static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);
    }
}
