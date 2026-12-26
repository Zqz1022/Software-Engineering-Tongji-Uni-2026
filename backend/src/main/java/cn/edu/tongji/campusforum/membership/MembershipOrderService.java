package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class MembershipOrderService {
    private final AccountPolicy accounts;
    private final MembershipOrderMapper orders;
    private final PaymentChannels channels;
    private final TransactionTemplate transaction;
    private final Clock clock;

    MembershipOrderService(AccountPolicy accounts, MembershipOrderMapper orders, PaymentChannels channels,
            TransactionTemplate transaction, Clock clock) {
        this.accounts = accounts;
        this.orders = orders;
        this.channels = channels;
        this.transaction = transaction;
        this.clock = clock;
    }

    List<MembershipPlan> listPlans(long buyerId) {
        accounts.requireActive(buyerId);
        return orders.listPlans();
    }

    List<PaymentChannels.Option> listPaymentOptions(long buyerId) {
        accounts.requireActive(buyerId);
        return channels.options();
    }

    @Transactional(readOnly = true)
    public MembershipOrderPage listOrders(long buyerId, MembershipOrderQuery query) {
        accounts.requireActive(buyerId);
        long total = orders.countByBuyer(buyerId);
        if (query.beyondLastPage(total)) {
            return new MembershipOrderPage(List.of(), query.page(), query.size(), total);
        }
        var items = orders.listByBuyer(buyerId, query.size(), (query.page() - 1) * query.size())
                .stream().map(MembershipOrderMapper.Row::view).toList();
        return new MembershipOrderPage(items, query.page(), query.size(), total);
    }

    MembershipOrder getOrder(long buyerId, String orderId) {
        accounts.requireActive(buyerId);
        if (!VerifiedPayment.ORDER_ID.matcher(orderId).matches()) {
            throw new BusinessException(400, "INVALID_REQUEST", "订单编号格式不正确");
        }
        var order = orders.findOwned(orderId, buyerId);
        if (order == null) throw new BusinessException(404, "NOT_FOUND", "订单不存在");
        return order.view();
    }

    MembershipOrder createOrder(long buyerId, OrderInput input) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transaction.execute(status -> createOrReplay(buyerId, input));
            } catch (TransientDataAccessException failure) {
                if (attempt == 3) throw failure;
            }
        }
    }

    private MembershipOrder createOrReplay(long buyerId, OrderInput input) {
        // Serialize retries before the first consistent read, including a race with account restriction.
        accounts.lockUsers(Set.of(buyerId));
        accounts.requireActive(buyerId);
        var existing = orders.findByRequest(buyerId, input.clientRequestId());
        if (existing != null) {
            if (existing.planId() != input.planId() || existing.channel() != input.channel()) {
                throw new BusinessException(409, "IDEMPOTENCY_CONFLICT", "该请求编号已用于其他套餐或支付渠道");
            }
            return existing.view();
        }

        // A replay remains valid even if the plan or channel has since been disabled.
        if (!channels.available(input.channel())) {
            throw new BusinessException(503, "FEATURE_UNAVAILABLE", "该支付渠道暂未开放");
        }
        MembershipPlan plan = orders.lockPlan(input.planId());
        if (plan == null) {
            throw new BusinessException(404, "NOT_FOUND", "套餐不存在或已下架");
        }
        var now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);
        String id = UUID.randomUUID().toString().replace("-", "");
        orders.insert(id, buyerId, input, plan, now, now.plusMinutes(30));
        return orders.findByRequest(buyerId, input.clientRequestId()).view();
    }
}
