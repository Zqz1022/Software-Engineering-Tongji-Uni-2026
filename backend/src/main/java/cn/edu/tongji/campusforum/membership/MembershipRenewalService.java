package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class MembershipRenewalService {
    private final AccountPolicy accounts;
    private final RenewalMapper renewals;
    private final Clock clock;

    MembershipRenewalService(AccountPolicy accounts, RenewalMapper renewals, Clock clock) {
        this.accounts = accounts;
        this.renewals = renewals;
        this.clock = clock;
    }

    // The trusted payment handler writes the verified transaction and calls this in the same transaction.
    @Transactional(propagation = Propagation.MANDATORY)
    public LocalDateTime applyVerifiedOrder(String orderId) {
        Long buyer = renewals.buyer(orderId);
        if (buyer == null) throw new IllegalStateException("Unknown membership order");

        // Serialize even the first two grants when the buyer has no entitlement row yet.
        accounts.lockUsers(Set.of(buyer));
        var previous = renewals.lockExpiry(buyer);
        var order = renewals.lockVerifiedOrder(orderId, buyer);
        if (order == null) throw new IllegalStateException("Missing or inconsistent verified transaction");
        if ("GRANTED".equals(order.grantStatus())) return order.grantedUntil();

        var now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);
        var base = previous != null && previous.isAfter(now) ? previous : now;
        var until = base.plusDays(order.durationDays()); // UTC, exactly 24 hours per day.
        renewals.recordGrant(orderId, buyer, order.durationDays(), now, previous, until);
        renewals.saveExpiry(buyer, until, now);
        if (renewals.finish(orderId, order.paidAt(), now, until) != 1) {
            throw new IllegalStateException("Membership order could not be finalized");
        }
        return until;
    }
}
