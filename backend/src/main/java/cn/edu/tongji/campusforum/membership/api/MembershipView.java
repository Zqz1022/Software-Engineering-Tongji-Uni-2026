package cn.edu.tongji.campusforum.membership.api;

import java.time.Instant;

public record MembershipView(boolean active, Instant expiresAt, boolean goldName, String decorationCode) {
    public static MembershipView inactive() { return new MembershipView(false, null, false, null); }
}
