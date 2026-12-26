package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.apache.ibatis.session.SqlSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MembershipDecorationFailureIT {
    static final Instant T = Instant.parse("2028-06-01T08:00:00Z");
    static final LocalDateTime NOW = LocalDateTime.ofInstant(T, ZoneOffset.UTC);

    @TestConfiguration(proxyBeanMethods = false)
    static class Time {
        @Bean
        @Primary
        Clock decorationFailureClock() {
            return Clock.fixed(T, ZoneOffset.UTC);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired SqlSession sql;
    @Autowired MembershipReader reader;
    @MockitoSpyBean DecorationMapper decorations;
    private long userId;

    @BeforeEach
    void setUp() {
        var name = "装扮测试" + UUID.randomUUID();
        db.update("INSERT INTO app_user(display_name) VALUES (?)", name);
        userId = db.queryForObject("SELECT id FROM app_user WHERE display_name = ?", Long.class, name);
        db.update("""
                INSERT INTO membership_entitlement(user_id, expires_at, selected_decoration_code, updated_at)
                VALUES (?, ?, 'tongji-gold', ?)
                """, userId, NOW.plusDays(15), NOW);
    }

    @AfterEach
    void cleanUp() {
        if (userId == 0) return;
        db.update("DELETE FROM membership_entitlement WHERE user_id = ?", userId);
        db.update("DELETE FROM app_user WHERE id = ?", userId);
    }

    @Test
    void retriesTransientLockFailureAndCommitsOnce() throws Exception {
        var mapper = sql.getMapper(DecorationMapper.class);
        doThrow(new CannotAcquireLockException("busy"))
                .doAnswer(inv -> mapper.updateSelection(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)))
                .when(decorations).updateSelection(eq(userId), eq("siping-sakura"), any());

        mvc.perform(put("/api/v1/membership/me/decoration").with(user(Long.toString(userId))).with(csrf().asHeader())
                .contentType("application/json").content("""
                        {"decorationCode":"siping-sakura"}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decorationCode").value("siping-sakura"));
        verify(decorations, times(2)).updateSelection(eq(userId), eq("siping-sakura"), any());
        assertThat(reader.get(userId, T).decorationCode()).isEqualTo("siping-sakura");
    }

    @Test
    void stopsAfterThreeTransientFailuresAndPreservesPreviousDecoration() throws Exception {
        doThrow(new CannotAcquireLockException("busy"))
                .when(decorations).updateSelection(eq(userId), eq("jiading-lake"), any());

        mvc.perform(put("/api/v1/membership/me/decoration").with(user(Long.toString(userId))).with(csrf().asHeader())
                .contentType("application/json").content("""
                        {"decorationCode":"jiading-lake"}
                        """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        verify(decorations, times(3)).updateSelection(eq(userId), eq("jiading-lake"), any());
        assertThat(reader.get(userId, T).decorationCode()).isEqualTo("tongji-gold");
    }

    @Test
    void rollsBackIfUpdateFailsWithUnexpectedErrorAndPreservesPreviousDecoration() throws Exception {
        doAnswer(inv -> {
            throw new IllegalStateException("database write error");
        }).when(decorations).updateSelection(eq(userId), eq("wutong-autumn"), any());

        mvc.perform(put("/api/v1/membership/me/decoration").with(user(Long.toString(userId))).with(csrf().asHeader())
                .contentType("application/json").content("""
                        {"decorationCode":"wutong-autumn"}
                        """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
        assertThat(reader.get(userId, T).decorationCode()).isEqualTo("tongji-gold");
    }
}
