package cn.edu.tongji.campusforum.membership.api;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;

public record MembershipView(boolean active,
        @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss.SSSX", timezone = "UTC") Instant expiresAt,
        boolean goldName, String decorationCode) {
    public static MembershipView inactive() { return new MembershipView(false, null, false, null); }
}
