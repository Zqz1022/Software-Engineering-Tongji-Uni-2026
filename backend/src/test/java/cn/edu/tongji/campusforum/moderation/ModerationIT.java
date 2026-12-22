package cn.edu.tongji.campusforum.moderation;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.chat.ChatService;
import cn.edu.tongji.campusforum.notifications.NotificationService;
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
    @MockitoSpyBean NotificationService notifications;

    MockHttpServletRequestBuilder write(String path, String actor, Object input) throws Exception {
        return post("/api/v1"+path).with(user(actor)).with(csrf()).contentType("application/json")
                .content(json.writeValueAsString(input));
    }
    long report(String type, long target) throws Exception {
        return json.readTree(mvc.perform(write("/reports","1004",Map.of("targetType",type,"targetId",target,"reason","请核查 <img src=x>")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
    MockHttpServletRequestBuilder resolve(long id, String actor, String action, String reason) throws Exception {
        return write(targetPath(id)+"/resolution",actor,Map.of("action",action,"reason",reason,"reportIds",List.of(id)));
    }
    MockHttpServletRequestBuilder evidence(long id, String actor) {
        return get("/api/v1"+targetPath(id)+"/evidence").with(user(actor));
    }
    MockHttpServletRequestBuilder action(String type, long id, String action, String actor) throws Exception {
        return write("/moderation/content-actions",actor,Map.of("targetType",type,"targetId",id,"action",action,"reason","核实违反规范"));
    }
    String targetPath(long id) {
        return jdbc.queryForObject("SELECT CONCAT('/moderation/reports/',target_type,'/',target_id) FROM moderation_report WHERE id=?",String.class,id);
    }
    String state(long id) { return jdbc.queryForObject("SELECT status FROM moderation_report WHERE id=?",String.class,id); }
    int auditCount(long id) { return jdbc.queryForObject("SELECT COUNT(*) FROM audit_event a JOIN moderation_report r ON r.resolution_audit_id=a.id WHERE r.id=?",Integer.class,id); }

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
                .andExpect(jsonPath("$.items[0].targetType").value("POST"))
                .andExpect(jsonPath("$.items[0].targetAuthorName").isString())
                .andExpect(jsonPath("$.items[0].reason").doesNotExist())
                .andExpect(jsonPath("$.items[0].resolutionReason").doesNotExist())
                .andExpect(jsonPath("$.items[0].contentSnapshot").doesNotExist());
        mvc.perform(get("/api/v1/moderation/reports?size=1&page=2").with(user("1003"))).andExpect(jsonPath("$.items[0].targetType").value("COMMENT"));
        mvc.perform(get("/api/v1/moderation/reports?status=RESOLVED").with(user("1003"))).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/v1/moderation/reports").with(user("1002"))).andExpect(jsonPath("$.items[0].targetId").value(4)).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/v1/moderation/reports?page=9007199254740991").with(user("1003"))).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        for (String query : List.of("status=BAD","status=OPEN&status=RESOLVED","page=0","size=101","page=1&page=2"))
            mvc.perform(get("/api/v1/moderation/reports?"+query).with(user("1003"))).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings={"POST","COMMENT"})
    void hideCommitsContentResolutionAndAuditAndIsIdempotent(String type) throws Exception {
        long id=report(type,1);
        mvc.perform(evidence(id,"1003")).andExpect(status().isOk())
                .andExpect(jsonPath("$.reports[0].contentSnapshot").isString()).andExpect(jsonPath("$.reports[0].reason").value("请核查 <img src=x>"));
        String result=mvc.perform(resolve(id,"1003","HIDE_CONTENT","违反社区规范"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.target.status").value("RESOLVED"))
                .andExpect(jsonPath("$.reports[0].outcome").value("HIDE_CONTENT")).andExpect(jsonPath("$.targetUrl").isEmpty())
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
        mvc.perform(evidence(id,"1003")).andExpect(status().isOk()).andExpect(jsonPath("$.reports[0].contentSnapshot").isString());
    }

    @ParameterizedTest
    @ValueSource(strings={"DISMISS"})
    void nonHideDecisionsPreserveContentAndCanBeDeletedOnlyFromReporterHistory(String outcome) throws Exception {
        long id=report("POST",1);
        mvc.perform(resolve(id,"1003",outcome,"核查说明")).andExpect(status().isOk())
                .andExpect(jsonPath("$.target.status").value("REJECTED"));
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
        mvc.perform(evidence(id,"1003")).andExpect(status().isBadRequest());
        mvc.perform(resolve(id,"1003","DISMISS","私信越权")).andExpect(status().isBadRequest());
        jdbc.update("UPDATE app_user SET administrator=TRUE WHERE id=1001"); sql.clearCache();
        mvc.perform(get("/api/v1/moderation/reports").with(user("1001"))).andExpect(jsonPath("$.total").value(0));
        mvc.perform(evidence(id,"1001")).andExpect(status().isBadRequest());
        mvc.perform(resolve(id,"1001","DISMISS","尚未分派")).andExpect(status().isBadRequest());
    }

    @Test
    void evidenceIsImmutableAndDeletedContentIsNotResurrected() throws Exception {
        long id=report("POST",1);
        String original=json.readTree(mvc.perform(evidence(id,"1003")).andReturn().getResponse().getContentAsString()).get("reports").get(0).get("contentSnapshot").asString();
        jdbc.update("UPDATE forum_post SET body='编辑后的正文',visibility='DELETED' WHERE id=1"); sql.clearCache();
        mvc.perform(evidence(id,"1003")).andExpect(jsonPath("$.reports[0].contentSnapshot").value(original)).andExpect(jsonPath("$.targetUrl").isEmpty());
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
            mvc.perform(evidence(report,"1002")).andExpect(status().isOk()).andExpect(jsonPath("$.target.boardId").value(2));
        }
        jdbc.update("UPDATE app_user SET administrator=TRUE WHERE id=1001"); sql.clearCache();
        mvc.perform(resolve(id,"1001","DISMISS","管理员核查")).andExpect(status().isOk());
    }

    @Test
    void csrfAuthenticationAndStrictInputValidation() throws Exception {
        long id=report("POST",1);
        mvc.perform(get("/api/v1/moderation/reports")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1"+targetPath(id)+"/resolution").with(user("1003"))
                .contentType("application/json").content("{\"action\":\"DISMISS\",\"reason\":\"ok\"}")).andExpect(status().isForbidden());
        for(String reason:List.of(""," \t\n","　","a".repeat(1001)))
            mvc.perform(resolve(id,"1003","DISMISS",reason)).andExpect(status().isBadRequest());
        mvc.perform(resolve(id,"1003","NO_ACTION","已移除操作")).andExpect(status().isBadRequest());
        mvc.perform(resolve(id,"1003","RESTRICT_ACCOUNT","不支持公开限制账号")).andExpect(status().isBadRequest());
        mvc.perform(action("COMMENT",1,"CLOSE_COMMENTS","1003")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/moderation/reports/POST/0/evidence").with(user("1003"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/moderation/reports/POST/9007199254740991/evidence").with(user("1003"))).andExpect(status().isNotFound());
        mvc.perform(resolve(id,"1003","DISMISS","😀".repeat(1000))).andExpect(status().isOk());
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
    long reportAs(String actor,String type,long target,String reason) throws Exception {
        return json.readTree(mvc.perform(write("/reports",actor,Map.of("targetType",type,"targetId",target,"reason",reason)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
    @ParameterizedTest
    @ValueSource(strings={"POST","COMMENT"})
    void groupsDifferentReportersAndNotifiesTheAuthorExactlyOnce(String type) throws Exception {
        long first=report(type,1), second=reportAs("1001",type,1,"第二个举报人的理由");
        mvc.perform(get("/api/v1/moderation/reports").with(user("1003")))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].reportCount").value(2));
        mvc.perform(evidence(first,"1003")).andExpect(status().isOk())
                .andExpect(jsonPath("$.reports.length()").value(2)).andExpect(jsonPath("$.reports[1].reason").value("第二个举报人的理由"))
                .andExpect(jsonPath("$.reports[0].reporterId").doesNotExist());
        var input=Map.of("action","HIDE_CONTENT","reason","违规处理说明","reportIds",List.of(first,second));
        for(int repeat=0;repeat<2;repeat++)
            mvc.perform(write(targetPath(first)+"/resolution","1003",input)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.target.pendingCount").value(0)).andExpect(jsonPath("$.target.status").value("RESOLVED"));
        assertThat(state(first)).isEqualTo("RESOLVED"); assertThat(state(second)).isEqualTo("RESOLVED");
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT resolution_audit_id) FROM moderation_report WHERE id IN (?,?)",Integer.class,first,second)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM system_notification",Integer.class)).isEqualTo(1);
        long owner=type.equals("POST")?1002:1001;
        mvc.perform(get("/api/v1/notifications").with(user(Long.toString(owner))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].content").value("你的"+(type.equals("POST")?"帖子":"评论")+"经核查违反社区规范，已作隐藏处理。处理理由：违规处理说明"))
                .andExpect(jsonPath("$.items[0].reporterId").doesNotExist());
        mvc.perform(get("/api/v1/notifications").with(user("1004"))).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void withdrawnReasonsAreInvisibleAndAllWithdrawnTargetsDisappear() throws Exception {
        long first=report("POST",1), second=reportAs("1001","POST",1,"撤回后绝不返回的理由");
        mvc.perform(post("/api/v1/reports/"+second+"/withdrawal").with(user("1001")).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/moderation/reports").with(user("1003")))
                .andExpect(jsonPath("$.items[0].reportCount").value(1));
        mvc.perform(evidence(first,"1003")).andExpect(jsonPath("$.reports.length()").value(1))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("撤回后绝不返回的理由"))));
        mvc.perform(write(targetPath(first)+"/resolution","1003",Map.of("action","DISMISS","reason","旧选择集","reportIds",List.of(first,second))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORT_SET_CHANGED"));
        mvc.perform(post("/api/v1/reports/"+first+"/withdrawal").with(user("1004")).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/moderation/reports").with(user("1003"))).andExpect(jsonPath("$.total").value(0));
        mvc.perform(evidence(first,"1003")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/moderation/reports?status=WITHDRAWN").with(user("1003"))).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM moderation_evidence WHERE report_id IN (?,?)",Integer.class,first,second)).isEqualTo(2);
    }

    @Test
    void additionsAndPartialBatchesRequireRefreshAndDismissalDoesNotNotify() throws Exception {
        long first=report("POST",1), second=reportAs("1001","POST",1,"新增原因");
        mvc.perform(resolve(first,"1003","HIDE_CONTENT","过期选择集")).andExpect(status().isConflict());
        mvc.perform(write(targetPath(first)+"/resolution","1003",Map.of("action","DISMISS","reason","无违规","reportIds",List.of(first,second))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.target.status").value("REJECTED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM system_notification",Integer.class)).isZero();
        long next=report("POST",1);
        mvc.perform(get("/api/v1/moderation/reports").with(user("1003")))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].pendingCount").value(1));
        // A partial replay of the previous two-report batch must not masquerade as success.
        mvc.perform(resolve(first,"1003","DISMISS","无违规")).andExpect(status().isConflict());
        assertThat(state(next)).isEqualTo("OPEN");
    }

    @Test
    void notificationsArePrivateAndReadAcknowledgementsAreIdempotent() throws Exception {
        long report=report("POST",1);
        mvc.perform(resolve(report,"1003","HIDE_CONTENT","核查依据")).andExpect(status().isOk());
        long id=jdbc.queryForObject("SELECT id FROM system_notification WHERE recipient_id=1002",Long.class);
        mvc.perform(get("/api/v1/notifications/unread-count").with(user("1002"))).andExpect(jsonPath("$.unreadCount").value(1));
        mvc.perform(post("/api/v1/notifications/"+id+"/read").with(user("1004")).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/notifications/"+id+"/read").with(user("1002"))).andExpect(status().isForbidden());
        String initial=mvc.perform(post("/api/v1/notifications/"+id+"/read").with(user("1002")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.readAt").isString()).andReturn().getResponse().getContentAsString();
        String again=mvc.perform(post("/api/v1/notifications/"+id+"/read").with(user("1002")).with(csrf()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(initial)).isEqualTo(json.readTree(again));
        mvc.perform(get("/api/v1/notifications/unread-count").with(user("1002"))).andExpect(jsonPath("$.unreadCount").value(0));
        mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/notifications?page=1&page=2").with(user("1002"))).andExpect(status().isBadRequest());
        jdbc.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1002"); sql.clearCache();
        mvc.perform(get("/api/v1/notifications").with(user("1002"))).andExpect(status().isForbidden());
    }

    @Test
    @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void notificationFailureRollsBackAllReportsContentAndAudit() throws Exception {
        long first=report("POST",1), second=reportAs("1001","POST",1,"另一个理由");
        NotificationService notificationSpy=org.springframework.test.util.AopTestUtils.getUltimateTargetObject(notifications);
        doThrow(new IllegalStateException("notification failure")).when(notificationSpy).reportUpheld(anyLong(),anyLong(),anyString(),anyLong(),anyString(),anyString());
        try {
            mvc.perform(write(targetPath(first)+"/resolution","1003",Map.of("action","HIDE_CONTENT","reason","原子性验证","reportIds",List.of(first,second))))
                    .andExpect(status().isInternalServerError());
            assertThat(state(first)).isEqualTo("OPEN"); assertThat(state(second)).isEqualTo("OPEN");
            assertThat(auditCount(first)).isZero();
            assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=1",String.class)).isEqualTo("VISIBLE");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM system_notification",Integer.class)).isZero();
        } finally { reset(notificationSpy); cleanup(first); cleanup(second); }
    }

    long hide(String type, long id) throws Exception {
        return json.readTree(mvc.perform(action(type,id,"HIDE","1003")).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
    MockHttpServletRequestBuilder restore(String type,long id,long audit,String actor) throws Exception {
        return write("/moderation/content-actions",actor,Map.of("targetType",type,"targetId",id,
                "action","RESTORE","reason","复核后恢复展示","expectedHideAuditId",audit));
    }
    MockHttpServletRequestBuilder inspect(String type,long id,String actor) {
        return get("/api/v1/moderation/contents/"+type+"/"+id).with(user(actor));
    }

    @Test
    void directActionsHaveReadableScopedPaginatedHistoryWithoutCreatingReports() throws Exception {
        mvc.perform(action("POST",1,"CLOSE_COMMENTS","1003")).andExpect(status().isCreated());
        hide("POST",1);
        jdbc.update("INSERT INTO audit_event(actor_id,action,target_type,target_id,reason,created_at) VALUES(1003,'HIDE','MESSAGE','1','私信信息不可泄漏',UTC_TIMESTAMP(3)),(1003,'VIEW_REPORT_EVIDENCE','POST','1','读取证据不属于处置',UTC_TIMESTAMP(3))");
        mvc.perform(get("/api/v1/moderation/content-actions?size=1").with(user("1003")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].action").value("HIDE"))
                .andExpect(jsonPath("$.items[0].actorId").value(1003))
                .andExpect(jsonPath("$.items[0].actorName").isString())
                .andExpect(jsonPath("$.items[0].reason").value("核实违反规范"));
        mvc.perform(get("/api/v1/moderation/content-actions?size=1&page=2").with(user("1003")))
                .andExpect(jsonPath("$.items[0].action").value("CLOSE_COMMENTS"));
        mvc.perform(get("/api/v1/moderation/content-actions?targetType=COMMENT&targetId=1").with(user("1003")))
                .andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1002"))).andExpect(jsonPath("$.total").value(0));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM moderation_report",Integer.class)).isZero();
        for(String query:List.of("page=0","size=101","targetType=POST","targetId=1","targetType=MESSAGE&targetId=1",
                "targetType=POST&targetId=x","targetType=POST&targetId=1&targetId=2"))
            mvc.perform(get("/api/v1/moderation/content-actions?"+query).with(user("1003"))).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings={"POST","COMMENT"})
    void restoresHiddenContentAndAppendsHistoryWithoutDeletingOriginalAction(String type) throws Exception {
        long audit=hide(type,1);
        mvc.perform(inspect(type,1,"1003")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content.visibility").value("HIDDEN"))
                .andExpect(jsonPath("$.content.body").isString())
                .andExpect(jsonPath("$.canRestore").value(true)).andExpect(jsonPath("$.restoreAuditId").value(audit));
        mvc.perform(restore(type,1,audit,"1003")).andExpect(status().isCreated()).andExpect(jsonPath("$.action").value("RESTORE"));
        mvc.perform(inspect(type,1,"1003")).andExpect(jsonPath("$.content.visibility").value("VISIBLE"))
                .andExpect(jsonPath("$.canRestore").value(false)).andExpect(jsonPath("$.targetUrl").isString());
        mvc.perform(get("/api/v1/posts/1").with(user("1004"))).andExpect(status().isOk());
        if(type.equals("COMMENT")) mvc.perform(get("/api/v1/posts/1/comments").with(user("1004"))).andExpect(jsonPath("$.total").value(2));
        mvc.perform(get("/api/v1/moderation/content-actions?targetType="+type+"&targetId=1").with(user("1003")))
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].action").value("RESTORE"))
                .andExpect(jsonPath("$.items[1].id").value(audit)).andExpect(jsonPath("$.items[1].reason").value("核实违反规范"));
        mvc.perform(restore(type,1,audit,"1003")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONTENT_STATE_CHANGED"));
    }

    @Test
    void restorationDoesNotRewriteResolutionOrCauseItsReplayToHideAgain() throws Exception {
        long report=report("POST",1);
        mvc.perform(resolve(report,"1003","HIDE_CONTENT","举报核查")).andExpect(status().isOk());
        long audit=jdbc.queryForObject("SELECT resolution_audit_id FROM moderation_report WHERE id=?",Long.class,report);
        mvc.perform(restore("POST",1,audit,"1003")).andExpect(status().isCreated());
        mvc.perform(resolve(report,"1003","HIDE_CONTENT","举报核查")).andExpect(status().isOk());
        assertThat(state(report)).isEqualTo("RESOLVED");
        assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=1",String.class)).isEqualTo("VISIBLE");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM system_notification",Integer.class)).isEqualTo(1);
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1003")))
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[1].action").value("RESOLVE_REPORT_HIDE_CONTENT"));
    }

    @Test
    void restorationCannotResurrectDeletedContentOrExposeAHiddenParentOrDisabledBoard() throws Exception {
        long commentAudit=hide("COMMENT",1), postAudit=hide("POST",1);
        mvc.perform(inspect("COMMENT",1,"1003")).andExpect(jsonPath("$.canRestore").value(false));
        mvc.perform(restore("COMMENT",1,commentAudit,"1003")).andExpect(status().isConflict());
        mvc.perform(restore("POST",1,postAudit,"1003")).andExpect(status().isCreated());
        // Restoring a post does not change comments that were separately hidden.
        assertThat(jdbc.queryForObject("SELECT visibility FROM forum_comment WHERE id=1",String.class)).isEqualTo("HIDDEN");
        jdbc.update("UPDATE forum_board SET enabled=FALSE WHERE id=1"); sql.clearCache();
        mvc.perform(inspect("COMMENT",1,"1003")).andExpect(jsonPath("$.canRestore").value(false));
        mvc.perform(restore("COMMENT",1,commentAudit,"1003")).andExpect(status().isConflict());
        jdbc.update("UPDATE forum_board SET enabled=TRUE WHERE id=1");
        jdbc.update("UPDATE forum_comment SET visibility='DELETED' WHERE id=1"); sql.clearCache();
        mvc.perform(restore("COMMENT",1,commentAudit,"1003")).andExpect(status().isConflict());
        mvc.perform(inspect("COMMENT",1,"1003")).andExpect(jsonPath("$.content.visibility").value("DELETED"));
    }

    @Test
    void staleRestorationCannotOverrideANewerHideAndRequiresItsReasonAndVersion() throws Exception {
        long old=hide("POST",1), current=hide("POST",1);
        mvc.perform(restore("POST",1,old,"1003")).andExpect(status().isConflict());
        mvc.perform(action("POST",1,"RESTORE","1003")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/moderation/content-actions").with(user("1003")).contentType("application/json")
                .content(json.writeValueAsString(Map.of("targetType","POST","targetId",1,"action","RESTORE","reason","无CSRF","expectedHideAuditId",current))))
                .andExpect(status().isForbidden());
        mvc.perform(write("/moderation/content-actions","1003",Map.of("targetType","POST","targetId",1,
                "action","RESTORE","reason","　","expectedHideAuditId",current))).andExpect(status().isBadRequest());
        mvc.perform(restore("POST",1,current,"1003")).andExpect(status().isCreated());
    }

    @Test
    void historyAndHiddenContentCannotBypassCurrentScopeOrAccountAuthorization() throws Exception {
        long audit=hide("POST",1);
        mvc.perform(get("/api/v1/moderation/content-actions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1004"))).andExpect(status().isForbidden());
        for(String actor:List.of("1002","1004")) {
            mvc.perform(inspect("POST",1,actor)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/moderation/content-actions?targetType=POST&targetId=1").with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(restore("POST",1,audit,actor)).andExpect(status().isForbidden());
        }
        jdbc.update("UPDATE forum_post SET board_id=2 WHERE id=1"); sql.clearCache();
        mvc.perform(inspect("POST",1,"1003")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1003"))).andExpect(jsonPath("$.total").value(0));
        mvc.perform(inspect("POST",1,"1002")).andExpect(jsonPath("$.canRestore").value(true));
        jdbc.update("UPDATE app_user SET administrator=TRUE WHERE id=1001"); sql.clearCache();
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1001"))).andExpect(jsonPath("$.total").value(1));
        mvc.perform(restore("POST",1,audit,"1001")).andExpect(status().isCreated());
    }

    @Test
    @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void failedRestorationAuditRollsBackVisibility() throws Exception {
        long id=json.readTree(mvc.perform(write("/posts","1002",Map.of("title","恢复回滚验证","body","临时内容","boardId",1,"campus","JIADING")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        long audit=hide("POST",id);
        doThrow(new IllegalStateException("audit storage failure")).when(audits).insert(any());
        try {
            mvc.perform(restore("POST",id,audit,"1003")).andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=?",String.class,id)).isEqualTo("HIDDEN");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE target_type='POST' AND target_id=?",Integer.class,Long.toString(id))).isEqualTo(1);
        } finally {
            reset(audits);
            jdbc.update("DELETE FROM audit_event WHERE target_type='POST' AND target_id=?",Long.toString(id));
            jdbc.update("DELETE FROM forum_post WHERE id=?",id);
        }
    }

    @Test
    @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void concurrentRestorationsHaveOneWinnerAndOneNewAudit() throws Exception {
        long id=json.readTree(mvc.perform(write("/posts","1002",Map.of("title","并发恢复验证","body","临时内容","boardId",1,"campus","JIADING")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        long audit=hide("POST",id);
        jdbc.update("INSERT INTO user_board_role(user_id,board_id,created_at) VALUES(1002,1,UTC_TIMESTAMP(3))");
        try(var pool=Executors.newFixedThreadPool(2)) {
            var start=new CountDownLatch(1);
            var first=pool.submit(() -> { start.await(); return mvc.perform(restore("POST",id,audit,"1003")).andReturn().getResponse().getStatus(); });
            var second=pool.submit(() -> { start.await(); return mvc.perform(restore("POST",id,audit,"1002")).andReturn().getResponse().getStatus(); });
            start.countDown();
            assertThat(List.of(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_event WHERE target_type='POST' AND target_id=?",Integer.class,Long.toString(id))).isEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT visibility FROM forum_post WHERE id=?",String.class,id)).isEqualTo("VISIBLE");
        } finally {
            jdbc.update("DELETE FROM user_board_role WHERE user_id=1002 AND board_id=1");
            jdbc.update("DELETE FROM audit_event WHERE target_type='POST' AND target_id=?",Long.toString(id));
            jdbc.update("DELETE FROM forum_post WHERE id=?",id);
        }
    }

    long legacyResolution(long reportId, String action, String reason) {
        var row=new AuditMapper.NewAudit(1003,"RESOLVE_REPORT_"+action,"REPORT",Long.toString(reportId),
                reason,java.time.Instant.parse("2026-12-20T00:00:00Z"));
        audits.insert(row);
        return row.id;
    }

    @Test
    void legacyReportAuditsJoinTheSameHistoryAndRestoreFlowWithoutRewritingEvents() throws Exception {
        long postReport=report("POST",1), commentReport=report("COMMENT",1);
        long noActionReport=reportAs("1001","POST",1,"另一个历史举报");
        long postAudit=legacyResolution(postReport,"HIDE_CONTENT","旧版帖子隐藏理由");
        long commentAudit=legacyResolution(commentReport,"HIDE_CONTENT","旧版评论隐藏理由");
        jdbc.update("UPDATE moderation_report SET status='RESOLVED',outcome='HIDE_CONTENT',resolved_by=1003,resolved_at=UTC_TIMESTAMP(3) WHERE id IN (?,?)",postReport,commentReport);
        jdbc.update("UPDATE forum_post SET visibility='HIDDEN' WHERE id=1");
        jdbc.update("UPDATE forum_comment SET visibility='HIDDEN' WHERE id=1");
        // A later, no-action decision must appear as history, but cannot replace the hide version.
        long noAction=legacyResolution(noActionReport,"NO_ACTION","旧版无需处置理由");
        jdbc.update("UPDATE moderation_report SET status='REJECTED',outcome='DISMISS',resolved_by=1003,resolved_at=UTC_TIMESTAMP(3) WHERE id=?",noActionReport);
        hide("POST",2);
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1003")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(4));
        mvc.perform(get("/api/v1/moderation/content-actions?targetType=POST&targetId=1").with(user("1003")))
                .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].id").value(noAction))
                .andExpect(jsonPath("$.items[0].action").value("RESOLVE_REPORT_NO_ACTION"))
                .andExpect(jsonPath("$.items[1].id").value(postAudit)).andExpect(jsonPath("$.items[1].targetType").value("POST"))
                .andExpect(jsonPath("$.items[1].targetId").value(1)).andExpect(jsonPath("$.items[1].reason").value("旧版帖子隐藏理由"));
        mvc.perform(get("/api/v1/moderation/content-actions?targetType=COMMENT&targetId=1").with(user("1003")))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(commentAudit));
        mvc.perform(inspect("POST",1,"1003")).andExpect(jsonPath("$.canRestore").value(true))
                .andExpect(jsonPath("$.restoreAuditId").value(postAudit));
        mvc.perform(inspect("COMMENT",1,"1003")).andExpect(jsonPath("$.canRestore").value(false));
        mvc.perform(restore("POST",1,postAudit,"1003")).andExpect(status().isCreated());
        mvc.perform(inspect("COMMENT",1,"1003")).andExpect(jsonPath("$.canRestore").value(true))
                .andExpect(jsonPath("$.restoreAuditId").value(commentAudit));
        mvc.perform(restore("COMMENT",1,commentAudit,"1003")).andExpect(status().isCreated());
        assertThat(jdbc.queryForMap("SELECT target_type,target_id,reason,actor_id FROM audit_event WHERE id=?",postAudit))
                .containsEntry("target_type","REPORT").containsEntry("target_id",Long.toString(postReport))
                .containsEntry("reason","旧版帖子隐藏理由").containsEntry("actor_id",1003L);
        assertThat(jdbc.queryForObject("SELECT resolution_audit_id FROM moderation_report WHERE id=?",Long.class,postReport)).isNull();
        assertThat(state(postReport)).isEqualTo("RESOLVED");
    }

    @Test
    void aNewVisibilityActionSupersedesLegacyHideAndCannotBeUndoneUsingItsOldId() throws Exception {
        long report=report("POST",1);
        long old=legacyResolution(report,"HIDE_CONTENT","旧隐藏");
        long current=hide("POST",1);
        mvc.perform(inspect("POST",1,"1003")).andExpect(jsonPath("$.restoreAuditId").value(current));
        mvc.perform(restore("POST",1,old,"1003")).andExpect(status().isConflict());
        mvc.perform(restore("POST",1,current,"1003")).andExpect(status().isCreated());
        mvc.perform(inspect("POST",1,"1003")).andExpect(jsonPath("$.canRestore").value(false));
        mvc.perform(restore("POST",1,old,"1003")).andExpect(status().isConflict());
    }

    @Test
    void legacyReferencesKeepPrivateMessagesOutAndFollowCurrentBoardPermissions() throws Exception {
        long publicReport=report("POST",1);
        long publicAudit=legacyResolution(publicReport,"HIDE_CONTENT","旧公开隐藏");
        jdbc.update("UPDATE forum_post SET visibility='HIDDEN' WHERE id=1");
        long conversation=chat.open(1001,1004).id();
        long message=chat.send(1001,conversation,UUID.randomUUID().toString(),"不应泄漏的私信").id();
        long privateReport=json.readTree(mvc.perform(write("/reports","1004",Map.of("targetType","MESSAGE","targetId",message,
                "messageIds",List.of(message),"reason","私信举报"))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        legacyResolution(privateReport,"HIDE_CONTENT","私信处置理由不能泄漏");
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1003")))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(publicAudit));
        jdbc.update("UPDATE app_user SET administrator=TRUE WHERE id=1001"); sql.clearCache();
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1001"))).andExpect(jsonPath("$.total").value(1));
        jdbc.update("UPDATE forum_post SET board_id=2 WHERE id=1"); sql.clearCache();
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1003"))).andExpect(jsonPath("$.total").value(0));
        mvc.perform(inspect("POST",1,"1003")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/moderation/content-actions").with(user("1002"))).andExpect(jsonPath("$.items[0].id").value(publicAudit));
        mvc.perform(inspect("POST",1,"1002")).andExpect(jsonPath("$.restoreAuditId").value(publicAudit));
    }

    void cleanup(long id) {
        Long audit=jdbc.queryForObject("SELECT resolution_audit_id FROM moderation_report WHERE id=?",Long.class,id);
        if (audit!=null) jdbc.update("DELETE FROM system_notification WHERE source_audit_id=?",audit);
        jdbc.update("DELETE FROM moderation_evidence WHERE report_id=?",id);
        jdbc.update("DELETE FROM moderation_report WHERE id=?",id);
        if (audit!=null) jdbc.update("DELETE FROM audit_event WHERE id=?",audit);
    }
}
