package cn.edu.tongji.campusforum.membership;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface MembershipOrderMapper {
    String PLANS = """
            SELECT id, name, price_fen, currency, duration_days, enabled
            FROM membership_plan WHERE enabled = TRUE AND deleted_at IS NULL
            """;

    @Select(PLANS + " ORDER BY id")
    List<MembershipPlan> listPlans();

    @Select(PLANS + " AND id = #{id} FOR SHARE")
    MembershipPlan lockPlan(long id);

    String ORDERS = """
            SELECT id, channel, plan_id, plan_name, price_fen, currency, duration_days,
                   payment_status, grant_status, created_at, expires_at, paid_at, granted_at, granted_until,
                   buyer_id, provider_request_started FROM membership_order
            """;

    @Select("SELECT COUNT(*) FROM membership_order WHERE buyer_id = #{buyerId}")
    long countByBuyer(long buyerId);

    @Select(ORDERS + """
            WHERE buyer_id = #{buyerId}
            ORDER BY created_at DESC, id DESC LIMIT #{size} OFFSET #{offset}
            """)
    List<Row> listByBuyer(long buyerId, int size, long offset);

    @Select(ORDERS + " WHERE id = #{orderId} AND buyer_id = #{buyerId}")
    Row findOwned(String orderId, long buyerId);

    @Select(ORDERS + " WHERE id = #{orderId} FOR UPDATE")
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    Row lockOrderForUpdate(String orderId);

    int BATCH_SIZE = 50;

    @Select(ORDERS + """
            WHERE payment_status = 'PENDING' AND expires_at <= #{now}
              AND (expires_at > #{afterExpiry} OR (expires_at = #{afterExpiry} AND id > #{afterId}))
            ORDER BY expires_at ASC, id ASC LIMIT
            """ + BATCH_SIZE)
    List<Row> expired(LocalDateTime now, LocalDateTime afterExpiry, String afterId);

    @Update("""
            UPDATE membership_order SET payment_status = 'CLOSED'
            WHERE id = #{orderId} AND payment_status = 'PENDING' AND grant_status = 'NOT_GRANTED'
            """)
    int closePending(String orderId);

    @Update("""
            UPDATE membership_order SET provider_request_started = TRUE
            WHERE id = #{orderId} AND payment_status = 'PENDING' AND grant_status = 'NOT_GRANTED'
            """)
    int markProviderRequestStarted(String orderId);

    @Select(ORDERS + " WHERE buyer_id = #{buyerId} AND client_request_id = #{key}")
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
            LocalDateTime grantedAt, LocalDateTime grantedUntil, long buyerId, boolean providerRequestStarted) {
        boolean successful() { return "SUCCEEDED".equals(paymentStatus) || "GRANTED".equals(grantStatus); }

        Instant expiresAtUtc() { return utc(expiresAt); }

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
