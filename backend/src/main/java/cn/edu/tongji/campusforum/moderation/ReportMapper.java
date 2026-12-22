package cn.edu.tongji.campusforum.moderation;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface ReportMapper {
    String FIELDS = "id, target_type, target_id, reason, status, created_at, resolved_at, outcome, resolution_reason, "
            + "withdrawn_at, NULL AS target_label, NULL AS target_url, target_author_id, NULL AS target_author_name";

    @Insert("""
            INSERT INTO moderation_report (reporter_id,target_type,target_id,target_author_id,board_id,reason,created_at)
            VALUES (#{reporterId},#{input.targetType},#{input.targetId},#{authorId},#{boardId},#{input.reason},#{now})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(NewReport report);

    @Insert("""
            INSERT INTO moderation_evidence (report_id,source_message_id,snapshot,created_at)
            VALUES (#{reportId},#{messageId},#{snapshot},#{now})
            """)
    void insertEvidence(@Param("reportId") long reportId, @Param("messageId") Long messageId,
            @Param("snapshot") String snapshot, @Param("now") Instant now);

    @Select("SELECT " + FIELDS + " FROM moderation_report WHERE id=#{id} AND reporter_id=#{actorId} AND reporter_deleted_at IS NULL")
    Report findOwn(@Param("actorId") long actorId, @Param("id") long id);

    @Select("SELECT source_message_id FROM moderation_evidence WHERE report_id=#{id} AND source_message_id IS NOT NULL ORDER BY id")
    List<Long> messageIds(long id);

    @Select("""
            SELECT EXISTS(SELECT 1 FROM moderation_report
                WHERE reporter_id=#{actorId} AND status='OPEN'
                  AND target_type=#{type} AND target_id=#{targetId})
            """)
    boolean hasPendingContent(@Param("actorId") long actorId, @Param("type") String type,
            @Param("targetId") long targetId);

    @Select("""
            <script>
            SELECT EXISTS(SELECT 1 FROM moderation_report r
                JOIN moderation_evidence e ON e.report_id=r.id
                WHERE r.reporter_id=#{actorId} AND r.status='OPEN' AND r.target_type='MESSAGE'
                  AND e.source_message_id IN
                  <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>)
            </script>
            """)
    boolean hasPendingMessages(@Param("actorId") long actorId, @Param("ids") List<Long> ids);

    @Select("SELECT COUNT(*) FROM moderation_report WHERE reporter_id=#{actorId} AND reporter_deleted_at IS NULL")
    long countOwn(long actorId);

    @Select("SELECT " + FIELDS + " FROM moderation_report WHERE reporter_id=#{actorId} AND reporter_deleted_at IS NULL "
            + "ORDER BY created_at DESC,id DESC LIMIT #{size} OFFSET #{offset}")
    List<Report> listOwn(@Param("actorId") long actorId, @Param("size") int size, @Param("offset") long offset);

    // Include deleted records for idempotent DELETE; authorization is still reporter-only.
    @Select("SELECT " + FIELDS + " FROM moderation_report WHERE id=#{id} AND reporter_id=#{actorId} FOR UPDATE")
    Report lockOwn(@Param("actorId") long actorId, @Param("id") long id);

    @Select("SELECT reporter_deleted_at IS NOT NULL FROM moderation_report WHERE id=#{id} FOR UPDATE")
    boolean deleted(long id);

    @Update("""
            UPDATE moderation_report SET status='WITHDRAWN', withdrawn_at=#{now}, assigned_admin_id=NULL
            WHERE id=#{id} AND status='OPEN' AND reporter_deleted_at IS NULL
            """)
    int withdraw(@Param("id") long id, @Param("now") Instant now);

    @Update("""
            UPDATE moderation_report SET reporter_deleted_at=COALESCE(reporter_deleted_at, #{now})
            WHERE id=#{id} AND status IN ('WITHDRAWN','RESOLVED','REJECTED')
            """)
    void deleteOwn(@Param("id") long id, @Param("now") Instant now);

    // Read comment ownership only to locate affected reports; never modify forum tables.
    @Update("""
            UPDATE moderation_report SET board_id=#{boardId}
            WHERE (target_type='POST' AND target_id=#{postId})
               OR (target_type='COMMENT' AND target_id IN
                   (SELECT id FROM forum_comment WHERE post_id=#{postId}))
            """)
    void moveScope(@Param("postId") long postId, @Param("boardId") long boardId);

    final class NewReport {
        long id;
        final long reporterId;
        final ReportInput input;
        final long authorId;
        final Long boardId;
        final Instant now;
        NewReport(long reporterId, ReportInput input, long authorId, Long boardId, Instant now) {
            this.reporterId = reporterId;
            this.input = input;
            this.authorId = authorId;
            this.boardId = boardId;
            this.now = now;
        }
    }
}
