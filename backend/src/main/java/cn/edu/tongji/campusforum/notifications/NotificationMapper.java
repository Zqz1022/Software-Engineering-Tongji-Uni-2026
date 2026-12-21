package cn.edu.tongji.campusforum.notifications;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
interface NotificationMapper {
    String FIELDS = "id,target_type,target_id,target_label,title,content,created_at,read_at";
    @Insert("""
            INSERT INTO system_notification(recipient_id,source_audit_id,target_type,target_id,target_label,title,content,created_at)
            VALUES(#{recipientId},#{auditId},#{type},#{targetId},#{label},#{title},#{content},#{now})
            """)
    void insert(@Param("recipientId") long recipientId, @Param("auditId") long auditId,
            @Param("type") String type, @Param("targetId") long targetId, @Param("label") String label,
            @Param("title") String title, @Param("content") String content, @Param("now") Instant now);
    @Select("SELECT COUNT(*) FROM system_notification WHERE recipient_id=#{actorId}")
    long count(long actorId);
    @Select("SELECT COUNT(*) FROM system_notification WHERE recipient_id=#{actorId} AND read_at IS NULL")
    long unread(long actorId);
    @Select("SELECT " + FIELDS + " FROM system_notification WHERE recipient_id=#{actorId} ORDER BY created_at DESC,id DESC LIMIT #{size} OFFSET #{offset}")
    List<SystemNotification> list(@Param("actorId") long actorId, @Param("size") int size, @Param("offset") long offset);
    @Select("SELECT " + FIELDS + " FROM system_notification WHERE recipient_id=#{actorId} AND id=#{id}")
    SystemNotification own(@Param("actorId") long actorId, @Param("id") long id);
    @Update("UPDATE system_notification SET read_at=COALESCE(read_at,#{now}) WHERE recipient_id=#{actorId} AND id=#{id}")
    int read(@Param("actorId") long actorId, @Param("id") long id, @Param("now") Instant now);
}
