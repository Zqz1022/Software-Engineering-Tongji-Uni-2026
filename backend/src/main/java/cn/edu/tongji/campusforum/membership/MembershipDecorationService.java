package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.membership.api.MembershipView;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class MembershipDecorationService {
    private final AccountPolicy accounts;
    private final DecorationMapper decorations;
    private final RenewalMapper renewals;
    private final MembershipReader memberships;
    private final TransactionTemplate transaction;
    private final Clock clock;

    MembershipDecorationService(AccountPolicy accounts, DecorationMapper decorations,
            RenewalMapper renewals, MembershipReader memberships,
            TransactionTemplate transaction, Clock clock) {
        this.accounts = accounts;
        this.decorations = decorations;
        this.renewals = renewals;
        this.memberships = memberships;
        this.transaction = transaction;
        this.clock = clock;
    }

    List<MembershipDecoration> listDecorations(long userId) {
        accounts.requireActive(userId);
        return decorations.listAll();
    }

    MembershipView setDecoration(long userId, DecorationChoice choice) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transaction.execute(status -> applySelection(userId, choice));
            } catch (TransientDataAccessException failure) {
                if (attempt == 3) throw failure;
            }
        }
    }

    private MembershipView applySelection(long userId, DecorationChoice choice) {
        // Follow the shared account -> entitlement lock order used by renewals and expiry adjustments.
        accounts.lockUsers(Set.of(userId));
        accounts.requireActive(userId);
        LocalDateTime storedExpiry = renewals.lockExpiry(userId);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);

        if (choice.decorationCode() == null) {
            decorations.updateSelection(userId, null, nowUtc);
            return memberships.get(userId, now);
        }

        boolean active = storedExpiry != null && now.isBefore(storedExpiry.toInstant(ZoneOffset.UTC));
        if (!active) {
            throw new BusinessException(403, "VIP_REQUIRED", "仅有效 VIP 可设置主页装扮");
        }
        MembershipDecoration decoration = decorations.findByCode(choice.decorationCode());
        if (decoration == null) {
            throw new BusinessException(404, "NOT_FOUND", "主页装扮不存在");
        }
        if (decorations.updateSelection(userId, decoration.code(), nowUtc) != 1) {
            throw new IllegalStateException("Membership entitlement missing during decoration update");
        }
        return memberships.get(userId, now);
    }
}
