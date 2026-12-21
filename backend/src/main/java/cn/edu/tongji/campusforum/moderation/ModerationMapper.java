package cn.edu.tongji.campusforum.moderation;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.*;
import cn.edu.tongji.campusforum.moderation.ModerationModels.*;

@Mapper
interface ModerationMapper {
    String QUEUE_FIELDS = "r.id,r.target_type,r.target_id,r.status,r.created_at,r.resolved_at,r.outcome,"
            + "r.reporter_id,r.board_id,r.assigned_admin_id,u.display_name AS target_author_name";
    String SCOPE = """
            FROM moderation_report r JOIN app_user u ON u.id=r.target_author_id
            WHERE (#{administrator}=TRUE OR
              (r.target_type IN ('POST','COMMENT') AND EXISTS
                (SELECT 1 FROM user_board_role br WHERE br.user_id=#{actorId} AND br.board_id=r.board_id)))
            <if test="q.status != null"> AND r.status=#{q.status} </if>
            """;
    @Select("<script>SELECT COUNT(*) " + SCOPE + "</script>")
    long count(@Param("actorId") long actorId, @Param("administrator") boolean administrator, @Param("q") Query query);
    @Select("<script>SELECT " + QUEUE_FIELDS + " " + SCOPE + """
            ORDER BY r.created_at ASC,r.id ASC LIMIT #{q.pagination.size} OFFSET #{offset}
            </script>
            """)
    List<QueueItem> list(@Param("actorId") long actorId, @Param("administrator") boolean administrator,
            @Param("q") Query query, @Param("offset") long offset);

    // Discovery never reads free text; evidence is fetched only after scope authorization.
    @Select("SELECT " + QUEUE_FIELDS + " FROM moderation_report r JOIN app_user u ON u.id=r.target_author_id WHERE r.id=#{id}")
    QueueItem find(long id);
    @Select("SELECT id FROM moderation_report WHERE id=#{id} FOR UPDATE")
    Long lock(long id);
    @Select("""
            SELECT r.id,r.target_type,r.target_id,r.reason,r.status,r.created_at,r.resolved_at,
                r.outcome,r.resolution_reason,r.reporter_id,r.board_id,r.assigned_admin_id,r.withdrawn_at,
                r.target_author_id,u.display_name AS target_author_name,NULL AS target_label,NULL AS target_url
            FROM moderation_report r JOIN app_user u ON u.id=r.target_author_id WHERE r.id=#{id}
            FOR UPDATE OF r
            """)
    @Options(useCache=false, flushCache=Options.FlushCachePolicy.TRUE)
    Detail detail(long id);
    @Select("SELECT snapshot FROM moderation_evidence WHERE report_id=#{id} AND source_message_id IS NULL ORDER BY id")
    List<String> publicSnapshots(long id);
    @Update("""
            UPDATE moderation_report SET status=#{status},outcome=#{action},resolution_reason=#{reason},
                resolved_by=#{actorId},resolved_at=#{now}
            WHERE id=#{id} AND status='OPEN'
            """)
    int resolve(@Param("id") long id, @Param("actorId") long actorId, @Param("status") String status,
            @Param("action") String action, @Param("reason") String reason, @Param("now") Instant now);
}
