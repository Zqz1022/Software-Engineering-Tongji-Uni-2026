package cn.edu.tongji.campusforum.membership;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface RenewalMapper {
    @Select("SELECT buyer_id FROM membership_order WHERE id = #{orderId}")
    Long buyer(String orderId);

    @Select("SELECT expires_at FROM membership_entitlement WHERE user_id = #{userId} FOR UPDATE")
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    LocalDateTime lockExpiry(long userId);

    record PaidOrder(int durationDays, LocalDateTime paidAt, String grantStatus, LocalDateTime grantedUntil) {}

    @Select("""
            SELECT o.duration_days, p.paid_at, o.grant_status, o.granted_until
            FROM membership_order o JOIN payment_transaction p ON p.order_id = o.id
                AND p.channel = o.channel AND p.amount_fen = o.price_fen AND p.currency = o.currency
            WHERE o.id = #{orderId} AND o.buyer_id = #{userId}
            FOR UPDATE
            """)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    PaidOrder lockVerifiedOrder(String orderId, long userId);

    @Insert("""
            INSERT INTO membership_grant
                (order_id, user_id, duration_days, granted_at, previous_expires_at, new_expires_at)
            VALUES (#{orderId}, #{userId}, #{days}, #{now}, #{previous}, #{until})
            """)
    void recordGrant(String orderId, long userId, int days, LocalDateTime now,
            LocalDateTime previous, LocalDateTime until);

    @Insert("""
            INSERT INTO membership_entitlement (user_id, expires_at, updated_at)
            VALUES (#{userId}, #{until}, #{now})
            ON DUPLICATE KEY UPDATE expires_at = #{until}, updated_at = #{now}
            """)
    void saveExpiry(long userId, LocalDateTime until, LocalDateTime now);

    @Update("""
            UPDATE membership_order
            SET payment_status = 'SUCCEEDED', grant_status = 'GRANTED',
                paid_at = #{paidAt}, granted_at = #{now}, granted_until = #{until}
            WHERE id = #{orderId} AND grant_status = 'NOT_GRANTED'
            """)
    int finish(String orderId, LocalDateTime paidAt, LocalDateTime now, LocalDateTime until);
}
