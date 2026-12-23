package cn.edu.tongji.campusforum.membership;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;

record MembershipOrder(String id, PaymentChannel channel, PlanSnapshot plan,
        String paymentStatus, String grantStatus,
        @JsonFormat(pattern = UTC_MILLIS, timezone = "UTC") Instant createdAt,
        @JsonFormat(pattern = UTC_MILLIS, timezone = "UTC") Instant expiresAt,
        @JsonFormat(pattern = UTC_MILLIS, timezone = "UTC") Instant paidAt,
        @JsonFormat(pattern = UTC_MILLIS, timezone = "UTC") Instant grantedAt,
        @JsonFormat(pattern = UTC_MILLIS, timezone = "UTC") Instant grantedUntil) {
    private static final String UTC_MILLIS = "yyyy-MM-dd'T'HH:mm:ss.SSSX";

    record PlanSnapshot(long planId, String name, long priceFen, String currency, int durationDays) {}
}
