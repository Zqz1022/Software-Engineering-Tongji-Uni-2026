package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.membership.api.MembershipOperations.PlanInput;
import cn.edu.tongji.campusforum.membership.api.MembershipOperations.PlanDelete;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.moderation.AdminService;
import cn.edu.tongji.campusforum.moderation.AuditWriter;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MembershipOperationsIT {
    static final String PLANS = "/api/v1/admin/membership/plans";
    static final String ORDERS = "/api/v1/admin/membership/orders";
    static final String INPUT = """
            {"name":"管理套餐","priceFen":1234,"currency":"CNY","durationDays":45,"enabled":true,"reason":"核定价格及有效时长"}
            """;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired org.apache.ibatis.session.SqlSession sql;
    @Autowired AdminService admin;
    @Autowired MembershipOrderService orders;
    @MockitoSpyBean AuditWriter audits;

    MockHttpServletRequestBuilder create(String input) {
        return post(PLANS).with(user("1005")).with(csrf().asHeader()).contentType("application/json").content(input);
    }
    MockHttpServletRequestBuilder update(long id, String input) {
        return put(PLANS + "/" + id).with(user("1005")).with(csrf().asHeader()).contentType("application/json").content(input);
    }
    long plan() throws Exception {
        var response = mvc.perform(create(INPUT)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.priceFen").value(1234)).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("id").asLong();
    }
    String order(long buyer, long plan) {
        return orders.createOrder(buyer, new OrderInput(plan, PaymentChannel.ALIPAY, UUID.randomUUID().toString())).id();
    }

    @Test void maintainsOffersAndAtomicAuditWhilePreservingExistingSnapshots() throws Exception {
        long id = plan();
        String order = order(1001, id);
        var snapshot = db.queryForMap("SELECT * FROM membership_order WHERE id=?", order);
        mvc.perform(update(id, INPUT.replace("1234", "2500").replace("45", "90").replace("管理套餐", "新套餐")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.priceFen").value(2500));
        String next = order(1001, id);
        assertThat(db.queryForMap("SELECT price_fen,duration_days,plan_name FROM membership_order WHERE id=?", next))
                .containsEntry("price_fen", 2500L).containsEntry("duration_days", 90).containsEntry("plan_name", "新套餐");
        mvc.perform(update(id, INPUT.replace("true", "false"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(get(PLANS).with(user("1005"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == " + id + ")].enabled").value(org.hamcrest.Matchers.contains(false)));
        mvc.perform(get("/api/v1/membership/plans").with(user("1001"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == " + id + ")]").isEmpty());
        assertThatThrownBy(() -> order(1001, id)).hasMessageContaining("套餐不存在或已下架");
        assertThat(db.queryForMap("SELECT * FROM membership_order WHERE id=?", order)).isEqualTo(snapshot);
        // Existing request remains replayable after withdrawal.
        assertThat(orders.createOrder(1001, new OrderInput(id, PaymentChannel.ALIPAY,
                (String) snapshot.get("client_request_id"))).id()).isEqualTo(order);
        mvc.perform(update(id, INPUT)).andExpect(status().isOk());
        assertThat(order(1001, id)).isNotBlank();
        mvc.perform(get("/api/v1/admin/audit-events?targetType=PLAN&reportRelated=false").with(user("1005")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items[0].action").value("UPDATE_MEMBERSHIP_PLAN"))
                .andExpect(jsonPath("$.items[0].actorId").value(1005))
                .andExpect(jsonPath("$.items[0].targetId").value(Long.toString(id)))
                .andExpect(jsonPath("$.items[0].reason").value("核定价格及有效时长"));
    }

    @Test void queriesAllBuyersInStableOrderWithIntersectingFiltersAndNoPaymentSideEffects() throws Exception {
        // Isolate history inside this rolled-back transaction.
        db.update("DELETE FROM membership_grant");
        db.update("DELETE FROM payment_transaction");
        db.update("DELETE FROM membership_order");
        String first = order(1001, 1), second = order(1001, 2), third = order(1004, 1);
        db.update("UPDATE membership_order SET created_at='2026-01-01',expires_at='2026-01-02'");
        db.update("UPDATE membership_order SET payment_status='CLOSED' WHERE id=?", third);
        var before = db.queryForList("SELECT * FROM membership_order ORDER BY id");
        long grants = db.queryForObject("SELECT COUNT(*) FROM membership_entitlement", Long.class);
        var sorted = new ArrayList<>(List.of(first, second, third)); sorted.sort(Comparator.reverseOrder());
        mvc.perform(get(ORDERS + "?size=1").with(user("1005"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3)).andExpect(jsonPath("$.items[0].id").value(sorted.getFirst()))
                .andExpect(jsonPath("$.items[0].buyerDisplayName").isString())
                .andExpect(jsonPath("$.items[0].clientRequestId").doesNotExist())
                .andExpect(jsonPath("$.items[0].providerRequestStarted").doesNotExist());
        mvc.perform(get(ORDERS + "?size=1&page=2").with(user("1005"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(sorted.get(1)));
        mvc.perform(get(ORDERS + "?buyerId=1001").with(user("1005"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));
        mvc.perform(get(ORDERS + "?buyerId=1001&orderId=" + third).with(user("1005")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get(ORDERS + "?orderId=" + first).with(user("1005"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.items[0].plan.priceFen").value(1000));
        mvc.perform(get(ORDERS + "?page=9007199254740991").with(user("1005"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty()).andExpect(jsonPath("$.total").value(3));
        assertThat(db.queryForList("SELECT * FROM membership_order ORDER BY id")).isEqualTo(before);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_entitlement", Long.class)).isEqualTo(grants);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM payment_transaction", Long.class)).isZero();
    }

    @Test void protectsAllOperationsFromOrdinaryVipModeratorRestrictedAndRevokedUsers() throws Exception {
        db.update("INSERT INTO membership_entitlement(user_id,expires_at,updated_at) VALUES(1004,'2099-01-01',UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE expires_at='2099-01-01'");
        for (String actor : List.of("1001", "1002", "1004")) {
            mvc.perform(get(PLANS).with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(get(ORDERS).with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(create(INPUT).with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(update(1, INPUT).with(user(actor))).andExpect(status().isForbidden());
        }
        for (String path : List.of(PLANS, ORDERS)) mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(post(PLANS).with(user("1005")).contentType("application/json").content(INPUT))
                .andExpect(status().isForbidden());
        mvc.perform(put(PLANS + "/1").with(user("1005")).contentType("application/json").content(INPUT))
                .andExpect(status().isForbidden());
        db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1006");
        db.update("UPDATE app_user SET administrator=FALSE WHERE id=1005");
        // JdbcTemplate fixtures bypass MyBatis invalidation inside this shared test transaction.
        // Real HTTP requests each open a fresh transaction/session.
        sql.clearCache();
        for (String actor : List.of("1005", "1006")) {
            mvc.perform(get(ORDERS).with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(update(1, INPUT).with(user(actor))).andExpect(status().isForbidden());
        }
    }

    @Test void rejectsInvalidPlanInputsAndUnknownOrRepeatedFilters() throws Exception {
        long count = db.queryForObject("SELECT COUNT(*) FROM membership_plan", Long.class);
        for (String body : List.of("{}", INPUT.replace("1234", "0"), INPUT.replace("1234", "1.5"),
                INPUT.replace("1234", "100000001"), INPUT.replace("1234", "\"12\""),
                INPUT.replace("45", "3651"), INPUT.replace("true", "null"), INPUT.replace("true", "\"true\""),
                INPUT.replace("管理套餐", " "), INPUT.replace("管理套餐", "x".repeat(61)),
                INPUT.replace("CNY", "USD"), INPUT.replace("核定价格及有效时长", " "),
                INPUT.replace("}", ",\"buyerId\":1001}"), INPUT.replace("\"enabled\":true,", ""))) {
            mvc.perform(create(body)).andExpect(status().isBadRequest());
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_plan", Long.class)).isEqualTo(count);
        mvc.perform(update(9007199254740991L, INPUT)).andExpect(status().isNotFound());
        mvc.perform(update(0, INPUT)).andExpect(status().isBadRequest());
        mvc.perform(get(PLANS + "?enabled=true").with(user("1005"))).andExpect(status().isBadRequest());
        for (String query : List.of("page=0", "size=101", "page=1&page=2", "buyerId=1&buyerId=2",
                "orderId=bad", "buyerId=-1", "buyerId=1.5", "buyerId=9007199254740992", "paid=true"))
            mvc.perform(get(ORDERS + "?" + query).with(user("1005"))).andExpect(status().isBadRequest());
    }

    @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void auditFailureRollsBackBothNewAndExistingPlans() {
        var before = db.queryForMap("SELECT * FROM membership_plan WHERE id=1");
        long count = db.queryForObject("SELECT COUNT(*) FROM membership_plan", Long.class);
        AuditWriter target = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(audits);
        doThrow(new IllegalStateException("audit unavailable")).when(target).append(anyLong(), anyString(), eq("PLAN"), anyString(), anyString());
        try {
            var input = new PlanInput("失败套餐", 555, "CNY", 77, false, "验证审计原子性");
            assertThatThrownBy(() -> admin.createPlan(1005, input)).hasMessageContaining("audit unavailable");
            assertThatThrownBy(() -> admin.updatePlan(1005, 1, input)).hasMessageContaining("audit unavailable");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_plan", Long.class)).isEqualTo(count);
            assertThat(db.queryForMap("SELECT * FROM membership_plan WHERE id=1")).isEqualTo(before);
        } finally { reset(target); }
    }

    @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentCheckoutAndPlanEditNeverMixSnapshotFields() throws Exception {
        var original = new PlanInput("原始套餐", 1234, "CNY", 45, true, "并发验证");
        long id = admin.createPlan(1005, original).id();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var buy = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return order(1001, id); });
            var edit = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS);
                return admin.updatePlan(1006, id, new PlanInput("更新套餐", 6789, "CNY", 90, true, "并发调价")); });
            String order = buy.get(15, TimeUnit.SECONDS); edit.get(15, TimeUnit.SECONDS);
            var saved = db.queryForMap("SELECT plan_name,price_fen,duration_days FROM membership_order WHERE id=?", order);
            assertThat(saved).isIn(Map.of("plan_name", "原始套餐", "price_fen", 1234L, "duration_days", 45),
                    Map.of("plan_name", "更新套餐", "price_fen", 6789L, "duration_days", 90));
        } finally {
            db.update("DELETE FROM membership_order WHERE plan_id=?", id);
            db.update("DELETE FROM audit_event WHERE target_type='PLAN' AND target_id=?", Long.toString(id));
            db.update("DELETE FROM membership_plan WHERE id=?", id);
        }
    }
    MockHttpServletRequestBuilder remove(long id) {
        return delete(PLANS + "/" + id).with(user("1005")).with(csrf().asHeader())
                .contentType("application/json").content("{\"reason\":\"清理下架套餐\"}");
    }

    @Test void deletesOnlyWithdrawnPlansAndPreservesHistoryWithIdempotentAudit() throws Exception {
        long id = plan();
        String order = order(1001, id);
        var snapshot = db.queryForMap("SELECT * FROM membership_order WHERE id=?", order);
        mvc.perform(remove(id)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PLAN_NOT_DISABLED"));
        mvc.perform(update(id, INPUT.replace("true", "false"))).andExpect(status().isOk());
        mvc.perform(remove(id)).andExpect(status().isNoContent());
        var deleted = db.queryForMap("SELECT * FROM membership_plan WHERE id=?", id);
        assertThat(deleted.get("deleted_at")).isNotNull();
        mvc.perform(remove(id)).andExpect(status().isNoContent());
        assertThat(db.queryForMap("SELECT * FROM membership_plan WHERE id=?", id)).isEqualTo(deleted);
        for (String endpoint : List.of(PLANS, "/api/v1/membership/plans"))
            mvc.perform(get(endpoint).with(user("1005"))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[?(@.id == " + id + ")]").isEmpty());
        mvc.perform(update(id, INPUT)).andExpect(status().isNotFound());
        mvc.perform(get(ORDERS + "?orderId=" + order).with(user("1005"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].plan.name").value("管理套餐"));
        assertThat(db.queryForMap("SELECT * FROM membership_order WHERE id=?", order)).isEqualTo(snapshot);
        assertThat(orders.createOrder(1001, new OrderInput(id, PaymentChannel.ALIPAY,
                (String) snapshot.get("client_request_id"))).id()).isEqualTo(order);
        assertThatThrownBy(() -> order(1001, id)).hasMessageContaining("套餐不存在或已下架");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_event WHERE action='DELETE_MEMBERSHIP_PLAN' AND target_id=?",
                Long.class, Long.toString(id))).isEqualTo(1);
        assertThat(db.queryForMap("SELECT actor_id,reason FROM audit_event WHERE action='DELETE_MEMBERSHIP_PLAN' AND target_id=?",
                Long.toString(id))).containsEntry("actor_id", 1005L).containsEntry("reason", "清理下架套餐");
        assertThatThrownBy(() -> db.update("UPDATE membership_plan SET enabled=TRUE WHERE id=?", id))
                .isInstanceOf(org.springframework.dao.DataAccessException.class)
                .hasMessageContaining("ck_membership_plan_deleted_disabled");
    }

    @Test void deletionRequiresCurrentAdminCsrfReasonAndValidIdentifier() throws Exception {
        long id = plan();
        mvc.perform(update(id, INPUT.replace("true", "false"))).andExpect(status().isOk());
        mvc.perform(delete(PLANS + "/" + id).with(csrf().asHeader()).contentType("application/json")
                .content("{\"reason\":\"清理下架套餐\"}")).andExpect(status().isUnauthorized());
        mvc.perform(delete(PLANS + "/" + id).with(user("1005")).contentType("application/json")
                .content("{\"reason\":\"清理下架套餐\"}")).andExpect(status().isForbidden());
        for (String actor : List.of("1001", "1002", "1004"))
            mvc.perform(remove(id).with(user(actor))).andExpect(status().isForbidden());
        for (String input : List.of("{}", "{\"reason\":null}", "{\"reason\":\" \"}",
                "{\"reason\":true}", "{\"reason\":\"原因\",\"enabled\":false}"))
            mvc.perform(remove(id).content(input)).andExpect(status().isBadRequest());
        mvc.perform(remove(id).param("enabled", "false")).andExpect(status().isBadRequest());
        mvc.perform(remove(0)).andExpect(status().isBadRequest());
        mvc.perform(remove(9007199254740991L)).andExpect(status().isNotFound());
        db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1006");
        db.update("UPDATE app_user SET administrator=FALSE WHERE id=1005");
        // JdbcTemplate fixtures bypass MyBatis invalidation inside this shared test transaction.
        // Real HTTP requests each open a fresh transaction/session.
        sql.clearCache();
        for (String actor : List.of("1005", "1006"))
            mvc.perform(remove(id).with(user(actor))).andExpect(status().isForbidden());
        assertThat(db.queryForObject("SELECT deleted_at FROM membership_plan WHERE id=?", java.time.LocalDateTime.class, id)).isNull();
    }

    @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void deletionAuditFailureRollsBackAndConcurrentDeletesAppendOnlyOneEvent() throws Exception {
        long id = admin.createPlan(1005, new PlanInput("待删除套餐", 1000, "CNY", 30, false, "删除测试")).id();
        AuditWriter target = org.springframework.test.util.AopTestUtils.getUltimateTargetObject(audits);
        var before = db.queryForMap("SELECT * FROM membership_plan WHERE id=?", id);
        try {
            doThrow(new IllegalStateException("audit unavailable")).when(target)
                    .append(anyLong(), eq("DELETE_MEMBERSHIP_PLAN"), eq("PLAN"), anyString(), anyString());
            assertThatThrownBy(() -> admin.deletePlan(1005, id, new PlanDelete("故障验证"))).hasMessageContaining("audit unavailable");
            assertThat(db.queryForMap("SELECT * FROM membership_plan WHERE id=?", id)).isEqualTo(before);
            reset(target);
            var barrier = new CyclicBarrier(2);
            try (var pool = Executors.newFixedThreadPool(2)) {
                var one = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); admin.deletePlan(1005,id,new PlanDelete("删除一")); return true; });
                var two = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); admin.deletePlan(1006,id,new PlanDelete("删除二")); return true; });
                assertThat(one.get(15, TimeUnit.SECONDS)).isTrue();
                assertThat(two.get(15, TimeUnit.SECONDS)).isTrue();
            }
            assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_event WHERE target_type='PLAN' AND target_id=? AND action='DELETE_MEMBERSHIP_PLAN'",
                    Long.class, Long.toString(id))).isEqualTo(1);
        } finally {
            reset(target);
            db.update("DELETE FROM audit_event WHERE target_type='PLAN' AND target_id=?", Long.toString(id));
            db.update("DELETE FROM membership_plan WHERE id=?", id);
        }
    }

    @Test @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void racingDeletionAndRelistingCannotResurrectADeletedPlan() throws Exception {
        var input = new PlanInput("下架套餐", 1000, "CNY", 30, false, "并发验证");
        long id = admin.createPlan(1005, input).id();
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var deleting = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                try { admin.deletePlan(1005,id,new PlanDelete("删除")); return "DELETED"; }
                catch (BusinessException failure) { return failure.code(); }
            });
            var relisting = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                try { admin.updatePlan(1006,id,new PlanInput("重新上架",1000,"CNY",30,true,"上架")); return "RELISTED"; }
                catch (BusinessException failure) { return failure.code(); }
            });
            var outcome = List.of(deleting.get(15,TimeUnit.SECONDS),relisting.get(15,TimeUnit.SECONDS));
            assertThat(outcome).isIn(List.of("DELETED","NOT_FOUND"), List.of("PLAN_NOT_DISABLED","RELISTED"));
            var row = db.queryForMap("SELECT enabled,deleted_at FROM membership_plan WHERE id=?",id);
            if(outcome.getFirst().equals("DELETED")) {
                assertThat(row.get("enabled")).isEqualTo(false);
                assertThat(row.get("deleted_at")).isNotNull();
            } else {
                assertThat(row.get("enabled")).isEqualTo(true);
                assertThat(row.get("deleted_at")).isNull();
            }
        } finally {
            db.update("DELETE FROM audit_event WHERE target_type='PLAN' AND target_id=?", Long.toString(id));
            db.update("DELETE FROM membership_plan WHERE id=?", id);
        }
    }

}
