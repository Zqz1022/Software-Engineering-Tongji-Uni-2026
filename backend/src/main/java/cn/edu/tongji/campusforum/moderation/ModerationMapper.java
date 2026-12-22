package cn.edu.tongji.campusforum.moderation;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.*;
import cn.edu.tongji.campusforum.moderation.ModerationModels.*;

@Mapper
interface ModerationMapper {
    String GROUPED = """
            SELECT r.target_type,r.target_id,r.board_id,u.display_name AS target_author_name,
                CASE WHEN SUM(r.status='OPEN')>0 THEN 'OPEN'
                     WHEN SUM(r.status='RESOLVED')>0 THEN 'RESOLVED' ELSE 'REJECTED' END AS status,
                COUNT(*) AS report_count,SUM(r.status='OPEN') AS pending_count,
                MIN(r.created_at) AS first_reported_at,MAX(r.created_at) AS last_reported_at
            FROM moderation_report r JOIN app_user u ON u.id=r.target_author_id
            WHERE r.target_type IN ('POST','COMMENT') AND r.status != 'WITHDRAWN'
              AND (#{administrator}=TRUE OR EXISTS
                (SELECT 1 FROM user_board_role br WHERE br.user_id=#{actorId} AND br.board_id=r.board_id))
            GROUP BY r.target_type,r.target_id,r.board_id,u.display_name
            """;
    String FILTER = "<if test=\"q.status != null\"> WHERE grouped.status=#{q.status} </if>";
    @Select("<script>SELECT COUNT(*) FROM (" + GROUPED + ") grouped " + FILTER + "</script>")
    long count(@Param("actorId") long actorId, @Param("administrator") boolean administrator, @Param("q") Query query);
    @Select("<script>SELECT * FROM (" + GROUPED + ") grouped " + FILTER + """
            ORDER BY first_reported_at ASC,target_type ASC,target_id ASC
            LIMIT #{q.pagination.size} OFFSET #{offset}</script>
            """)
    List<Target> list(@Param("actorId") long actorId, @Param("administrator") boolean administrator,
            @Param("q") Query query, @Param("offset") long offset);

    @Select("SELECT target_author_id FROM moderation_report WHERE target_type=#{type} AND target_id=#{id} AND status != 'WITHDRAWN' ORDER BY id LIMIT 1")
    Long authorId(@Param("type") String type, @Param("id") long id);

    // The parent content lock serializes new submissions and moves. Read current report state,
    // not a repeatable-read snapshot taken before a concurrent withdrawal committed.
    @Select("""
            SELECT r.id,r.reason,r.status,r.created_at,r.outcome,r.resolution_reason,r.resolved_at,
                r.target_author_id,r.board_id,u.display_name AS target_author_name,r.resolution_audit_id
            FROM moderation_report r JOIN app_user u ON u.id=r.target_author_id
            WHERE r.target_type=#{type} AND r.target_id=#{id} AND r.status != 'WITHDRAWN'
            ORDER BY r.id FOR UPDATE OF r
            """)
    @Options(useCache=false, flushCache=Options.FlushCachePolicy.TRUE)
    List<Row> lockTarget(@Param("type") String type, @Param("id") long id);
    @Select("SELECT snapshot FROM moderation_evidence WHERE report_id=#{id} AND source_message_id IS NULL ORDER BY id")
    List<String> publicSnapshots(long id);
    @Update("""
            <script>
            UPDATE moderation_report SET status=#{status},outcome=#{action},resolution_reason=#{reason},
                resolved_by=#{actorId},resolved_at=#{now},resolution_audit_id=#{auditId}
            WHERE status='OPEN' AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int resolve(@Param("ids") List<Long> ids, @Param("actorId") long actorId, @Param("status") String status,
            @Param("action") String action, @Param("reason") String reason,
            @Param("now") Instant now, @Param("auditId") long auditId);
    @Select("SELECT id FROM moderation_report WHERE resolution_audit_id=#{auditId} ORDER BY id")
    List<Long> resolvedBatch(long auditId);
}
