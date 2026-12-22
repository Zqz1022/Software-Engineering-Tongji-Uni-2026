package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {"WECHAT_PAY_NATIVE_ENABLED=false", "WECHAT_PAY_H5_ENABLED=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MembershipOrderFailureIT {
    @TestConfiguration(proxyBeanMethods = false)
    static class Time {
        @Bean
        @Primary
        Clock orderClock() {
            return Clock.fixed(Instant.parse("2026-11-30T08:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired SqlSession sql;
    @MockitoSpyBean MembershipOrderMapper orders;
    private final String key = UUID.randomUUID().toString();

    private MockHttpServletRequestBuilder submit(String channel) {
        return post("/api/v1/membership/orders").with(user("1004")).with(csrf().asHeader())
                .contentType("application/json").content("""
                        {"planId":1,"channel":"%s","clientRequestId":"%s"}
                        """.formatted(channel, key));
    }

    private int count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM membership_order WHERE buyer_id=1004 "
                + "AND client_request_id=?", Integer.class, key);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM membership_order WHERE buyer_id=1004 AND client_request_id=?", key);
    }

    @Test
    void aDisabledChannelCannotCreateAnOrder() throws Exception {
        mvc.perform(submit("WECHAT_PAY")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("FEATURE_UNAVAILABLE"));
        assertThat(count()).isZero();
    }

    @Test
    void rollsBackAnInsertIfReadingItsSnapshotFails() throws Exception {
        doReturn(null).doThrow(new IllegalStateException("snapshot failure"))
                .when(orders).findByRequest(1004L, key);
        mvc.perform(submit("ALIPAY")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        verify(orders, times(2)).findByRequest(1004L, key);
        assertThat(count()).isZero();
    }

    @Test
    void retriesATransientFailureInANewTransactionWithTheOriginalKey() throws Exception {
        // The MyBatis interface is a proxy. Delegate subsequent reads to its real SQL implementation.
        var mapper = sql.getMapper(MembershipOrderMapper.class);
        doReturn(null).doThrow(new CannotAcquireLockException("transient"))
                .doAnswer(invocation -> mapper.findByRequest(1004L, key))
                .when(orders).findByRequest(1004L, key);
        mvc.perform(submit("ALIPAY")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdAt").value("2026-11-30T08:00:00.000Z"))
                .andExpect(jsonPath("$.expiresAt").value("2026-11-30T08:30:00.000Z"));
        verify(orders, times(4)).findByRequest(1004L, key);
        assertThat(count()).isOne();
    }

    @Test
    void stopsAfterThreeTransientFailures() throws Exception {
        doThrow(new CannotAcquireLockException("busy")).when(orders).lockPlan(1L);
        mvc.perform(submit("ALIPAY")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        verify(orders, times(3)).lockPlan(1L);
        assertThat(count()).isZero();
    }
}
