package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.membership.api.MembershipView;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {"ALIPAY_MOBILE_ENABLED=false", "WECHAT_PAY_NATIVE_ENABLED=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class MembershipOrderIT {
    private static final String PLANS = "/api/v1/membership/plans";
    private static final String OPTIONS = "/api/v1/membership/payment-options";
    private static final String ORDERS = "/api/v1/membership/orders";
    private static final String KEY = "f9e3fb03-9b97-4ae4-b9dc-c19ab15514be";
    private static final String REQUEST = """
            {"planId":1,"channel":"ALIPAY","clientRequestId":"%s"}
            """.formatted(KEY);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MembershipReader membership;
    @Autowired ObjectMapper json;
    @Autowired SqlSession sql;

    private MockHttpServletRequestBuilder submit(String body) {
        return post(ORDERS).with(user("1001")).with(csrf().asHeader()).contentType("application/json").content(body);
    }

    private JsonNode create(String body) throws Exception {
        var response = mvc.perform(submit(body)).andExpect(status().isCreated()).andReturn().getResponse();
        return json.readTree(response.getContentAsString());
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM membership_order", Integer.class);
    }

    @Test
    void listsOnlyEnabledPlansInIdOrderAndIndependentChannelModes() throws Exception {
        jdbc.update("UPDATE membership_plan SET enabled=FALSE WHERE id=2");
        mvc.perform(get(PLANS).with(user("1001"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(1))
                .andExpect(jsonPath("$.items[0].name").value("月度会员"))
                .andExpect(jsonPath("$.items[0].enabled").value(true))
                .andExpect(jsonPath("$.items[0].priceFen").value(1000))
                .andExpect(jsonPath("$.items[0].currency").value("CNY"))
                .andExpect(jsonPath("$.items[0].durationDays").value(30))
                .andExpect(jsonPath("$.items[1].id").value(3));
        mvc.perform(get(OPTIONS).with(user("1001"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].channel").value("ALIPAY"))
                .andExpect(jsonPath("$.items[0].desktopEnabled").value(true))
                .andExpect(jsonPath("$.items[0].mobileEnabled").value(false))
                .andExpect(jsonPath("$.items[1].channel").value("WECHAT_PAY"))
                .andExpect(jsonPath("$.items[1].desktopEnabled").value(false))
                .andExpect(jsonPath("$.items[1].mobileEnabled").value(true));
    }

    @Test
    void createsAnUnpaidSessionOwnedSnapshotForThirtyMinutesWithoutGrantingVip() throws Exception {
        int before = count();
        var order = create(REQUEST);
        String id = order.get("id").asString();
        assertThat(id).matches("[a-f0-9]{32}");
        assertThat(order.size()).isEqualTo(10);
        assertThat(order.get("channel").asString()).isEqualTo("ALIPAY");
        assertThat(order.get("plan")).isEqualTo(json.readTree("""
                {"planId":1,"name":"月度会员","priceFen":1000,"currency":"CNY","durationDays":30}
                """));
        assertThat(order.get("paymentStatus").asString()).isEqualTo("PENDING");
        assertThat(order.get("grantStatus").asString()).isEqualTo("NOT_GRANTED");
        for (String name : List.of("paidAt", "grantedAt", "grantedUntil")) {
            assertThat(order.get(name).isNull()).isTrue();
        }
        var created = Instant.parse(order.get("createdAt").asString());
        var expires = Instant.parse(order.get("expiresAt").asString());
        assertThat(Duration.between(created, expires)).isEqualTo(Duration.ofMinutes(30));
        assertThat(jdbc.queryForObject("SELECT created_at FROM membership_order WHERE id=?",
                LocalDateTime.class, id)).isEqualTo(LocalDateTime.ofInstant(created, ZoneOffset.UTC));
        assertThat(jdbc.queryForObject("SELECT buyer_id FROM membership_order WHERE id=? AND "
                + "provider_request_started=FALSE", Long.class, id)).isEqualTo(1001);
        assertThat(count()).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM membership_entitlement WHERE user_id=1001 "
                + "AND expires_at IS NOT NULL", Integer.class)).isZero();
    }

    @Test
    void orderingWithAnInitializedButInactiveEntitlementLeavesItInactive() throws Exception {
        jdbc.update("""
                INSERT INTO membership_entitlement (user_id,expires_at,updated_at)
                VALUES (1001,NULL,'2026-11-30 08:00:00.000')
                ON DUPLICATE KEY UPDATE expires_at=NULL, updated_at='2026-11-30 08:00:00.000'
                """);
        var order = create(REQUEST.replace("ALIPAY", "WECHAT_PAY"));
        var now = Instant.parse(order.get("createdAt").asString());
        assertThat(membership.get(1001, now)).isEqualTo(MembershipView.inactive());
        assertThat(jdbc.queryForObject("SELECT updated_at FROM membership_entitlement WHERE user_id=1001",
                LocalDateTime.class)).isEqualTo(LocalDateTime.of(2026, 11, 30, 8, 0));
    }

    @Test
    void retainsAnExistingMembershipAndEnforcesTheBuyerRequestKeyInMySql() throws Exception {
        jdbc.update("""
                INSERT INTO membership_entitlement (user_id,expires_at,updated_at)
                VALUES (1001,'2099-01-01 00:00:00.000',UTC_TIMESTAMP(3))
                ON DUPLICATE KEY UPDATE expires_at='2099-01-01 00:00:00.000'
                """);
        var first = create(REQUEST);
        assertThat(create(REQUEST.replace(KEY, KEY.toUpperCase(Locale.ROOT)))).isEqualTo(first);
        assertThat(jdbc.queryForObject("SELECT expires_at FROM membership_entitlement WHERE user_id=1001",
                LocalDateTime.class)).isEqualTo(LocalDateTime.of(2099, 1, 1, 0, 0));
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO membership_order (id,buyer_id,client_request_id,channel,plan_id,plan_name,
                    price_fen,currency,duration_days,created_at,expires_at)
                SELECT REPLACE(UUID(),'-',''),buyer_id,client_request_id,channel,plan_id,plan_name,
                    price_fen,currency,duration_days,created_at,expires_at
                FROM membership_order WHERE id=?
                """, first.get("id").asString())).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void replaysTheFrozenSnapshotAfterRepricingAndWithdrawalAndRejectsReusedKeys() throws Exception {
        int before = count();
        var first = create(REQUEST);
        jdbc.update("UPDATE membership_plan SET name='新名称', price_fen=1, duration_days=3650 WHERE id=1");
        sql.clearCache();
        assertThat(create(REQUEST)).isEqualTo(first);
        String next = REQUEST.replace("f9e3fb03", "abbaface");
        assertThat(create(next).get("plan").get("priceFen").asLong()).isOne();
        jdbc.update("UPDATE membership_plan SET enabled=FALSE WHERE id=1");
        sql.clearCache();
        assertThat(create(REQUEST)).isEqualTo(first);
        for (String changed : List.of(REQUEST.replace(":1,", ":2,"), REQUEST.replace("ALIPAY", "WECHAT_PAY"))) {
            mvc.perform(submit(changed)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        }
        for (String unavailable : List.of(REQUEST.replace("f9e3fb03", "00000001"), REQUEST.replace(":1,", ":9007199254740991,")
                .replace("f9e3fb03", "00000002"))) {
            mvc.perform(submit(unavailable)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
        assertThat(count()).isEqualTo(before + 2);
    }

    @Test
    void scopesTheSameKeyToTheBuyerAndAllowsWeChat() throws Exception {
        int before = count();
        var first = create(REQUEST);
        var second = mvc.perform(submit(REQUEST.replace("ALIPAY", "WECHAT_PAY")).with(user("1002")))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.channel").value("WECHAT_PAY"))
                .andReturn().getResponse();
        String id = json.readTree(second.getContentAsString()).get("id").asString();
        assertThat(id).isNotEqualTo(first.get("id").asString());
        assertThat(jdbc.queryForObject("SELECT buyer_id FROM membership_order WHERE id=?", Long.class, id))
                .isEqualTo(1002);
        assertThat(count()).isEqualTo(before + 2);
    }

    @Test
    void rejectsForgedFactsInvalidIdsChannelsAndRequestKeysWithoutWriting() throws Exception {
        int before = count();
        mvc.perform(submit(REQUEST).queryParam("priceFen", "1")).andExpect(status().isBadRequest());
        mvc.perform(submit(REQUEST).queryParam("buyerId", "1002")).andExpect(status().isBadRequest());
        for (String field : List.of("\"priceFen\":1", "\"buyerId\":1002", "\"currency\":\"CNY\"",
                "\"durationDays\":999", "\"paymentStatus\":\"SUCCEEDED\"", "\"grantStatus\":\"GRANTED\"")) {
            mvc.perform(submit(REQUEST.replace("}", "," + field + "}"))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        for (String id : List.of("null", "true", "0", "-1", "1.5", "\"1\"", "9007199254740992", "9223372036854775808")) {
            mvc.perform(submit(REQUEST.replace(":1,", ":" + id + ","))).andExpect(status().isBadRequest());
        }
        for (String input : List.of("{}", REQUEST.replace("\"ALIPAY\"", "null"), REQUEST.replace("\"ALIPAY\"", "0"),
                REQUEST.replace("ALIPAY", "BANK"), REQUEST.replace("f9e3fb03", "1"),
                REQUEST.replace("f9e3fb03", "not-uuid"), REQUEST.replace("\"clientRequestId\"", "\"id\""))) {
            mvc.perform(submit(input)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        assertThat(count()).isEqualTo(before);
    }

    @Test
    void deniesAnonymousMissingCsrfAndRestrictedRequestsIncludingRetries() throws Exception {
        mvc.perform(post(ORDERS).with(csrf()).contentType("application/json").content(REQUEST))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(ORDERS).with(user("1001")).contentType("application/json").content(REQUEST))
                .andExpect(status().isForbidden());
        create(REQUEST);
        int before = count();
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1001");
        sql.clearCache();
        for (String path : List.of(PLANS, OPTIONS)) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).with(user("1001"))).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        }
        for (String body : List.of(REQUEST, REQUEST.replace("f9e3fb03", "eeeeeeee"))) {
            mvc.perform(submit(body)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCOUNT_RESTRICTED"));
        }
        assertThat(count()).isEqualTo(before);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentRetriesCommitOnlyOneOrder() throws Exception {
        String key = UUID.randomUUID().toString();
        String body = REQUEST.replace(KEY, key);
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var left = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return create(body); });
            var right = pool.submit(() -> { barrier.await(5, TimeUnit.SECONDS); return create(body); });
            assertThat(left.get(15, TimeUnit.SECONDS)).isEqualTo(right.get(15, TimeUnit.SECONDS));
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM membership_order WHERE buyer_id=1001 "
                    + "AND client_request_id=?", Integer.class, key)).isOne();
        } finally {
            jdbc.update("DELETE FROM membership_order WHERE buyer_id=1001 AND client_request_id=?", key);
        }
    }
}
