package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.user.api.Campus;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface PostMapper {
    String VISIBLE_POSTS = """
            FROM forum_post p
            JOIN forum_board b ON b.id = p.board_id AND b.enabled = TRUE
            WHERE p.visibility = 'VISIBLE'
            <if test="q.boardId != null"> AND p.board_id = #{q.boardId} </if>
            <if test="q.campus != null"> AND p.campus = #{q.campus} </if>
            <if test="q.keyword != null">
                AND (p.title LIKE #{q.keywordPattern} ESCAPE '!'
                     OR p.body LIKE #{q.keywordPattern} ESCAPE '!')
            </if>
            """;

    @Select("<script>SELECT COUNT(*) " + VISIBLE_POSTS + "</script>")
    long count(@Param("q") PostQuery query);

    @Select("""
            <script>
            SELECT p.id, p.title, LEFT(p.body, 200) AS excerpt, p.board_id, p.campus, p.author_id,
                   (SELECT COUNT(*) FROM forum_comment c
                    WHERE c.post_id = p.id AND c.visibility = 'VISIBLE') AS comment_count,
                   p.created_at, p.updated_at, p.comments_enabled
            """ + VISIBLE_POSTS + """
            ORDER BY p.created_at DESC, p.id DESC
            LIMIT #{q.size} OFFSET #{offset}
            </script>
            """)
    List<Row> findPage(@Param("q") PostQuery query, @Param("offset") long offset);

    record Row(long id, String title, String excerpt, long boardId, Campus campus, long authorId,
            long commentCount, Instant createdAt, Instant updatedAt, boolean commentsEnabled) {}
}
