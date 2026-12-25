package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.AdminQuery;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.*;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation=Propagation.MANDATORY)
public class DatabaseAccountAdministration implements AccountAdministration {
    private final JdbcTemplate db;
    private final ApplicationEventPublisher events;
    private final AccountPolicy accounts;
    public DatabaseAccountAdministration(JdbcTemplate db,ApplicationEventPublisher events,AccountPolicy accounts) { this.db=db; this.events=events; this.accounts=accounts; }
    @Override public void lockAdministration() { db.queryForObject("SELECT id FROM administration_guard WHERE id=1 FOR UPDATE",Integer.class); }
    @Override public AdminUser get(long id) {
        AdminQuery.id(id);
        var rows=db.query("SELECT id,display_name,status,administrator FROM app_user WHERE id=?",(rs,n) ->
                new AdminUser(rs.getLong("id"),rs.getString("display_name"),rs.getString("status"),
                    new PermissionSet(rs.getBoolean("administrator"),db.queryForList("SELECT board_id FROM user_board_role WHERE user_id=? ORDER BY board_id",Long.class,id))),id);
        if(rows.isEmpty()) throw new BusinessException(404,"NOT_FOUND","账号不存在");
        return rows.getFirst();
    }
    private void requireAdmin(long id) {
        var actor=get(id);
        if(!"ACTIVE".equals(actor.status()) || !actor.permissions().administrator()) throw new BusinessException(403,"FORBIDDEN","需要管理员权限");
    }
    @Override public UserPage list(long actorId,AdminQuery query) {
        requireAdmin(actorId);
        String keyword=query.keyword()==null?"":query.keyword();
        long total=db.queryForObject("SELECT COUNT(*) FROM app_user WHERE LOCATE(?,display_name)>0",Long.class,keyword);
        var ids=query.offset()>=total?List.<Long>of():db.queryForList("SELECT id FROM app_user WHERE LOCATE(?,display_name)>0 ORDER BY id LIMIT ? OFFSET ?",Long.class,keyword,query.size(),query.offset());
        long activeAdministrators=db.queryForObject("SELECT COUNT(*) FROM app_user WHERE administrator=TRUE AND status='ACTIVE'",Long.class);
        return new UserPage(ids.stream().map(this::get).toList(),query.page(),query.size(),total,activeAdministrators);
    }
    private void protect(AdminUser target) {
        if(target.permissions().administrator() && "ACTIVE".equals(target.status())
                && db.queryForObject("SELECT COUNT(*) FROM app_user WHERE administrator=TRUE AND status='ACTIVE'",Long.class)<=1) throw protectedAdmin();
    }
    private BusinessException protectedAdmin() { return new BusinessException(409,"LAST_ADMIN_PROTECTED","不能限制本人或移除最后一名正常管理员"); }
    @Override public AdminUser setRestriction(long actorId,long targetId,boolean restricted) {
        accounts.requireManageableAccount(actorId,targetId);
        var target=get(targetId);
        if(restricted) { if(actorId==targetId) throw protectedAdmin(); protect(target); }
        db.update("UPDATE app_user SET status=? WHERE id=?",restricted?"RESTRICTED":"ACTIVE",targetId);
        if(restricted) events.publishEvent(new AccountRestricted(targetId));
        return get(targetId);
    }
    @Override public AdminUser replaceRoles(long actorId,long targetId,RoleUpdate input) {
        input.validate(); accounts.requireManageableAccount(actorId,targetId); var target=get(targetId);
        if(!input.administrator()) protect(target);
        // Board identifiers are immutable; lock sorted rows before updating scope.
        for(long id:input.moderatedBoardIds().stream().sorted().toList()) {
            if(db.queryForList("SELECT id FROM forum_board WHERE id=? AND deleted_at IS NULL FOR UPDATE",Long.class,id).isEmpty())
                throw new BusinessException(404,"NOT_FOUND","指定板块不存在");
        }
        db.update("UPDATE app_user SET administrator=? WHERE id=?",input.administrator(),targetId);
        db.update("DELETE FROM user_board_role WHERE user_id=?",targetId);
        for(long id:input.moderatedBoardIds().stream().sorted().toList())
            db.update("INSERT INTO user_board_role(user_id,board_id,created_at) VALUES(?,?,UTC_TIMESTAMP(3))",targetId,id);
        return get(targetId);
    }
    // Called under the shared administration guard and board lock in the deletion transaction.
    @Override public void removeBoardScope(long actorId,long boardId) {
        AdminQuery.id(boardId); requireAdmin(actorId);
        db.update("DELETE FROM user_board_role WHERE board_id=?",boardId);
    }
    @Override public void initialize(long userId) {
        var target=get(userId);
        if(!"ACTIVE".equals(target.status()) || db.queryForObject("SELECT COUNT(*) FROM app_user WHERE administrator=TRUE AND status='ACTIVE'",Long.class)>0)
            throw new BusinessException(409,"ADMIN_BOOTSTRAP_UNAVAILABLE","已有正常管理员，或目标账号不可用");
        boolean identityTable=db.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='external_identity'",Integer.class)>0;
        if(!identityTable || db.queryForObject("SELECT COUNT(*) FROM external_identity WHERE user_id=?",Long.class,userId)!=1)
            throw new BusinessException(409,"ADMIN_BOOTSTRAP_UNAVAILABLE","首次管理员必须是已通过真实渠道创建的账号");
        db.update("UPDATE app_user SET administrator=TRUE WHERE id=?",userId);
    }
}
