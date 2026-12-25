package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.AdminQuery;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.BoardAdministration;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation=Propagation.MANDATORY)
public class DatabaseBoardAdministration implements BoardAdministration {
    private final JdbcTemplate db;
    private final AccountPolicy accounts;
    private static final RowMapper<BoardAdmin> ROW=(rs,n) -> new BoardAdmin(rs.getLong("id"),rs.getString("code"),rs.getString("name"),rs.getString("description"),rs.getInt("sort_order"),rs.getBoolean("enabled"));
    public DatabaseBoardAdministration(JdbcTemplate db,AccountPolicy accounts) { this.db=db; this.accounts=accounts; }
    @Override public BoardList list(long actorId) {
        accounts.requireAdministrator(actorId);
        return new BoardList(db.query("SELECT * FROM forum_board WHERE deleted_at IS NULL ORDER BY sort_order,id",ROW));
    }
    @Override public BoardAdmin create(long actorId,BoardCreate input) {
        input.validate(); accounts.requireAdministrator(actorId);
        try { db.update("INSERT INTO forum_board(code,name,description,sort_order,enabled) VALUES(?,?,?,?,?)",input.code(),input.name(),input.description(),input.sortOrder(),input.enabled()); }
        catch(DuplicateKeyException duplicate) { throw new BusinessException(409,"BOARD_CODE_CONFLICT","板块代码已存在"); }
        return db.queryForObject("SELECT * FROM forum_board WHERE code=?",ROW,input.code());
    }
    @Override public BoardAdmin update(long actorId,long id,BoardUpdate input) {
        AdminQuery.id(id); input.validate(); accounts.requireAdministrator(actorId);
        if(db.queryForList("SELECT id FROM forum_board WHERE id=? AND deleted_at IS NULL FOR UPDATE",Long.class,id).isEmpty())
            throw new BusinessException(404,"NOT_FOUND","板块不存在");
        db.update("UPDATE forum_board SET name=?,description=?,sort_order=?,enabled=? WHERE id=?",input.name(),input.description(),input.sortOrder(),input.enabled(),id);
        return db.queryForObject("SELECT * FROM forum_board WHERE id=?",ROW,id);
    }
    @Override public boolean delete(long actorId,long id) {
        AdminQuery.id(id); accounts.requireAdministrator(actorId);
        var rows=db.queryForList("SELECT enabled,deleted_at FROM forum_board WHERE id=? FOR UPDATE",id);
        if(rows.isEmpty()) throw new BusinessException(404,"NOT_FOUND","板块不存在");
        var row=rows.getFirst();
        if(row.get("deleted_at")!=null) return false;
        if(Boolean.TRUE.equals(row.get("enabled"))) throw new BusinessException(409,"BOARD_NOT_DISABLED","请先停用板块，再删除");
        db.update("UPDATE forum_board SET deleted_at=UTC_TIMESTAMP(3) WHERE id=?",id);
        return true;
    }
}
