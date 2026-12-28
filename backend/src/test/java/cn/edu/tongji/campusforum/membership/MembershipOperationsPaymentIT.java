package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.membership.api.MembershipOperations.PlanInput;
import cn.edu.tongji.campusforum.membership.api.MembershipOperations.PlanDelete;
import cn.edu.tongji.campusforum.moderation.AdminService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class MembershipOperationsPaymentIT extends MembershipPaymentSupport {
    @Autowired AdminService admin;

    @Test void aWithdrawnRepricedPlanStillPaysAndGrantsUsingTheOriginalOrder() throws Exception { verifyHistory(false); }
    @Test void aDeletedPlanStillPaysAndGrantsUsingTheOriginalOrder() throws Exception { verifyHistory(true); }

    private void verifyHistory(boolean delete) throws Exception {
        isolated(() -> {
            long plan = admin.createPlan(1005, new PlanInput("原价45天", 1000, "CNY", 45, true, "验证原价订单")).id();
            try {
                String id = order(PaymentChannel.ALIPAY, plan, true);
                admin.updatePlan(1006, plan, new PlanInput("新价90天", 2500, "CNY", 90, false, "改价并下架"));
                if (delete) admin.deletePlan(1005, plan, new PlanDelete("删除旧套餐"));
                notifyAli(signed(id, "TRADE_SUCCESS"), "success");
                state(id, "SUCCEEDED"); expiry(45);
                var saved = db.queryForMap("SELECT * FROM membership_order WHERE id=?", id);
                var grant = db.queryForMap("SELECT * FROM membership_grant WHERE order_id=?", id);
                mvc.perform(get("/api/v1/admin/membership/orders?orderId=" + id).with(user("1005")))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                        .andExpect(jsonPath("$.items[0].buyerId").value(buyer))
                        .andExpect(jsonPath("$.items[0].plan.name").value("原价45天"))
                        .andExpect(jsonPath("$.items[0].plan.priceFen").value(1000))
                        .andExpect(jsonPath("$.items[0].plan.durationDays").value(45))
                        .andExpect(jsonPath("$.items[0].paymentStatus").value("SUCCEEDED"))
                        .andExpect(jsonPath("$.items[0].grantStatus").value("GRANTED"))
                        .andExpect(jsonPath("$.items[0].providerTradeId").doesNotExist());
                notifyAli(signed(id, "TRADE_SUCCESS"), "success");
                assertThat(db.queryForMap("SELECT * FROM membership_order WHERE id=?", id)).isEqualTo(saved);
                assertThat(db.queryForMap("SELECT * FROM membership_grant WHERE order_id=?", id)).isEqualTo(grant);
                assertThat(db.queryForObject("SELECT expires_at FROM membership_entitlement WHERE user_id=?", LocalDateTime.class, buyer))
                        .isEqualTo(PaymentResultService.utc(clock.instant()).plusDays(45));
            } finally {
                db.update("DELETE FROM membership_grant WHERE user_id=?", buyer);
                db.update("DELETE FROM payment_transaction WHERE order_id IN (SELECT id FROM membership_order WHERE buyer_id=?)", buyer);
                db.update("DELETE FROM membership_order WHERE buyer_id=?", buyer);
                db.update("DELETE FROM audit_event WHERE target_type='PLAN' AND target_id=?", Long.toString(plan));
                db.update("DELETE FROM membership_plan WHERE id=?", plan);
            }
        });
    }
}
