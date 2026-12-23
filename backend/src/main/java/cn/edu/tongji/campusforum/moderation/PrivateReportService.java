package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.*;
import cn.edu.tongji.campusforum.user.api.AccountAdministration;
import cn.edu.tongji.campusforum.notifications.api.SystemNotifications;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
public class PrivateReportService {
    private final AdminService admin; private final AccountAdministration users;
    private final JdbcTemplate db; private final AuditWriter audits;
    private final SystemNotifications notifications; private final ObjectMapper json; private final Clock clock;
    public PrivateReportService(AdminService admin,AccountAdministration users,JdbcTemplate db,AuditWriter audits,
            SystemNotifications notifications,ObjectMapper json,Clock clock) {
        this.admin=admin; this.users=users; this.db=db; this.audits=audits; this.notifications=notifications; this.json=json; this.clock=clock;
    }
    record Row(long id,long authorId,long targetId,String reason,String status,Instant createdAt,Instant resolvedAt,
        String outcome,String resolutionReason,Long assignedAdminId,String assignmentReason,Long resolvedBy,String authorName) {}
    private static Instant instant(java.sql.ResultSet rs,String field) throws java.sql.SQLException {
        var date=rs.getObject(field,LocalDateTime.class); return date==null?null:date.toInstant(ZoneOffset.UTC);
    }
    private static final String SELECT="SELECT r.*,u.display_name AS author_name FROM moderation_report r JOIN app_user u ON u.id=r.target_author_id";
    private static final RowMapper<Row> ROW=(rs,n) -> new Row(rs.getLong("id"),rs.getLong("target_author_id"),rs.getLong("target_id"),rs.getString("reason"),rs.getString("status"),
        instant(rs,"created_at"),instant(rs,"resolved_at"),rs.getString("outcome"),rs.getString("resolution_reason"),rs.getObject("assigned_admin_id",Long.class),
        rs.getString("assignment_reason"),rs.getObject("resolved_by",Long.class),rs.getString("author_name"));
    private Row lock(long id) {
        // Lock only the report here: the caller has already locked all required account rows.
        var ids=db.queryForList("SELECT id FROM moderation_report WHERE id=? AND target_type='MESSAGE' AND status<>'WITHDRAWN' FOR UPDATE",Long.class,id);
        if(ids.isEmpty()) throw missing();
        return db.queryForObject(SELECT+" WHERE r.id=?",ROW,id);
    }
    private Row authorized(long actor,long id) {
        var row=lock(id);
        if(!Objects.equals(row.assignedAdminId(),actor)) throw new BusinessException(403,"REPORT_NOT_ASSIGNED","该举报当前未分派给你");
        return row;
    }
    private static BusinessException missing() { return new BusinessException(404,"NOT_FOUND","举报不存在或已撤回"); }
    private static BusinessException ended() { return new BusinessException(409,"REPORT_ALREADY_RESOLVED","举报状态已变化，请刷新后核查"); }
    private Summary summary(Row r) { return new Summary(r.id(),"MESSAGE",r.targetId(),r.status(),r.createdAt(),r.resolvedAt(),r.outcome(),r.assignedAdminId(),r.authorName()); }
    public Page list(long actor,AdminQuery q) {
        return admin.execute(actor,Set.of(actor),false,() -> {
            String where=" WHERE r.target_type='MESSAGE' AND r.status<>'WITHDRAWN'"; var args=new ArrayList<Object>();
            if(q.status()!=null) { where+=" AND r.status=?"; args.add(q.status()); }
            if("MINE".equals(q.assignment())) { where+=" AND r.assigned_admin_id=?"; args.add(actor); }
            if("UNASSIGNED".equals(q.assignment())) where+=" AND r.assigned_admin_id IS NULL";
            long total=db.queryForObject("SELECT COUNT(*) FROM moderation_report r"+where,Long.class,args.toArray());
            args.add(q.size()); args.add(q.offset());
            var rows=q.offset()>=total?List.<Summary>of():db.query(SELECT+where+" ORDER BY r.created_at,r.id LIMIT ? OFFSET ?",ROW,args.toArray()).stream().map(this::summary).toList();
            return new Page(rows,q.page(),q.size(),total);
        });
    }
    public Summary assign(long actor,long id,Assignment input) {
        AdminQuery.id(id); input.validate();
        var ids=input.adminUserId()==null?Set.of(actor):Set.copyOf(List.of(actor,input.adminUserId()));
        return admin.execute(actor,ids,false,() -> {
            if(input.adminUserId()!=null) {
                var assignee=users.get(input.adminUserId());
                if(!assignee.permissions().administrator() || !"ACTIVE".equals(assignee.status()))
                    throw new BusinessException(400,"INVALID_ASSIGNEE","只能分派给正常管理员");
            }
            var row=lock(id); if(!"OPEN".equals(row.status())) throw ended();
            if(Objects.equals(row.assignedAdminId(),input.adminUserId()) && Objects.equals(row.assignmentReason(),input.reason())) return summary(row);
            db.update("UPDATE moderation_report SET assigned_admin_id=?,assignment_reason=? WHERE id=?",input.adminUserId(),input.reason(),id);
            audits.append(actor,"ASSIGN_MESSAGE_REPORT","REPORT",Long.toString(id),input.adminUserId()==null?"撤销私信举报分派":"私信举报分派至账号 "+input.adminUserId());
            return summary(lock(id));
        });
    }
    public Evidence evidence(long actor,long id) {
        AdminQuery.id(id); return admin.execute(actor,Set.of(actor),false,() -> {
            var row=authorized(actor,id);
            audits.append(actor,"VIEW_REPORT_EVIDENCE","REPORT",Long.toString(id),"处理已分派私信举报");
            return describe(row);
        });
    }
    public Evidence resolve(long actor,long id,Resolution input) {
        AdminQuery.id(id); input.validate();
        // Immutable author identifier is discovered before locks. Guard precedes accounts/report.
        var authors=db.queryForList("SELECT target_author_id FROM moderation_report WHERE id=? AND target_type='MESSAGE'",Long.class,id);
        var ids=authors.isEmpty()?Set.of(actor):Set.copyOf(List.of(actor,authors.getFirst()));
        return admin.execute(actor,ids,true,() -> {
            var row=authorized(actor,id);
            if(!"OPEN".equals(row.status())) {
                if(Objects.equals(row.resolvedBy(),actor) && input.action().equals(row.outcome()) && input.reason().equals(row.resolutionReason())) return describe(row);
                throw ended();
            }
            if(!ids.contains(row.authorId())) throw new IllegalStateException("Report author changed");
            boolean restrict="RESTRICT_ACCOUNT".equals(input.action());
            if(restrict) users.setRestriction(actor,row.authorId(),true);
            // Free-text findings stay inside the assigned evidence response. Global audit has no excerpts.
            var audit=audits.append(actor,"RESOLVE_MESSAGE_REPORT_"+input.action(),"REPORT",Long.toString(id),restrict?"私信举报成立，限制被举报账号":"私信举报已驳回");
            db.update("UPDATE moderation_report SET status=?,outcome=?,resolution_reason=?,resolved_by=?,resolved_at=?,resolution_audit_id=? WHERE id=?",
                    restrict?"RESOLVED":"REJECTED",input.action(),input.reason(),actor,LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC),audit.id(),id);
            if(restrict) notifications.reportUpheld(row.authorId(),audit.id(),"MESSAGE",row.targetId(),"私信举报","违反社区交流规范");
            return describe(lock(id));
        });
    }
    private Evidence describe(Row row) {
        var messages=db.queryForList("SELECT snapshot FROM moderation_evidence WHERE report_id=? ORDER BY source_message_id",String.class,row.id()).stream()
                .map(snapshot -> json.readValue(snapshot,Message.class)).sorted(Comparator.comparingLong(Message::sequence)).toList();
        if(messages.isEmpty()) throw new IllegalStateException("Missing report evidence");
        // Do not use participant-only live chat APIs or append any unselected context.
        var report=new Report(row.id(),"MESSAGE",row.targetId(),row.reason(),row.status(),row.createdAt(),row.resolvedAt(),row.outcome(),row.resolutionReason(),null,
                "选中的"+messages.size()+"条私信",null,row.authorId(),row.authorName());
        return new Evidence(report,row.assignedAdminId(),row.assignmentReason(),messages);
    }
    public record Summary(long id,String targetType,long targetId,String status,Instant createdAt,Instant resolvedAt,String outcome,Long assignedAdminId,String targetAuthorName) {}
    public record Page(List<Summary> items,long page,int size,long total) {}
    public record Message(long id,long conversationId,long senderId,long sequence,String body,Instant createdAt) {}
    public record Evidence(Report report,Long assignedAdminId,String assignmentReason,List<Message> messages) {}
    public record Assignment(@com.fasterxml.jackson.annotation.JsonProperty(required=true) Long adminUserId,String reason) {
        void validate() { ActionReason.validate(reason); if(adminUserId!=null) AdminQuery.id(adminUserId); }
    }
    public record Resolution(String action,String reason) {
        void validate() { ActionReason.validate(reason); if(action==null || !Set.of("RESTRICT_ACCOUNT","DISMISS").contains(action)) throw AdminQuery.invalid(); }
    }
}
