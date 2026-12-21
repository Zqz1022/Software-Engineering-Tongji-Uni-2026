package cn.edu.tongji.campusforum.moderation;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface ReportMapper {
    String FIELDS = "id, target_type, target_id, reason, status, created_at, resolved_at, outcome, resolution_reason";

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

    @Select("SELECT " + FIELDS + " FROM moderation_report WHERE id=#{id} AND reporter_id=#{actorId}")
    Report findOwn(@Param("actorId") long actorId, @Param("id") long id);

    @Select("SELECT COUNT(*) FROM moderation_report WHERE reporter_id=#{actorId}")
    long countOwn(long actorId);

    @Select("SELECT " + FIELDS + " FROM moderation_report WHERE reporter_id=#{actorId} "
            + "ORDER BY created_at DESC,id DESC LIMIT #{size} OFFSET #{offset}")
    List<Report> listOwn(@Param("actorId") long actorId, @Param("size") int size, @Param("offset") long offset);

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
