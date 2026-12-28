package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.*;
import cn.edu.tongji.campusforum.forum.api.BoardAdministration;
import cn.edu.tongji.campusforum.forum.api.BoardAdministration.*;
import cn.edu.tongji.campusforum.user.api.AccountAdministration;
import cn.edu.tongji.campusforum.user.api.AccountAdministration.*;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.membership.api.MembershipAdministration;
import cn.edu.tongji.campusforum.membership.api.MembershipAdministration.ExpiryUpdate;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.membership.api.MembershipOperations;
import cn.edu.tongji.campusforum.membership.api.MembershipOperations.*;
import cn.edu.tongji.campusforum.membership.api.MembershipView;
import cn.edu.tongji.campusforum.user.api.PermissionSet;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AdminService {
    private final AccountAdministration users;
    private final AccountPolicy accounts;
    private final BoardAdministration boards;
    private final MembershipAdministration membershipAdmin;
    private final MembershipReader memberships;
    private final MembershipOperations membershipOperations;
    private final Clock clock;
    private final AuditWriter audits;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    public AdminService(AccountAdministration users,AccountPolicy accounts,BoardAdministration boards,AuditWriter audits,JdbcTemplate db,TransactionTemplate tx,MembershipAdministration membershipAdmin,MembershipReader memberships,Clock clock,MembershipOperations membershipOperations) {
        this.users=users; this.accounts=accounts; this.boards=boards; this.audits=audits; this.db=db; this.tx=tx; this.membershipAdmin=membershipAdmin; this.memberships=memberships; this.clock=clock; this.membershipOperations=membershipOperations;
    }
    <T> T execute(long actor,Set<Long> ids,boolean guard,Supplier<T> task) {
        for(int attempt=0;;attempt++) {
            try { return tx.execute(status -> {
                if(guard) users.lockAdministration();
                accounts.lockUsers(ids); accounts.requireAdministrator(actor);
                return task.get();
            }); } catch(TransientDataAccessException failure) { if(attempt==2) throw failure; }
        }
    }
    public ManagedUserPage users(long actor,AdminQuery q) {
        return execute(actor,Set.of(actor),false,() -> {
            var page=users.list(actor,q);
            var ids=new HashSet<Long>();
            page.items().forEach(user -> ids.add(user.id()));
            var views=memberships.getBatch(ids,clock.instant());
            return new ManagedUserPage(page.items().stream().map(user -> managed(user,views.get(user.id()))).toList(),page.page(),page.size(),page.total(),page.activeAdministratorCount());
        });
    }
    private ManagedUser managed(AdminUser user,MembershipView membership) {
        return new ManagedUser(user.id(),user.displayName(),user.status(),user.permissions(),membership);
    }
    private ManagedUser managed(AdminUser user) { return managed(user,memberships.get(user.id(),clock.instant())); }
    public MembershipView membership(long actor,long target,ExpiryUpdate input) {
        AdminQuery.id(target); input.validate();
        return execute(actor,Set.copyOf(List.of(actor,target)),false,() -> {
            var change=membershipAdmin.adjustExpiry(actor,target,input);
            if(change.changed()) audits.appendMembership(actor,target,input.reason(),change.previousExpiresAt(),change.newExpiresAt());
            return change.membership();
        });
    }
    public PlanList plans(long actor) {
        return execute(actor,Set.of(actor),false,() -> membershipOperations.plans(actor));
    }
    public Plan createPlan(long actor,PlanInput input) {
        input.validate();
        return execute(actor,Set.of(actor),false,() -> {
            var plan=membershipOperations.createPlan(actor,input);
            audits.append(actor,"CREATE_MEMBERSHIP_PLAN","PLAN",Long.toString(plan.id()),input.reason());
            return plan;
        });
    }
    public Plan updatePlan(long actor,long id,PlanInput input) {
        AdminQuery.id(id); input.validate();
        return execute(actor,Set.of(actor),false,() -> {
            var plan=membershipOperations.updatePlan(actor,id,input);
            audits.append(actor,"UPDATE_MEMBERSHIP_PLAN","PLAN",Long.toString(id),input.reason());
            return plan;
        });
    }
    public void deletePlan(long actor,long id,PlanDelete input) {
        AdminQuery.id(id); input.validate();
        execute(actor,Set.of(actor),false,() -> {
            if(membershipOperations.deletePlan(actor,id))
                audits.append(actor,"DELETE_MEMBERSHIP_PLAN","PLAN",Long.toString(id),input.reason());
            return null;
        });
    }
    public OrderPage orders(long actor,OrderQuery query) {
        return execute(actor,Set.of(actor),false,() -> membershipOperations.orders(actor,query));
    }
    public ManagedUser restriction(long actor,long target,RestrictionUpdate input) {
        AdminQuery.id(target); input.validate();
        return execute(actor,Set.copyOf(List.of(actor,target)),true,() -> {
            var result=users.setRestriction(actor,target,input.restricted());
            audits.append(actor,input.restricted()?"RESTRICT_ACCOUNT":"RESTORE_ACCOUNT","USER",Long.toString(target),input.reason());
            return managed(result);
        });
    }
    public ManagedUser roles(long actor,long target,RoleUpdate input) {
        AdminQuery.id(target); input.validate();
        return execute(actor,Set.copyOf(List.of(actor,target)),true,() -> {
            var result=users.replaceRoles(actor,target,input);
            audits.append(actor,"REPLACE_ROLES","USER",Long.toString(target),input.reason()); return managed(result);
        });
    }
    public BoardList boards(long actor) { return execute(actor,Set.of(actor),false,() -> boards.list(actor)); }
    public BoardAdmin createBoard(long actor,BoardCreate input) {
        input.validate(); return execute(actor,Set.of(actor),false,() -> {
            var board=boards.create(actor,input); audits.append(actor,"CREATE_BOARD","BOARD",Long.toString(board.id()),input.reason()); return board;
        });
    }
    public BoardAdmin updateBoard(long actor,long id,BoardUpdate input) {
        input.validate(); return execute(actor,Set.of(actor),false,() -> {
            var board=boards.update(actor,id,input); audits.append(actor,"UPDATE_BOARD","BOARD",Long.toString(id),input.reason()); return board;
        });
    }
    public void deleteBoard(long actor,long id,BoardDelete input) {
        AdminQuery.id(id); input.validate();
        execute(actor,Set.of(actor),true,() -> {
            if(boards.delete(actor,id)) {
                users.removeBoardScope(actor,id);
                audits.append(actor,"DELETE_BOARD","BOARD",Long.toString(id),input.reason());
            }
            return null;
        });
    }
    // Roles and names describe the operator's current account, including former managers in ALL.
    private static final String AUDIT_ROLE="CASE WHEN actor.administrator=TRUE THEN 'ADMINISTRATOR' WHEN EXISTS (SELECT 1 FROM user_board_role role WHERE role.user_id=actor.id) THEN 'MODERATOR' ELSE 'NONE' END";
    private static final String AUDIT_OBJECT="CASE WHEN a.target_type='REPORT' THEN r.target_type ELSE a.target_type END";
    private static final String AUDIT_RELATED="(a.target_type='REPORT' OR a.action='VIEW_REPORT_EVIDENCE' OR LEFT(a.action,15)='RESOLVE_REPORT_')";
    private static final String AUDIT_FROM=" FROM audit_event a JOIN app_user actor ON actor.id=a.actor_id LEFT JOIN moderation_report r ON a.target_type='REPORT' AND a.target_id=CAST(r.id AS CHAR)";
    public AuditPage audit(long actor,AdminQuery q) {
        return execute(actor,Set.of(actor),false,() -> {
            String where=" WHERE 1=1"; var args=new ArrayList<Object>();
            if(q.actorRole()!=null) { where+=" AND "+AUDIT_ROLE+"=?"; args.add(q.actorRole()); }
            if(q.actorName()!=null) { where+=" AND LOCATE(?,actor.display_name)>0"; args.add(q.actorName()); }
            if(q.targetType()!=null) { where+=" AND "+AUDIT_OBJECT+"=?"; args.add(q.targetType()); }
            if(q.reportRelated()!=null) { where+=" AND "+AUDIT_RELATED+"=?"; args.add(Boolean.parseBoolean(q.reportRelated())); }
            long total=db.queryForObject("SELECT COUNT(*)"+AUDIT_FROM+where,Long.class,args.toArray());
            args.add(q.size()); args.add(q.offset());
            var items=q.offset()>=total?List.<AuditEntry>of():db.query("SELECT a.*,actor.display_name AS actor_name,"+AUDIT_ROLE+" AS actor_role,"+AUDIT_OBJECT+" AS object_type,"+AUDIT_RELATED+" AS report_related"+AUDIT_FROM+where+" ORDER BY a.created_at DESC,a.id DESC LIMIT ? OFFSET ?",(rs,n) ->
                new AuditEntry(rs.getLong("id"),rs.getLong("actor_id"),rs.getString("actor_name"),rs.getString("actor_role"),rs.getString("action"),rs.getString("target_type"),rs.getString("target_id"),rs.getString("object_type"),rs.getBoolean("report_related"),rs.getString("reason"),
                    rs.getObject("created_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getString("result"),instant(rs,"previous_expires_at"),instant(rs,"new_expires_at")),args.toArray());
            return new AuditPage(items,q.page(),q.size(),total);
        });
    }
    public void initialize(long userId,String operator) {
        AdminQuery.id(userId); ActionReason.validate(operator);
        tx.executeWithoutResult(status -> {
            users.lockAdministration(); accounts.lockUsers(Set.of(userId)); users.initialize(userId);
            audits.append(userId,"INITIALIZE_ADMINISTRATOR","USER",Long.toString(userId),operator);
        });
    }
    private static Instant instant(java.sql.ResultSet rs,String column) throws java.sql.SQLException {
        var value=rs.getObject(column,LocalDateTime.class);
        return value==null?null:value.toInstant(ZoneOffset.UTC);
    }
    public record ManagedUser(long id,String displayName,String status,PermissionSet permissions,MembershipView membership) {}
    public record ManagedUserPage(List<ManagedUser> items,long page,int size,long total,long activeAdministratorCount) {}
    public record AuditEntry(long id,long actorId,String actorName,String actorRole,String action,String targetType,String targetId,
            String objectType,boolean reportRelated,String reason,Instant createdAt,String result,Instant previousExpiresAt,Instant newExpiresAt) {}
    public record AuditPage(List<AuditEntry> items,long page,int size,long total) {}
}
