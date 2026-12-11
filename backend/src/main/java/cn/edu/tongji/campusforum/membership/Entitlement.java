package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.membership.api.MembershipView;
import java.time.Instant;

public record Entitlement(long userId, Instant expiresAt, String decorationCode) {
    public MembershipView at(Instant now) {
        boolean active = expiresAt != null && now.isBefore(expiresAt);
        return new MembershipView(active, expiresAt, active, active ? decorationCode : null);
    }
}
