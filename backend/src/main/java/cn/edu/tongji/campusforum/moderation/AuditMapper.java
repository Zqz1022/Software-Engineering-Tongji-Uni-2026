package cn.edu.tongji.campusforum.moderation;

import java.time.Instant;
import org.apache.ibatis.annotations.*;

@Mapper
interface AuditMapper {
    @Insert("""
            INSERT INTO audit_event(actor_id,action,target_type,target_id,reason,created_at)
            VALUES(#{actorId},#{action},#{targetType},#{targetId},#{reason},#{now})
            """)
    @Options(useGeneratedKeys=true, keyProperty="id")
    void insert(NewAudit row);
    final class NewAudit {
        long id;
        final long actorId;
        final String action, targetType, targetId, reason;
        final Instant now;
        NewAudit(long actorId, String action, String targetType, String targetId, String reason, Instant now) {
            this.actorId=actorId; this.action=action; this.targetType=targetType;
            this.targetId=targetId; this.reason=reason; this.now=now;
        }
    }
}
