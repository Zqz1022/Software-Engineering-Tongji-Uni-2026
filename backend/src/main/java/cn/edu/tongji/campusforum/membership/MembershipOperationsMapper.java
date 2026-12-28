package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.membership.api.MembershipOperations.*;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface MembershipOperationsMapper {
    String PLANS = "SELECT id,name,price_fen,currency,duration_days,enabled FROM membership_plan";
    @Select(PLANS + " WHERE deleted_at IS NULL ORDER BY id")
    List<Plan> plans();
    @Select(PLANS + " WHERE id=#{id} AND deleted_at IS NULL FOR UPDATE")
    Plan lockPlan(long id);
    @Select("SELECT enabled,deleted_at FROM membership_plan WHERE id=#{id} FOR UPDATE")
    PlanState lockState(long id);
    @Update("UPDATE membership_plan SET deleted_at=#{now},updated_at=#{now} WHERE id=#{id}")
    void delete(long id, LocalDateTime now);
    record PlanState(boolean enabled, LocalDateTime deletedAt) {}
    @Insert("""
            INSERT INTO membership_plan(name,price_fen,currency,duration_days,enabled,created_at,updated_at)
            VALUES(#{input.name},#{input.priceFen},#{input.currency},#{input.durationDays},#{input.enabled},#{now},#{now})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(NewPlan row);
    @Update("""
            UPDATE membership_plan SET name=#{input.name},price_fen=#{input.priceFen},currency=#{input.currency},
                duration_days=#{input.durationDays},enabled=#{input.enabled},updated_at=#{now} WHERE id=#{id}
            """)
    void update(long id, PlanInput input, LocalDateTime now);
    String FILTER = """
            <where>
              <if test="buyerId != null">buyer_id=#{buyerId}</if>
              <if test="orderId != null">AND id=#{orderId}</if>
            </where>
            """;
    @Select("<script>SELECT COUNT(*) FROM membership_order " + FILTER + "</script>")
    long countOrders(OrderQuery query);
    @Select("<script>" + MembershipOrderMapper.ORDERS + FILTER
            + " ORDER BY created_at DESC,id DESC LIMIT #{size} OFFSET #{offset}</script>")
    List<MembershipOrderMapper.Row> orders(OrderQuery query);

    final class NewPlan {
        long id;
        final PlanInput input;
        final LocalDateTime now;
        NewPlan(PlanInput input, LocalDateTime now) { this.input = input; this.now = now; }
    }
}
