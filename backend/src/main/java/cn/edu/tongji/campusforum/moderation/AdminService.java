package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.*;
import cn.edu.tongji.campusforum.forum.api.BoardAdministration;
import cn.edu.tongji.campusforum.forum.api.BoardAdministration.*;
import cn.edu.tongji.campusforum.user.api.AccountAdministration;
import cn.edu.tongji.campusforum.user.api.AccountAdministration.*;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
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
    private final AuditWriter audits;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    public AdminService(AccountAdministration users,AccountPolicy accounts,BoardAdministration boards,AuditWriter audits,JdbcTemplate db,TransactionTemplate tx) {
        this.users=users; this.accounts=accounts; this.boards=boards; this.audits=audits; this.db=db; this.tx=tx;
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
    public UserPage users(long actor,AdminQuery q) { return execute(actor,Set.of(actor),false,() -> users.list(actor,q)); }
    public AdminUser restriction(long actor,long target,RestrictionUpdate input) {
        AdminQuery.id(target); input.validate();
        return execute(actor,Set.copyOf(List.of(actor,target)),true,() -> {
            var result=users.setRestriction(actor,target,input.restricted());
            audits.append(actor,input.restricted()?"RESTRICT_ACCOUNT":"RESTORE_ACCOUNT","USER",Long.toString(target),input.reason());
            return result;
        });
    }
    public AdminUser roles(long actor,long target,RoleUpdate input) {
        AdminQuery.id(target); input.validate();
        return execute(actor,Set.copyOf(List.of(actor,target)),true,() -> {
            var result=users.replaceRoles(actor,target,input);
            audits.append(actor,"REPLACE_ROLES","USER",Long.toString(target),input.reason()); return result;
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
    public AuditPage audit(long actor,AdminQuery q) {
        return execute(actor,Set.of(actor),false,() -> {
            String where=" WHERE 1=1"; var args=new ArrayList<Object>();
            if(q.actorId()!=null) { where+=" AND actor_id=?"; args.add(q.actorId()); }
            if(q.targetType()!=null) { where+=" AND target_type=?"; args.add(q.targetType()); }
            if(q.targetId()!=null) { where+=" AND target_id=?"; args.add(q.targetId()); }
            long total=db.queryForObject("SELECT COUNT(*) FROM audit_event"+where,Long.class,args.toArray());
            args.add(q.size()); args.add(q.offset());
            var items=q.offset()>=total?List.<AuditWriter.Audit>of():db.query("SELECT * FROM audit_event"+where+" ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",(rs,n) ->
                new AuditWriter.Audit(rs.getLong("id"),rs.getLong("actor_id"),rs.getString("action"),rs.getString("target_type"),rs.getString("target_id"),rs.getString("reason"),
                    rs.getObject("created_at",LocalDateTime.class).toInstant(ZoneOffset.UTC),rs.getString("result")),args.toArray());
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
    public record AuditPage(List<AuditWriter.Audit> items,long page,int size,long total) {}
}
