package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.AdminQuery;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipOperations;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.user.api.UserDirectory;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class DatabaseMembershipOperations implements MembershipOperations {
    private final AccountPolicy accounts;
    private final UserDirectory users;
    private final MembershipOperationsMapper data;
    private final Clock clock;

    public DatabaseMembershipOperations(AccountPolicy accounts, UserDirectory users,
            MembershipOperationsMapper data, Clock clock) {
        this.accounts = accounts; this.users = users; this.data = data; this.clock = clock;
    }
    @Override public PlanList plans(long actorId) {
        accounts.requireAdministrator(actorId);
        return new PlanList(data.plans());
    }
    @Override public Plan createPlan(long actorId, PlanInput input) {
        accounts.requireAdministrator(actorId); input.validate();
        var row = new MembershipOperationsMapper.NewPlan(input, LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        data.insert(row);
        return data.lockPlan(row.id);
    }
    @Override public Plan updatePlan(long actorId, long planId, PlanInput input) {
        accounts.requireAdministrator(actorId); AdminQuery.id(planId); input.validate();
        // Exclusive plan lock serializes against the shared lock used to freeze a new order.
        if (data.lockPlan(planId) == null) throw new BusinessException(404, "NOT_FOUND", "套餐不存在");
        data.update(planId, input, LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        return data.lockPlan(planId);
    }
    @Override public boolean deletePlan(long actorId, long planId) {
        accounts.requireAdministrator(actorId); AdminQuery.id(planId);
        var state = data.lockState(planId);
        if (state == null) throw new BusinessException(404, "NOT_FOUND", "套餐不存在");
        if (state.deletedAt() != null) return false;
        if (state.enabled()) throw new BusinessException(409, "PLAN_NOT_DISABLED", "请先下架套餐，再删除");
        data.delete(planId, LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        return true;
    }
    @Override public OrderPage orders(long actorId, OrderQuery query) {
        accounts.requireAdministrator(actorId);
        long total = data.countOrders(query);
        if (query.offset() >= total) return new OrderPage(List.of(), query.page(), query.size(), total);
        var rows = data.orders(query);
        var buyers = users.getBatch(rows.stream().map(MembershipOrderMapper.Row::buyerId).collect(Collectors.toSet()));
        var items = rows.stream().map(row -> {
            var order = row.view();
            var plan = order.plan();
            var buyer = buyers.get(row.buyerId());
            return new AdminOrder(order.id(), row.buyerId(), buyer == null ? "已注销账号" : buyer.displayName(),
                    order.channel().name(), new PlanSnapshot(plan.planId(), plan.name(), plan.priceFen(), plan.currency(), plan.durationDays()),
                    order.paymentStatus(), order.grantStatus(), order.createdAt(), order.expiresAt(), order.paidAt(),
                    order.grantedAt(), order.grantedUntil());
        }).toList();
        return new OrderPage(items, query.page(), query.size(), total);
    }
}
