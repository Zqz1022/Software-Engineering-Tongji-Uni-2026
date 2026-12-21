package cn.edu.tongji.campusforum.moderation;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.chat.ChatService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ModerationIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired ChatService chat;
    @Autowired org.mybatis.spring.SqlSessionTemplate sql;
    @MockitoSpyBean AuditMapper audits;

    MockHttpServletRequestBuilder write(String path, String actor, Object input) throws Exception {
        return post("/api/v1"+path).with(user(actor)).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(input));
    }
    long report(String type, long target) throws Exception {
        return json.readTree(mvc.perform(write("/reports","1004",Map.of("targetType",type,"targetId",target,"reason","请核查 <img src=x>")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
    MockHttpServletRequestBuilder resolve(long id, String actor, String action, String reason) throws Exception {
        return write("/moderation/reports/"+id+"/resolution",actor,Map.of("action",action,"reason",reason));
    }
    MockHttpServletRequestBuilder evidence(long id, String actor) {
        return get("/api/v1/moderation/reports/"+id+"/evidence").with(user(actor));
    }
    MockHttpServletRequestBuilder action(String type, long id, String action, String actor) throws Exception {
        return write("/moderation/content-actions",actor,Map.of("targetType",type,"targetId",id,"action",action,"reason","核实违反规范"));
    }
    String state(long id) { return jdbc.queryForObject("SELECT status FROM moderation_report WHERE id=?",String.class,id); }
    int auditCount(long id) { return jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE target_type='REPORT' AND target_id=? AND action LIKE 'RESOLVE_REPORT_%'",Integer.class,Long.toString(id)); }

    @Test
    void permissionsAreReadFromDatabaseAndVipDoesNotGrantThem() throws Exception {
        jdbc.update("INSERT INTO membership_entitlement(user_id,expires_at,updated_at) VALUES(1004,'2099-01-01',UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE expires_at='2099-01-01'");
        mvc.perform(get("/api/v1/auth/permissions").with(user("1004")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.administrator").value(false))
                .andExpect(jsonPath("$.moderatedBoardIds").isEmpty());
        mvc.perform(get("/api/v1/auth/permissions").with(user("1003")))
                .andExpect(jsonPath("$.moderatedBoardIds[0]").value(1));
        jdbc.update("DELETE FROM user_board_role WHERE user_id=1003"); sql.clearCache();
        mvc.perform(get("/api/v1/auth/permissions").with(user("1003"))).andExpect(jsonPath("$.moderatedBoardIds").isEmpty());
        mvc.perform(get("/api/v1/moderation/reports").with(user("1003"))).andExpect(status().isForbidden());
    }

    @Test
    void queueIsScopedOrderedFilteredAndContainsNoFreeText() throws Exception {
        long first=report("POST",1), second=report("COMMENT",1), outside=report("POST",4);
        mvc.perform(get("/api/v1/moderation/reports?size=1").with(user("1003")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.items[0].targetAuthorName").isString())
                .andExpect(jsonPath("$.items[0].reason").doesNotExist())
                .andExpect(jsonPath("$.items[0].resolutionReason").doesNotExist())
                .andExpect(jsonPath("$.items[0].contentSnapshot").doesNotExist());
        mvc.perform(get("/api/v1/moderation/reports?size=1&page=2").with(user("1003"))).andExpect(jsonPath("$.items[0].id").value(second));
        mvc.perform(get("/api/v1/moderation/reports?status=RESOLVED").with(user("1003"))).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/v1/moderation/reports").with(user("1002"))).andExpect(jsonPath("$.items[0].id").value(outside)).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/v1/moderation/reports?page=9007199254740991").with(user("1003"))).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        for (String query : List.of("status=BAD","status=OPEN&status=RESOLVED","page=0","size=101","page=1&page=2"))
            mvc.perform(get("/api/v1/moderation/reports?"+query).with(user("1003"))).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings={"POST","COMMENT"})
    void hideCommitsContentResolutionAndAuditAndIsIdempotent(String type) throws Exception {
        long id=report(type,1);
        mvc.perform(evidence(id,"1003")).andExpect(status().isOk()).andExpect(jsonPath("$.messages").isEmpty())
                .andExpect(jsonPath("$.contentSnapshot").isString()).andExpect(jsonPath("$.report.reason").value("请核查 <img src=x>"));
        String result=mvc.perform(resolve(id,"1003","HIDE_CONTENT","违反社区规范"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.outcome").value("HIDE_CONTENT")).andExpect(jsonPath("$.targetUrl").isEmpty())
                .andReturn().getResponse().getContentAsString();
        String table=type.equals("POST")?"forum_post":"forum_comment";
        assertThat(jdbc.queryForObject("SELECT visibility FROM "+table+" WHERE id=1",String.class)).isEqualTo("HIDDEN");
        assertThat(jdbc.queryForObject("SELECT resolved_by FROM moderation_report WHERE id=?",Long.class,id)).isEqualTo(1003);
        assertThat(auditCount(id)).isEqualTo(1);
        String again=mvc.perform(resolve(id,"1003","HIDE_CONTENT","违反社区规范")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(again)).isEqualTo(json.readTree(result)); assertThat(auditCount(id)).isEqualTo(1);
        mvc.perform(resolve(id,"1003","HIDE_CONTENT","另一理由")).andExpect(status().isConflict());
        mvc.perform(resolve(id,"1003","DISMISS","违反社区规范")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/reports/"+id).with(user("1004"))).andExpect(jsonPath("$.resolutionReason").value("违反社区规范"));
        if(type.equals("POST")) {
            mvc.perform(get("/api/v1/posts/1").with(user("1004"))).andExpect(status().isNotFound());
            mvc.perform(get("/api/v1/posts/1/comments").with(user("1004"))).andExpect(status().isNotFound());
        } else mvc.perform(get("/api/v1/posts/1/comments").with(user("1004"))).andExpect(jsonPath("$.total").value(1));
        mvc.perform(evidence(id,"1003")).andExpect(status().isOk()).andExpect(jsonPath("$.contentSnapshot").isString());
    }

    @ParameterizedTest
    @ValueSource(strings={"NO_ACTION","DISMISS"})
    void nonHideDecisionsPreserveContentAndCanBeDeletedOnlyFromReporterHistory(String outcome) throws Exception {
        long id=report("POST",1);
        mvc.perform(resolve(id,"1003",outcome,"核查说明")).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(outcome.equals("DISMISS")?"REJECTED":"RESOLVED"));
        assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=1",String.class)).isEqualTo("VISIBLE");
        mvc.perform(delete("/api/v1/reports/"+id).with(user("1004")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(evidence(id,"1003")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/moderation/reports").with(user("1003"))).andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void rejectsOrdinaryUsersCrossBoardAndRevokedOrRestrictedModerators() throws Exception {
        long id=report("POST",1);
        for(String actor:List.of("1001","1002","1004")) {
            mvc.perform(evidence(id,actor)).andExpect(status().isForbidden());
            mvc.perform(resolve(id,actor,"HIDE_CONTENT","拒绝越权")).andExpect(status().isForbidden());
            mvc.perform(action("POST",1,"HIDE",actor)).andExpect(status().isForbidden());
        }
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1003"); sql.clearCache();
        mvc.perform(evidence(id,"1003")).andExpect(status().isForbidden());
        jdbc.update("UPDATE app_user SET status='ACTIVE' WHERE id=1003");
        jdbc.update("DELETE FROM user_board_role WHERE user_id=1003"); sql.clearCache();
        mvc.perform(resolve(id,"1003","HIDE_CONTENT","已撤销角色")).andExpect(status().isForbidden());
        assertThat(state(id)).isEqualTo("OPEN"); assertThat(auditCount(id)).isZero();
    }

    @Test
    void privateReportsAreNeverExposedToModeratorsOrUnassignedAdmins() throws Exception {
        long conversation=chat.open(1001,1004).id();
        long message=chat.send(1001,conversation,UUID.randomUUID().toString(),"私密正文").id();
        long id=json.readTree(mvc.perform(write("/reports","1004",Map.of("targetType","MESSAGE","targetId",message,
                        "messageIds",List.of(message),"reason","含私密正文的原因")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(get("/api/v1/moderation/reports").with(user("1003"))).andExpect(jsonPath("$.total").value(0));
        mvc.perform(evidence(id,"1003")).andExpect(status().isForbidden());
        mvc.perform(resolve(id,"1003","NO_ACTION","私信越权")).andExpect(status().isForbidden());
        jdbc.update("UPDATE app_user SET administrator=TRUE WHERE id=1001"); sql.clearCache();
        mvc.perform(get("/api/v1/moderation/reports").with(user("1001")))
                .andExpect(jsonPath("$.items[0].id").value(id)).andExpect(jsonPath("$.items[0].reason").doesNotExist());
        mvc.perform(evidence(id,"1001")).andExpect(status().isForbidden());
        mvc.perform(resolve(id,"1001","NO_ACTION","尚未分派")).andExpect(status().isForbidden());
    }

    @Test
    void evidenceIsImmutableAndDeletedContentIsNotResurrected() throws Exception {
        long id=report("POST",1);
        String original=json.readTree(mvc.perform(evidence(id,"1003")).andReturn().getResponse().getContentAsString()).get("contentSnapshot").asString();
        jdbc.update("UPDATE forum_post SET body='编辑后的正文',visibility='DELETED' WHERE id=1"); sql.clearCache();
        mvc.perform(evidence(id,"1003")).andExpect(jsonPath("$.contentSnapshot").value(original)).andExpect(jsonPath("$.report.targetUrl").isEmpty());
        mvc.perform(resolve(id,"1003","HIDE_CONTENT","记录违规，原文已删")).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=1",String.class)).isEqualTo("DELETED");
    }

    @Test
    void moveImmediatelyChangesScopeAndAdministratorCanManagePublicReports() throws Exception {
        long id=report("POST",1), comment=report("COMMENT",1);
        mvc.perform(put("/api/v1/posts/1").with(user("1002")).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(Map.of("title","移动板块","body","移动正文","boardId",2,"campus","JIADING"))))
                .andExpect(status().isOk());
        for(long report:List.of(id,comment)) {
            mvc.perform(evidence(report,"1003")).andExpect(status().isForbidden());
            mvc.perform(evidence(report,"1002")).andExpect(status().isOk()).andExpect(jsonPath("$.report.boardId").value(2));
        }
        jdbc.update("UPDATE app_user SET administrator=TRUE WHERE id=1001"); sql.clearCache();
        mvc.perform(resolve(id,"1001","NO_ACTION","管理员核查")).andExpect(status().isOk());
    }

    @Test
    void csrfAuthenticationAndStrictInputValidation() throws Exception {
        long id=report("POST",1);
        mvc.perform(get("/api/v1/moderation/reports")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/moderation/reports/"+id+"/resolution").with(user("1003"))
                .contentType("application/json").content("{\"action\":\"DISMISS\",\"reason\":\"ok\"}")).andExpect(status().isForbidden());
        for(String reason:List.of(""," \t\n","　","a".repeat(1001)))
            mvc.perform(resolve(id,"1003","DISMISS",reason)).andExpect(status().isBadRequest());
        mvc.perform(resolve(id,"1003","RESTRICT_ACCOUNT","不支持公开限制账号")).andExpect(status().isBadRequest());
        mvc.perform(action("COMMENT",1,"CLOSE_COMMENTS","1003")).andExpect(status().isBadRequest());
        mvc.perform(evidence(0,"1003")).andExpect(status().isBadRequest());
        mvc.perform(evidence(9007199254740991L,"1003")).andExpect(status().isNotFound());
        mvc.perform(resolve(id,"1003","NO_ACTION","😀".repeat(1000))).andExpect(status().isOk());
    }

    @Test
    void closingAndOpeningCommentsUsesTheForumWriteGateAndAudit() throws Exception {
        mvc.perform(action("POST",1,"CLOSE_COMMENTS","1003")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.action").value("CLOSE_COMMENTS")).andExpect(jsonPath("$.actorId").value(1003));
        mvc.perform(write("/posts/1/comments","1004",Map.of("body","不能发送"))).andExpect(status().isConflict());
        mvc.perform(action("POST",1,"OPEN_COMMENTS","1003")).andExpect(status().isCreated());
        mvc.perform(write("/posts/1/comments","1004",Map.of("body","可以发送"))).andExpect(status().isCreated());
    }

    @Test
    void withdrawnReportCannotBeResolvedOrGenerateResolutionAudit() throws Exception {
        long id=report("POST",1);
        mvc.perform(post("/api/v1/reports/"+id+"/withdrawal").with(user("1004")).with(csrf())).andExpect(status().isOk());
        mvc.perform(resolve(id,"1003","HIDE_CONTENT","已撤回")).andExpect(status().isConflict());
        assertThat(state(id)).isEqualTo("WITHDRAWN"); assertThat(auditCount(id)).isZero();
    }

    @Test
    @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void auditFailureRollsBackContentAndReport() throws Exception {
        long id=report("POST",1);
        doThrow(new IllegalStateException("audit storage failure")).when(audits).insert(any());
        try {
            mvc.perform(resolve(id,"1003","HIDE_CONTENT","原子性验证")).andExpect(status().isInternalServerError());
            assertThat(state(id)).isEqualTo("OPEN"); assertThat(auditCount(id)).isZero();
            assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=1",String.class)).isEqualTo("VISIBLE");
        } finally { reset(audits); cleanup(id); }
    }

    @ParameterizedTest
    @ValueSource(strings={"SAME", "DIFFERENT", "WITHDRAWAL"})
    @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void concurrentResolutionAndCompetingResolutionOrWithdrawalHaveOneWinner(String scenario) throws Exception {
        long id=report("POST",1);
        // Different authorized actors must synchronize on content/report, not just their own user lock.
        jdbc.update("INSERT INTO user_board_role(user_id,board_id,created_at) VALUES(1002,1,UTC_TIMESTAMP(3))");
        try(var pool=Executors.newFixedThreadPool(2)) {
            var start=new CountDownLatch(1);
            var first=pool.submit(() -> { start.await(); return mvc.perform(resolve(id,"1003","HIDE_CONTENT","第一次处理")).andReturn().getResponse().getStatus(); });
            var second=pool.submit(() -> {
                start.await();
                return mvc.perform(scenario.equals("WITHDRAWAL") ? post("/api/v1/reports/"+id+"/withdrawal").with(user("1004")).with(csrf())
                        : resolve(id,"1002",scenario.equals("SAME")?"HIDE_CONTENT":"DISMISS",scenario.equals("SAME")?"第一次处理":"另一处置")).andReturn().getResponse().getStatus();
            });
            start.countDown();
            var results=List.of(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS));
            assertThat(results).containsExactlyInAnyOrder(200,scenario.equals("SAME")?200:409);
            assertThat(auditCount(id)).isEqualTo(state(id).equals("WITHDRAWN")?0:1);
            assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=1",String.class)).isEqualTo(first.get()==200?"HIDDEN":"VISIBLE");
        } finally {
            jdbc.update("DELETE FROM user_board_role WHERE user_id=1002 AND board_id=1");
            jdbc.update("UPDATE forum_post SET visibility='VISIBLE' WHERE id=1"); cleanup(id);
        }
    }
    void cleanup(long id) {
        jdbc.update("DELETE FROM audit_event WHERE target_type='REPORT' AND target_id=?",Long.toString(id));
        jdbc.update("DELETE FROM moderation_evidence WHERE report_id=?",id);
        jdbc.update("DELETE FROM moderation_report WHERE id=?",id);
    }
}
