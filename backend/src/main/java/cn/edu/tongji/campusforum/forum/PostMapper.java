package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.user.api.Campus;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface PostMapper {
    String VISIBLE = """
            FROM forum_post p
            JOIN forum_board b ON b.id = p.board_id AND b.enabled = TRUE
            WHERE p.visibility = 'VISIBLE'
            """;
    String VISIBLE_POSTS = VISIBLE + """
            <if test="q.boardId != null"> AND p.board_id = #{q.boardId} </if>
            <if test="q.campus != null"> AND p.campus = #{q.campus} </if>
            <if test="q.keyword != null">
                AND (p.title LIKE #{q.keywordPattern} ESCAPE '!'
                     OR p.body LIKE #{q.keywordPattern} ESCAPE '!')
            </if>
            """;

    @Select("<script>SELECT COUNT(*) " + VISIBLE_POSTS + "</script>")
    long count(@Param("q") PostQuery query);

    String COMMENT_COUNT = """
            (SELECT COUNT(*) FROM forum_comment c
             WHERE c.post_id = p.id AND c.visibility = 'VISIBLE') AS comment_count
            """;
    String SELECT_POST = """
            SELECT p.id, p.title, LEFT(p.body, 200) AS excerpt, p.board_id, p.campus, p.author_id,
            """ + COMMENT_COUNT + ", p.created_at, p.updated_at, p.comments_enabled, ";

    @Select("<script>" + SELECT_POST + " NULL AS body " + VISIBLE_POSTS + """
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT #{q.size} OFFSET #{offset}
            </script>
            """)
    List<Row> findPage(@Param("q") PostQuery query, @Param("offset") long offset);

    @Select(SELECT_POST + " p.body " + VISIBLE + " AND p.id = #{id}")
    Row findVisible(long id);

    @Select("SELECT board_id FROM forum_post WHERE id = #{id}")
    Long findBoardId(long id);

    @Select("""
            SELECT c.post_id, LEFT(c.body,80) AS label,
                (SELECT COUNT(*) FROM forum_comment preceding
                 WHERE preceding.post_id=c.post_id AND preceding.visibility='VISIBLE'
                   AND (preceding.created_at<c.created_at OR (preceding.created_at=c.created_at AND preceding.id<c.id))) AS position
            FROM forum_comment c JOIN forum_post p ON p.id=c.post_id
            JOIN forum_board b ON b.id=p.board_id
            WHERE c.id=#{id} AND c.visibility='VISIBLE' AND p.visibility='VISIBLE' AND b.enabled=TRUE
            """)
    CommentLocation locateComment(long id);

    record CommentLocation(long postId, String label, long position) {}

    @Select("SELECT post_id FROM forum_comment WHERE id = #{id}")
    Long findCommentPost(long id);

    @Select("""
            SELECT id, author_id, title, body, created_at FROM forum_post
            WHERE id = #{id} AND board_id = #{boardId} AND visibility = 'VISIBLE' FOR UPDATE
            """)
    ReportPost lockReportPost(@Param("id") long id, @Param("boardId") long boardId);

    record ReportPost(long id, long authorId, String title, String body, Instant createdAt) {}

    @Select("""
            SELECT id, author_id, body, created_at FROM forum_comment
            WHERE id = #{id} AND post_id = #{postId} AND visibility = 'VISIBLE' FOR UPDATE
            """)
    CommentRow lockReportComment(@Param("id") long id, @Param("postId") long postId);

    @Select("""
            SELECT author_id FROM forum_post
            WHERE id = #{id} AND board_id = #{boardId} AND visibility = 'VISIBLE'
            FOR UPDATE
            """)
    Long lockVisibleAuthor(@Param("id") long id, @Param("boardId") long boardId);

    @Update("""
            UPDATE forum_post
            SET title = #{input.title}, body = #{input.body}, board_id = #{input.boardId},
                campus = #{input.campus}, updated_at = #{now}
            WHERE id = #{id}
            """)
    void update(@Param("id") long id, @Param("input") PostInput input, @Param("now") Instant now);

    // No parent row means inaccessible. A visible post without comments returns zero.
    @Select("SELECT " + COMMENT_COUNT + VISIBLE + " AND p.id = #{id}")
    Long countVisibleComments(long id);

    @Select("""
            SELECT id, author_id, body, created_at FROM forum_comment
            WHERE post_id = #{postId} AND visibility = 'VISIBLE'
            ORDER BY created_at ASC, id ASC
            LIMIT #{size} OFFSET #{offset}
            """)
    List<CommentRow> findComments(@Param("postId") long postId, @Param("size") int size,
            @Param("offset") long offset);

    record CommentRow(long id, long authorId, String body, Instant createdAt) {}

    // Author deletion also applies to hidden content. Never read the body or cascade to replies.
    @Select("SELECT author_id FROM forum_post WHERE id = #{id} FOR UPDATE")
    Long lockPostAuthor(long id);

    @Select("SELECT author_id FROM forum_comment WHERE id = #{id} FOR UPDATE")
    Long lockCommentAuthor(long id);

    @Update("""
            UPDATE forum_post SET visibility = 'DELETED', updated_at = #{now}
            WHERE id = #{id} AND visibility <> 'DELETED'
            """)
    void softDeletePost(@Param("id") long id, @Param("now") Instant now);

    @Update("""
            UPDATE forum_comment SET visibility = 'DELETED', updated_at = #{now}
            WHERE id = #{id} AND visibility <> 'DELETED'
            """)
    void softDeleteComment(@Param("id") long id, @Param("now") Instant now);

    // Lock the board first, allowing simultaneous comments on different posts.
    @Select("""
            SELECT id FROM forum_board
            WHERE id = (SELECT board_id FROM forum_post WHERE id = #{postId}) AND enabled = TRUE
            FOR SHARE
            """)
    Long lockCommentBoard(long postId);

    @Select("""
            SELECT comments_enabled FROM forum_post
            WHERE id = #{postId} AND board_id = #{boardId} AND visibility = 'VISIBLE'
            FOR UPDATE
            """)
    Boolean lockCommentsEnabled(@Param("postId") long postId, @Param("boardId") long boardId);

    @Insert("""
            INSERT INTO forum_comment (post_id, author_id, body, created_at, updated_at)
            VALUES (#{postId}, #{authorId}, #{body}, #{now}, #{now})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insertComment(NewComment comment);

    final class NewComment {
        long id;
        final long postId;
        final long authorId;
        final String body;
        final Instant now;

        NewComment(long postId, long authorId, String body, Instant now) {
            this.postId = postId;
            this.authorId = authorId;
            this.body = body;
            this.now = now;
        }
    }

    record Row(long id, String title, String excerpt, long boardId, Campus campus, long authorId,
            long commentCount, Instant createdAt, Instant updatedAt, boolean commentsEnabled, String body) {}

    @Insert("""
            INSERT INTO forum_post (author_id, board_id, campus, title, body, created_at, updated_at)
            VALUES (#{authorId}, #{input.boardId}, #{input.campus}, #{input.title}, #{input.body}, #{now}, #{now})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(NewPost post);

    final class NewPost {
        long id;
        final long authorId;
        final PostInput input;
        final Instant now;

        NewPost(long authorId, PostInput input, Instant now) {
            this.authorId = authorId;
            this.input = input;
            this.now = now;
        }
    }
}
