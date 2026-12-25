package cn.edu.tongji.campusforum.moderation;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface AuditMapper {
    // The first US-16 version audited REPORT/reportId. Resolve that immutable reference
    // for reads only; never rewrite the original event or expose private-message reports.
    String ACTIVITY_FROM = """
            FROM audit_event a
            LEFT JOIN moderation_report legacy ON a.target_type='REPORT' AND a.target_id=CAST(legacy.id AS CHAR)
            LEFT JOIN forum_comment c ON
                (a.target_type='COMMENT' AND a.target_id=CAST(c.id AS CHAR))
                OR (legacy.target_type='COMMENT' AND legacy.target_id=c.id)
            JOIN forum_post p ON
                (a.target_type='POST' AND a.target_id=CAST(p.id AS CHAR))
                OR (legacy.target_type='POST' AND legacy.target_id=p.id)
                OR c.post_id=p.id
            JOIN forum_board b ON b.id=p.board_id
            JOIN app_user actor ON actor.id=a.actor_id
            JOIN app_user author ON author.id=COALESCE(c.author_id,p.author_id)
            WHERE a.action IN ('HIDE','RESTORE','CLOSE_COMMENTS','OPEN_COMMENTS',
                'RESOLVE_REPORT_HIDE_CONTENT','RESOLVE_REPORT_DISMISS','RESOLVE_REPORT_NO_ACTION')
            AND (#{administrator}=TRUE OR EXISTS (SELECT 1 FROM user_board_role r WHERE r.user_id=#{actorId} AND r.board_id=p.board_id))
            <if test="query.targetType != null">
                AND ((#{query.targetType}='POST' AND c.id IS NULL) OR (#{query.targetType}='COMMENT' AND c.id IS NOT NULL))
                AND COALESCE(c.id,p.id)=#{query.targetId}
            </if>
            """;
    @Select("<script>SELECT COUNT(*) " + ACTIVITY_FROM + "</script>")
    long countActivities(@Param("actorId") long actorId, @Param("administrator") boolean administrator,
            @Param("query") ModerationModels.ActivityQuery query);
    @Select("""
            <script>SELECT a.id,a.actor_id,actor.display_name actor_name,a.action,
            CASE WHEN c.id IS NULL THEN 'POST' ELSE 'COMMENT' END target_type,
            COALESCE(c.id,p.id) target_id,author.display_name target_author_name,
            CASE WHEN c.id IS NULL THEN p.title ELSE LEFT(c.body,120) END target_label,
            p.board_id,b.name board_name,a.reason,a.created_at
            """ + ACTIVITY_FROM + " ORDER BY a.created_at DESC,a.id DESC LIMIT #{query.pagination.size} OFFSET #{offset}</script>")
    List<ModerationModels.Activity> activities(@Param("actorId") long actorId, @Param("administrator") boolean administrator,
            @Param("query") ModerationModels.ActivityQuery query, @Param("offset") long offset);
    @Select("""
            SELECT a.id,a.actor_id,a.action,a.target_type,a.target_id,a.reason,a.created_at,a.result,a.previous_expires_at,a.new_expires_at FROM audit_event a
            WHERE ((a.target_type=#{type} AND a.target_id=CAST(#{id} AS CHAR))
                OR (a.target_type='REPORT' AND EXISTS (
                    SELECT 1 FROM moderation_report r WHERE a.target_id=CAST(r.id AS CHAR)
                    AND r.target_type=#{type} AND r.target_id=#{id})))
            AND a.action IN ('HIDE','RESTORE','RESOLVE_REPORT_HIDE_CONTENT') ORDER BY a.id DESC LIMIT 1 FOR UPDATE
            """)
    AuditWriter.Audit latestVisibility(@Param("type") String type, @Param("id") long id);
    @Insert("""
            INSERT INTO audit_event(actor_id,action,target_type,target_id,reason,created_at,previous_expires_at,new_expires_at)
            VALUES(#{actorId},#{action},#{targetType},#{targetId},#{reason},#{now},#{previousExpiresAt},#{newExpiresAt})
            """)
    @Options(useGeneratedKeys=true, keyProperty="id")
    void insert(NewAudit row);
    final class NewAudit {
        long id;
        final long actorId;
        final String action, targetType, targetId, reason;
        final Instant now;
        Instant previousExpiresAt, newExpiresAt;
        NewAudit(long actorId, String action, String targetType, String targetId, String reason, Instant now) {
            this.actorId=actorId; this.action=action; this.targetType=targetType;
            this.targetId=targetId; this.reason=reason; this.now=now;
        }
    }
}
