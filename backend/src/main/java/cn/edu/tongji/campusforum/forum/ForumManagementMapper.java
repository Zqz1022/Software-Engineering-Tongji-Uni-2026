package cn.edu.tongji.campusforum.forum;

import java.time.Instant;
import org.apache.ibatis.annotations.*;

@Mapper
interface ForumManagementMapper {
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
    @Update("UPDATE forum_post SET comments_enabled=#{enabled},updated_at=#{now} WHERE id=#{id} AND visibility <> 'DELETED'")
    int comments(@Param("id") long id, @Param("enabled") boolean enabled, @Param("now") Instant now);
}
