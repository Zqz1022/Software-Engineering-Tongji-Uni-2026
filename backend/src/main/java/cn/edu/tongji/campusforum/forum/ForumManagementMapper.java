package cn.edu.tongji.campusforum.forum;

import java.time.Instant;
import org.apache.ibatis.annotations.*;

@Mapper
interface ForumManagementMapper {
    record ManagedPost(long id, long boardId, long authorId, String title, String body,
            String visibility, boolean commentsEnabled, Instant createdAt) {}
    record ManagedComment(long id, long authorId, String body, String visibility, Instant createdAt) {}
    record ManagedBoard(String name, boolean enabled) {}
    @Select("SELECT id,board_id,author_id,title,body,visibility,comments_enabled,created_at FROM forum_post WHERE id=#{id} FOR UPDATE")
    ManagedPost post(long id);
    @Select("SELECT id,author_id,body,visibility,created_at FROM forum_comment WHERE id=#{id} FOR UPDATE")
    ManagedComment comment(long id);
    @Select("SELECT name,enabled FROM forum_board WHERE id=#{id} FOR SHARE")
    ManagedBoard board(long id);
    @Select("SELECT display_name FROM app_user WHERE id=#{id}")
    String authorName(long id);
    @Select("SELECT id FROM forum_board WHERE id=#{id} FOR SHARE")
    Long lockBoard(long id);
    @Select("SELECT board_id FROM forum_post WHERE id=#{id} FOR UPDATE")
    Long lockPost(long id);
    @Select("SELECT post_id FROM forum_comment WHERE id=#{id} FOR UPDATE")
    Long lockComment(long id);
    @Update("UPDATE forum_post SET visibility='HIDDEN',updated_at=#{now} WHERE id=#{id} AND visibility='VISIBLE'")
    void hidePost(@Param("id") long id, @Param("now") Instant now);
    @Update("UPDATE forum_comment SET visibility='HIDDEN',updated_at=#{now} WHERE id=#{id} AND visibility='VISIBLE'")
    void hideComment(@Param("id") long id, @Param("now") Instant now);
    @Update("UPDATE forum_post SET visibility='VISIBLE',updated_at=#{now} WHERE id=#{id} AND visibility='HIDDEN'")
    int restorePost(@Param("id") long id, @Param("now") Instant now);
    @Update("UPDATE forum_comment SET visibility='VISIBLE',updated_at=#{now} WHERE id=#{id} AND visibility='HIDDEN'")
    int restoreComment(@Param("id") long id, @Param("now") Instant now);
    @Update("UPDATE forum_post SET comments_enabled=#{enabled},updated_at=#{now} WHERE id=#{id} AND visibility <> 'DELETED'")
    int comments(@Param("id") long id, @Param("enabled") boolean enabled, @Param("now") Instant now);
}
