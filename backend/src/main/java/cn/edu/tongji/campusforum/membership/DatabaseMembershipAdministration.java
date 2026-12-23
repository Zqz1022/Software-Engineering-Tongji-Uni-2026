package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.AdminQuery;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipAdministration;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.MANDATORY)
public class DatabaseMembershipAdministration implements MembershipAdministration {
    private final AccountPolicy accounts;
    private final RenewalMapper renewals;
    private final MembershipReader memberships;
    private final Clock clock;

    public DatabaseMembershipAdministration(AccountPolicy accounts, RenewalMapper renewals,
            MembershipReader memberships, Clock clock) {
        this.accounts = accounts;
        this.renewals = renewals;
        this.memberships = memberships;
        this.clock = clock;
    }

    @Override
    public ExpiryChange adjustExpiry(long actorId, long userId, ExpiryUpdate input) {
        AdminQuery.id(userId);
        input.validate();
        // Same account -> entitlement order as payment grants, even before the first entitlement exists.
        accounts.lockUsers(Set.copyOf(List.of(actorId, userId)));
        accounts.requireManageableAccount(actorId, userId);
        var stored = renewals.lockExpiry(userId);
        var previous = stored == null ? null : stored.toInstant(ZoneOffset.UTC);
        if (!Objects.equals(previous, input.expectedExpiresAt())) {
            throw new BusinessException(409, "MEMBERSHIP_STATE_CHANGED", "会员期限已变化，请刷新后重新确认");
        }
        var now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        // A null new deadline means terminate now, using the server's clock.
        var until = input.expiresAt() == null ? now : input.expiresAt();
        boolean changed = !Objects.equals(previous, until);
        if (changed) renewals.saveExpiry(userId, LocalDateTime.ofInstant(until, ZoneOffset.UTC),
                LocalDateTime.ofInstant(now, ZoneOffset.UTC));
        return new ExpiryChange(previous, until, memberships.get(userId, now), changed);
    }
}
