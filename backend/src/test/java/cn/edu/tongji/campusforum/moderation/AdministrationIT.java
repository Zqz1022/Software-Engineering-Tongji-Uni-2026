package cn.edu.tongji.campusforum.moderation;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cn.edu.tongji.campusforum.chat.ChatService;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.notifications.NotificationService;
import cn.edu.tongji.campusforum.user.api.AccountAdministration.RoleUpdate;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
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
class AdministrationIT {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired ChatService chat;
    @Autowired AdminService admin;
    @Autowired PrivateReportService privateReports;
    @Autowired ReportService ownReports;
    @Autowired org.mybatis.spring.SqlSessionTemplate sql;
    @MockitoSpyBean AuditMapper audits;
    @MockitoSpyBean NotificationService notifications;

    MockHttpServletRequestBuilder putAs(String path,String actor,Object input) throws Exception {
        return put("/api/v1"+path).with(user(actor)).with(csrf()).contentType("application/json").content(json.writeValueAsString(input));
    }
    MockHttpServletRequestBuilder postAs(String path,String actor,Object input) throws Exception {
        return post("/api/v1"+path).with(user(actor)).with(csrf()).contentType("application/json").content(json.writeValueAsString(input));
    }
    String path(long id) { return "/moderation/reports/"+id; }
    long report() throws Exception {
        long conversation=chat.open(1001,1004).id();
        long first=chat.send(1001,conversation,UUID.randomUUID().toString(),"被选中的私密正文一").id();
        chat.send(1001,conversation,UUID.randomUUID().toString(),"未选中的无关正文");
        long last=chat.send(1001,conversation,UUID.randomUUID().toString(),"被选中的私密正文二").id();
        return json.readTree(mvc.perform(postAs("/reports","1004",Map.of("targetType","MESSAGE","targetId",first,"messageIds",List.of(first,last),"reason","供管理员核查的举报原因")))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
    MockHttpServletRequestBuilder resolve(long id,String actor,String action) throws Exception {
        return postAs(path(id)+"/resolution",actor,Map.of("action",action,"reason","获授权的私密处置理由"));
    }
    String state(long id) { return db.queryForObject("SELECT status FROM moderation_report WHERE id=?",String.class,id); }
    void cleanup(long id) {
        db.update("DELETE FROM system_notification WHERE source_audit_id IN (SELECT resolution_audit_id FROM moderation_report WHERE id=?)",id);
        db.update("DELETE FROM moderation_evidence WHERE report_id=?",id);
        db.update("DELETE FROM moderation_report WHERE id=?",id);
        db.update("DELETE FROM audit_event WHERE target_type='REPORT' AND target_id=?",Long.toString(id));
        db.update("UPDATE app_user SET status='ACTIVE' WHERE id IN (1001,1005,1006)");
    }

    @Test void ordinaryVipAndModeratorCannotManagePlatform() throws Exception {
        db.update("INSERT INTO membership_entitlement(user_id,expires_at,updated_at) VALUES(1004,'2099-01-01',UTC_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE expires_at='2099-01-01'");
        for(String actor:List.of("1001","1002","1003","1004")) {
            for(String path:List.of("/admin/users","/admin/boards","/admin/audit-events","/admin/message-reports"))
                mvc.perform(get("/api/v1"+path).with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(putAs("/admin/users/1001/restriction",actor,Map.of("restricted",true,"reason","越权"))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/admin/users/1001/restriction").with(user("1005")).contentType("application/json").content("{\"restricted\":true,\"reason\":\"缺少CSRF\"}")).andExpect(status().isForbidden());
    }

    @Test void userSearchIsLiteralAndRoleUpdatesAreLiveAndSeparateFromMembership() throws Exception {
        mvc.perform(get("/api/v1/admin/users?keyword=%25").with(user("1005"))).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mvc.perform(putAs("/admin/users/1004/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(1),"reason","授予课程板块管理")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.permissions.moderatedBoardIds[0]").value(1));
        sql.clearCache();
        mvc.perform(get("/api/v1/moderation/reports").with(user("1004"))).andExpect(status().isOk());
        mvc.perform(putAs("/admin/users/1004/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(),"reason","撤回授权"))).andExpect(status().isOk());
        sql.clearCache();
        mvc.perform(get("/api/v1/moderation/reports").with(user("1004"))).andExpect(status().isForbidden());
        mvc.perform(putAs("/admin/users/1004/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(999999),"reason","不存在的板块"))).andExpect(status().isNotFound());
    }

    @Test void restrictionsBlockOldSessionAndCanBeRestoredWithoutChangingHistory() throws Exception {
        mvc.perform(putAs("/admin/users/1001/restriction","1005",Map.of("restricted",true,"reason","治理验证"))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESTRICTED"));
        sql.clearCache();
        for(String path:List.of("/auth/me","/posts","/chat/conversations"))
            mvc.perform(get("/api/v1"+path).with(user("1001"))).andExpect(status().isForbidden());
        mvc.perform(putAs("/admin/users/1001/restriction","1005",Map.of("restricted",false,"reason","复核后恢复"))).andExpect(status().isOk());
        sql.clearCache();
        mvc.perform(get("/api/v1/posts").with(user("1001"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/audit-events?targetType=USER").with(user("1005"))).andExpect(jsonPath("$.total").value(2));
    }

    @Test void lastAdministratorAndSelfRestrictionAreProtected() throws Exception {
        db.update("UPDATE app_user SET administrator=FALSE WHERE id<>1005"); sql.clearCache();
        mvc.perform(putAs("/admin/users/1005/restriction","1005",Map.of("restricted",true,"reason","限制本人")))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ADMIN_PROTECTED"));
        mvc.perform(putAs("/admin/users/1005/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(),"reason","撤销最后管理员")))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ADMIN_PROTECTED"));
    }

    @Test void peersCannotChangeAdministratorRolesBoardScopesRestrictionsOrVip() throws Exception {
        long auditCount=db.queryForObject("SELECT COUNT(*) FROM audit_event",Long.class);
        for(boolean administrator:List.of(true,false))
            mvc.perform(putAs("/admin/users/1006/roles","1005",Map.of("administrator",administrator,"moderatedBoardIds",List.of(1),"reason","修改其他管理员")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADMIN_PEER_PROTECTED"));
        for(boolean restricted:List.of(true,false))
            mvc.perform(putAs("/admin/users/1006/restriction","1005",Map.of("restricted",restricted,"reason","修改其他管理员状态")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADMIN_PEER_PROTECTED"));
        for(String state:List.of("ACTIVE","RESTRICTED")) {
            db.update("UPDATE app_user SET status=? WHERE id=1006",state); sql.clearCache();
            mvc.perform(put("/api/v1/admin/users/1006/membership").with(user("1005")).with(csrf()).contentType("application/json")
                .content("{\"expectedExpiresAt\":null,\"expiresAt\":\"2090-01-01T00:00:00Z\",\"reason\":\"修改他人期限\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADMIN_PEER_PROTECTED"));
        }
        assertThat(db.queryForObject("SELECT administrator FROM app_user WHERE id=1006",Boolean.class)).isTrue();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_board_role WHERE user_id=1006",Long.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_event",Long.class)).isEqualTo(auditCount);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM membership_entitlement WHERE user_id=1006",Long.class)).isZero();
    }

    @Test void administratorCountsIgnoreSearchAndPaginationAndSelfRevocationImmediatelyRemovesAccess() throws Exception {
        mvc.perform(get("/api/v1/admin/users?keyword=不存在&size=1&page=2").with(user("1005")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0)).andExpect(jsonPath("$.activeAdministratorCount").value(2));
        mvc.perform(putAs("/admin/users/1006/roles","1006",Map.of("administrator",false,"moderatedBoardIds",List.of(1),"reason","主动交接管理员")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.permissions.administrator").value(false)).andExpect(jsonPath("$.permissions.moderatedBoardIds[0]").value(1));
        sql.clearCache();
        mvc.perform(get("/api/v1/admin/users").with(user("1006"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/posts").with(user("1006"))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/users?keyword=不存在&size=1&page=2").with(user("1005")))
            .andExpect(jsonPath("$.activeAdministratorCount").value(1));
        mvc.perform(putAs("/admin/users/1005/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(),"reason","不能留下空缺")))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ADMIN_PROTECTED"));
        // Board-scope changes on one's own account still work while retaining the final admin grant.
        mvc.perform(putAs("/admin/users/1005/roles","1005",Map.of("administrator",true,"moderatedBoardIds",List.of(1),"reason","维护本人板块范围"))).andExpect(status().isOk());
    }

    @Test void aRestrictedPeerDoesNotPermitTheLastActiveAdministratorToResign() throws Exception {
        db.update("UPDATE app_user SET status='RESTRICTED' WHERE id=1006"); sql.clearCache();
        mvc.perform(get("/api/v1/admin/users?keyword=开发管理员一").with(user("1005"))).andExpect(jsonPath("$.activeAdministratorCount").value(1));
        mvc.perform(putAs("/admin/users/1005/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(),"reason","仍是唯一正常管理员")))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ADMIN_PROTECTED"));
    }

    @Test void promotionInvalidatesOldUserEditorsAndPrivateReportsCannotBypassPeerProtection() throws Exception {
        long id=report();
        mvc.perform(putAs("/admin/users/1001/roles","1006",Map.of("administrator",true,"moderatedBoardIds",List.of(),"reason","授权新管理员"))).andExpect(status().isOk());
        sql.clearCache();
        mvc.perform(putAs("/admin/users/1001/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(1),"reason","旧表单")))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADMIN_PEER_PROTECTED"));
        mvc.perform(resolve(id,"1005","RESTRICT_ACCOUNT")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ADMIN_PEER_PROTECTED"));
        assertThat(state(id)).isEqualTo("OPEN");
        assertThat(db.queryForObject("SELECT status FROM app_user WHERE id=1001",String.class)).isEqualTo("ACTIVE");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM system_notification",Integer.class)).isZero();
    }

    @Test void boardCrudPreservesVisibilityAndAuditsAndRejectsDuplicateCode() throws Exception {
        Map<String,Object> input=Map.of("code","us17-board","name","验收板块","description","介绍","sortOrder",0,"enabled",true,"reason","新增板块");
        mvc.perform(postAs("/admin/boards","1005",input)).andExpect(status().isCreated());
        mvc.perform(postAs("/admin/boards","1005",input)).andExpect(status().isConflict());
        db.update("UPDATE forum_post SET visibility='HIDDEN' WHERE id=1");
        mvc.perform(putAs("/admin/boards/1","1005",Map.of("name","课程组队","description","介绍","sortOrder",10,"enabled",false,"reason","停用"))).andExpect(status().isOk());
        sql.clearCache();
        mvc.perform(get("/api/v1/posts/2").with(user("1004"))).andExpect(status().isNotFound());
        mvc.perform(putAs("/admin/boards/1","1005",Map.of("name","课程组队","description","介绍","sortOrder",10,"enabled",true,"reason","重新开放"))).andExpect(status().isOk());
        sql.clearCache();
        mvc.perform(get("/api/v1/posts/1").with(user("1004"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/admin/audit-events?targetType=BOARD").with(user("1005"))).andExpect(jsonPath("$.total").value(3));
    }

    @Test void privateQueueNeverLeaksFreeTextAndEvidenceContainsOnlyPersistedSelection() throws Exception {
        long id=report();
        String queue=mvc.perform(get("/api/v1/admin/message-reports").with(user("1005"))).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
            .andReturn().getResponse().getContentAsString();
        assertThat(queue).doesNotContain("私密正文","举报原因","reporterId","reason");
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1005"))).andExpect(status().isOk());

        String result=mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1005"))).andExpect(status().isOk())
            .andExpect(jsonPath("$.messages.length()").value(2)).andReturn().getResponse().getContentAsString();
        assertThat(result).contains("被选中的私密正文一","被选中的私密正文二").doesNotContain("未选中的无关正文");
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1006"))).andExpect(status().isOk());
        String audit=mvc.perform(get("/api/v1/admin/audit-events").with(user("1006"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(audit).doesNotContain("私密线索","私密正文","举报原因");
    }

    @Test void withdrawalAndRoleRevocationRemoveEvidenceAccess() throws Exception {
        long id=report();
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1005"))).andExpect(status().isOk());
        mvc.perform(putAs("/admin/users/1006/roles","1006",Map.of("administrator",false,"moderatedBoardIds",List.of(),"reason","撤销管理员"))).andExpect(status().isOk());
        sql.clearCache();
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1006"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/reports/"+id+"/withdrawal").with(user("1004")).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/message-reports").with(user("1005"))).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1005"))).andExpect(status().isNotFound());
        mvc.perform(resolve(id,"1005","DISMISS")).andExpect(status().isNotFound());
    }

    @Test void privateResolutionIsAtomicIdempotentAndDoesNotLeakInNotificationsOrAudit() throws Exception {
        long id=report();
        mvc.perform(resolve(id,"1005","RESTRICT_ACCOUNT")).andExpect(status().isOk()).andExpect(jsonPath("$.report.status").value("RESOLVED"));
        mvc.perform(resolve(id,"1005","RESTRICT_ACCOUNT")).andExpect(status().isOk());
        mvc.perform(resolve(id,"1005","DISMISS")).andExpect(status().isConflict());
        assertThat(db.queryForObject("SELECT status FROM app_user WHERE id=1001",String.class)).isEqualTo("RESTRICTED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM system_notification",Integer.class)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT content FROM system_notification",String.class)).doesNotContain("私密处置理由","举报原因","正文");
        String audit=mvc.perform(get("/api/v1/admin/audit-events").with(user("1006"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(audit).doesNotContain("私密处置理由");
        mvc.perform(delete("/api/v1/reports/"+id).with(user("1004")).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1005"))).andExpect(status().isOk());
        mvc.perform(putAs("/admin/users/1001/restriction","1005",Map.of("restricted",false,"reason","复核恢复"))).andExpect(status().isOk());
        mvc.perform(resolve(id,"1005","RESTRICT_ACCOUNT")).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT status FROM app_user WHERE id=1001",String.class)).isEqualTo("ACTIVE");
    }

    @Test void privateDismissalDoesNotRestrictOrNotifyAndInvalidActionsAreRejected() throws Exception {
        long id=report();
        for(String action:List.of("NO_ACTION","HIDE_CONTENT","RESTORE")) mvc.perform(resolve(id,"1005",action)).andExpect(status().isBadRequest());
        mvc.perform(resolve(id,"1005","DISMISS")).andExpect(status().isOk()).andExpect(jsonPath("$.report.status").value("REJECTED"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM system_notification",Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT status FROM app_user WHERE id=1001",String.class)).isEqualTo("ACTIVE");
    }

    @Test void validatesPaginationTypesAndRejectsRemovedAssignmentFilter() throws Exception {
        long id=report();
        for(String query:List.of("page=0","page=1&page=2","size=101","status=WITHDRAWN","assignment=BAD"))
            mvc.perform(get("/api/v1/admin/message-reports?"+query).with(user("1005"))).andExpect(status().isBadRequest());
        mvc.perform(putAs("/admin/users/1004/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(1,1),"reason","重复板块"))).andExpect(status().isBadRequest());
        mvc.perform(putAs("/admin/users/1004/restriction","1005",Map.of("restricted","true","reason","错误类型"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/users?page=9007199254740991").with(user("1005"))).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test void legacyAssignmentsDoNotLimitAdminsAndNonAdminsCannotReadOrResolve() throws Exception {
        long id=report();
        db.update("UPDATE moderation_report SET assigned_admin_id=1006,assignment_reason='旧分派' WHERE id=?",id);
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1005")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.assignedAdminId").doesNotExist())
            .andExpect(jsonPath("$.assignmentReason").doesNotExist());
        for(String actor:List.of("1001","1002","1003","1004")) {
            mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(resolve(id,actor,"DISMISS")).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1"+path(id)+"/resolution").with(user("1005")).contentType("application/json")
            .content("{\"action\":\"DISMISS\",\"reason\":\"无CSRF\"}")).andExpect(status().isForbidden());
        mvc.perform(resolve(id,"1005","DISMISS")).andExpect(status().isOk());
        mvc.perform(resolve(id,"1006","DISMISS")).andExpect(status().isConflict());
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1006"))).andExpect(status().isOk());
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void twoAdministratorsResolveDirectlyWithExactlyOneWinner() throws Exception {
        long id=report(); var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var results=new ArrayList<Future<Boolean>>();
            for(long actor:List.of(1005L,1006L)) results.add(pool.submit(() -> {
                gate.await();
                try { privateReports.resolve(actor,id,new PrivateReportService.Resolution("DISMISS","并发核查")); return true; }
                catch(BusinessException failure) { assertThat(failure.code()).isEqualTo("REPORT_ALREADY_RESOLVED"); return false; }
            }));
            gate.countDown();
            assertThat(List.of(results.get(0).get(15,TimeUnit.SECONDS),results.get(1).get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_event WHERE target_type='REPORT' AND target_id=? AND action='RESOLVE_MESSAGE_REPORT_DISMISS'",Integer.class,Long.toString(id))).isEqualTo(1);
        } finally { cleanup(id); }
    }

    @Test void deletedBoardLeavesHistoryAndAuditButCannotBeListedEnabledOrAssignedAgain() throws Exception {
        var request=delete("/api/v1/admin/boards/1").with(user("1005")).with(csrf()).contentType("application/json").content("{\"reason\":\"合并板块\"}");
        mvc.perform(request).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BOARD_NOT_DISABLED"));
        db.update("UPDATE forum_board SET enabled=FALSE WHERE id=1");
        int posts=db.queryForObject("SELECT COUNT(*) FROM forum_post WHERE board_id=1",Integer.class);
        mvc.perform(delete("/api/v1/admin/boards/1").with(user("1003")).with(csrf()).contentType("application/json").content("{\"reason\":\"越权\"}")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/admin/boards/1").with(user("1005")).contentType("application/json").content("{\"reason\":\"无CSRF\"}")).andExpect(status().isForbidden());
        mvc.perform(request).andExpect(status().isNoContent());
        mvc.perform(request).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/admin/boards").with(user("1005"))).andExpect(jsonPath("$.items[?(@.id == 1)]").isEmpty());
        mvc.perform(putAs("/admin/boards/1","1005",Map.of("name","重新启用","description","", "sortOrder",1,"enabled",true,"reason","不能恢复"))).andExpect(status().isNotFound());
        mvc.perform(putAs("/admin/users/1004/roles","1005",Map.of("administrator",false,"moderatedBoardIds",List.of(1),"reason","不能重新授权"))).andExpect(status().isNotFound());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM forum_post WHERE board_id=1",Integer.class)).isEqualTo(posts);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_board_role WHERE board_id=1",Integer.class)).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_event WHERE action='DELETE_BOARD' AND target_id='1'",Integer.class)).isEqualTo(1);
        sql.clearCache();
        mvc.perform(get("/api/v1/posts/2").with(user("1004"))).andExpect(status().isNotFound());
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void boardDeletionRollsBackWhenAuditFails() throws Exception {
        db.update("UPDATE forum_board SET enabled=FALSE WHERE id=1");
        int roles=db.queryForObject("SELECT COUNT(*) FROM user_board_role WHERE board_id=1",Integer.class);
        doThrow(new IllegalStateException("audit failure")).when(audits).insert(any());
        try {
            mvc.perform(delete("/api/v1/admin/boards/1").with(user("1005")).with(csrf()).contentType("application/json").content("{\"reason\":\"回滚验证\"}"))
                .andExpect(status().isInternalServerError());
            assertThat(db.queryForObject("SELECT deleted_at FROM forum_board WHERE id=1",java.sql.Timestamp.class)).isNull();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM user_board_role WHERE board_id=1",Integer.class)).isEqualTo(roles);
        } finally { reset(audits); db.update("UPDATE forum_board SET enabled=TRUE WHERE id=1"); }
    }

    @Test void auditFiltersCombineRoleLiteralNameActualObjectAndReportRelation() throws Exception {
        long id=report();
        mvc.perform(get("/api/v1"+path(id)+"/evidence").with(user("1005"))).andExpect(status().isOk());
        String insert="INSERT INTO audit_event(actor_id,action,target_type,target_id,reason,created_at) VALUES(?,?,?,?,?,UTC_TIMESTAMP(3))";
        db.update(insert,1003,"HIDE","POST","1","直接隐藏");
        db.update(insert,1003,"RESOLVE_REPORT_DISMISS","POST","1","驳回公开举报");
        db.update(insert,1005,"UPDATE_BOARD","BOARD","1","更新板块");
        db.update("UPDATE app_user SET display_name='管理员%昵称' WHERE id=1005");
        mvc.perform(get("/api/v1/admin/audit-events").queryParam("actorRole","ADMINISTRATOR").queryParam("actorName","%").queryParam("targetType","MESSAGE").queryParam("reportRelated","true").with(user("1005")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.items[0].actorName").value("管理员%昵称"))
            .andExpect(jsonPath("$.items[0].objectType").value("MESSAGE"))
            .andExpect(jsonPath("$.items[0].targetType").value("REPORT"))
            .andExpect(jsonPath("$.items[0].reportRelated").value(true));
        for(boolean related:List.of(true,false))
            mvc.perform(get("/api/v1/admin/audit-events?actorRole=MODERATOR&targetType=POST&reportRelated="+related).with(user("1005")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].actorRole").value("MODERATOR"));
        mvc.perform(get("/api/v1/admin/audit-events?targetType=BOARD&reportRelated=false").with(user("1005"))).andExpect(jsonPath("$.total").value(1));
        for(String query:List.of("actorId=1005","targetId=1","targetType=REPORT","reportRelated=yes","actorRole=USER","actorName=x&actorName=y"))
            mvc.perform(get("/api/v1/admin/audit-events?"+query).with(user("1005"))).andExpect(status().isBadRequest());
        db.update("DELETE FROM user_board_role WHERE user_id=1003");
        mvc.perform(get("/api/v1/admin/audit-events?targetType=POST").with(user("1005")))
            .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items[0].actorRole").value("NONE"));
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void withdrawalAndResolutionRaceHasExactlyOneEnding() throws Exception {
        long id=report();
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var withdraw=pool.submit(() -> { gate.await(); try { ownReports.withdraw(1004,id); return true; }
                catch(BusinessException failure) { assertThat(failure.code()).isEqualTo("REPORT_ALREADY_RESOLVED"); return false; } });
            var resolve=pool.submit(() -> { gate.await(); try { privateReports.resolve(1005,id,new PrivateReportService.Resolution("DISMISS","并发核查")); return true; }
                catch(BusinessException failure) { assertThat(failure.status()).isEqualTo(404); return false; } });
            gate.countDown();
            assertThat(List.of(withdraw.get(15,TimeUnit.SECONDS),resolve.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
            assertThat(state(id)).isIn("WITHDRAWN","REJECTED");
        } finally { cleanup(id); }
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void auditFailureRollsBackAccountRestriction() throws Exception {
        doThrow(new IllegalStateException("test failure")).when(audits).insert(any());
        try {
            mvc.perform(putAs("/admin/users/1001/restriction","1005",Map.of("restricted",true,"reason","回滚验证"))).andExpect(status().isInternalServerError());
            assertThat(db.queryForObject("SELECT status FROM app_user WHERE id=1001",String.class)).isEqualTo("ACTIVE");
        } finally { reset(audits); }
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void privateNotificationFailureRollsBackRestrictionAndReport() throws Exception {
        long id=report();
        NotificationService spy=org.springframework.test.util.AopTestUtils.getUltimateTargetObject(notifications);
        doThrow(new IllegalStateException("test failure")).when(spy).reportUpheld(anyLong(),anyLong(),anyString(),anyLong(),anyString(),anyString());
        try {
            mvc.perform(resolve(id,"1005","RESTRICT_ACCOUNT")).andExpect(status().isInternalServerError());
            assertThat(state(id)).isEqualTo("OPEN");
            assertThat(db.queryForObject("SELECT status FROM app_user WHERE id=1001",String.class)).isEqualTo("ACTIVE");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM audit_event WHERE action='RESOLVE_MESSAGE_REPORT_RESTRICT_ACCOUNT' AND target_id=?",Integer.class,Long.toString(id))).isZero();
        } finally { reset(spy); cleanup(id); }
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void concurrentRemovalRetainsOneActiveAdministrator() throws Exception {
        var original=db.queryForList("SELECT id FROM app_user WHERE administrator=TRUE",Long.class);
        db.update("UPDATE app_user SET administrator=FALSE WHERE id NOT IN (1005,1006)");
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(2)) {
            List<Future<Boolean>> tasks=new ArrayList<>();
            for(long id:List.of(1005L,1006L)) tasks.add(pool.submit(() -> {
                gate.await(); try { admin.roles(id,id,new RoleUpdate(false,List.of(),"并发撤销验证")); return true; }
                catch(BusinessException failure) { assertThat(failure.code()).isEqualTo("LAST_ADMIN_PROTECTED"); return false; }
            }));
            gate.countDown();
            assertThat(List.of(tasks.get(0).get(15,TimeUnit.SECONDS),tasks.get(1).get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM app_user WHERE administrator=TRUE AND status='ACTIVE'",Long.class)).isEqualTo(1);
        } finally {
            for(long id:original) db.update("UPDATE app_user SET administrator=TRUE WHERE id=?",id);
            db.update("DELETE FROM audit_event WHERE action='REPLACE_ROLES' AND reason='并发撤销验证'");
        }
    }

    @Test void bootstrapRejectsExistingAdminAndUnverifiedAccounts() {
        assertThatThrownBy(() -> admin.initialize(1001,"运维人员验证")).isInstanceOf(BusinessException.class);
        db.update("UPDATE app_user SET administrator=FALSE"); sql.clearCache();
        assertThatThrownBy(() -> admin.initialize(1001,"运维人员验证")).isInstanceOf(BusinessException.class);
    }
}
