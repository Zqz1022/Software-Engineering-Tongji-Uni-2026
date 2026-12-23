package cn.edu.tongji.campusforum.membership;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
interface MembershipOrderMapper {
    String PLANS = """
            SELECT id, name, price_fen, currency, duration_days, enabled
            FROM membership_plan WHERE enabled = TRUE
            """;

    @Select(PLANS + " ORDER BY id")
    List<MembershipPlan> listPlans();

    @Select(PLANS + " AND id = #{id} FOR SHARE")
    MembershipPlan lockPlan(long id);

    @Select("""
            SELECT id, channel, plan_id, plan_name, price_fen, currency, duration_days,
                   payment_status, grant_status, created_at, expires_at, paid_at, granted_at, granted_until
            FROM membership_order WHERE buyer_id = #{buyerId} AND client_request_id = #{key}
            """)
    Row findByRequest(long buyerId, String key);

    @Insert("""
            INSERT INTO membership_order (id, buyer_id, client_request_id, channel,
                plan_id, plan_name, price_fen, currency, duration_days, created_at, expires_at)
            VALUES (#{id}, #{buyerId}, #{input.clientRequestId}, #{input.channel},
                #{plan.id}, #{plan.name}, #{plan.priceFen}, #{plan.currency}, #{plan.durationDays},
                #{createdAt}, #{expiresAt})
            """)
    void insert(String id, long buyerId, OrderInput input, MembershipPlan plan,
            LocalDateTime createdAt, LocalDateTime expiresAt);

    record Row(String id, PaymentChannel channel, long planId, String planName, long priceFen,
            String currency, int durationDays, String paymentStatus, String grantStatus,
            LocalDateTime createdAt, LocalDateTime expiresAt, LocalDateTime paidAt,
            LocalDateTime grantedAt, LocalDateTime grantedUntil) {
        MembershipOrder view() {
            var snapshot = new MembershipOrder.PlanSnapshot(planId, planName, priceFen, currency, durationDays);
            return new MembershipOrder(id, channel, snapshot, paymentStatus, grantStatus,
                    utc(createdAt), utc(expiresAt), utc(paidAt), utc(grantedAt), utc(grantedUntil));
        }

        private static Instant utc(LocalDateTime value) {
            return value == null ? null : value.toInstant(ZoneOffset.UTC);
        }
    }
}
