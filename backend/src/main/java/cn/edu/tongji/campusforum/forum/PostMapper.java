package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.user.api.Campus;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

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

    String SELECT_POST = """
            SELECT p.id, p.title, LEFT(p.body, 200) AS excerpt, p.board_id, p.campus, p.author_id,
                   (SELECT COUNT(*) FROM forum_comment c
                    WHERE c.post_id = p.id AND c.visibility = 'VISIBLE') AS comment_count,
                   p.created_at, p.updated_at, p.comments_enabled,
            """;

    @Select("<script>" + SELECT_POST + " NULL AS body " + VISIBLE_POSTS + """
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT #{q.size} OFFSET #{offset}
            </script>
            """)
    List<Row> findPage(@Param("q") PostQuery query, @Param("offset") long offset);

    @Select(SELECT_POST + " p.body " + VISIBLE + " AND p.id = #{id}")
    Row findVisible(long id);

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
