package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.membership.api.MembershipView;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.security.Principal;
import java.time.Clock;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class MembershipStatusController {
    private final MembershipReader memberships;
    private final AccountPolicy accounts;
    private final Clock clock;

    MembershipStatusController(MembershipReader memberships, AccountPolicy accounts, Clock clock) {
        this.memberships = memberships;
        this.accounts = accounts;
        this.clock = clock;
    }

    @GetMapping("/api/v1/membership/me")
    MembershipView getMyMembership(Principal principal) {
        long userId = Long.parseLong(principal.getName());
        accounts.requireActive(userId);
        return memberships.get(userId, clock.instant());
    }
}
