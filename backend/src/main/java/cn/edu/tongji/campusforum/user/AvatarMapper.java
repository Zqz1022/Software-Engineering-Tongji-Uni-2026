package cn.edu.tongji.campusforum.user;

import java.time.Instant;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface AvatarMapper {
    @Insert("""
            INSERT INTO user_avatar (user_id, version, image, updated_at) VALUES (#{userId}, #{version}, #{image}, #{now})
            ON DUPLICATE KEY UPDATE version = #{version}, image = #{image}, updated_at = #{now}
            """)
    void save(long userId, String version, byte[] image, Instant now);

    @Select("SELECT image FROM user_avatar WHERE user_id = #{userId} AND version = #{version}")
    StoredImage findImage(long userId, String version);

    record StoredImage(byte[] image) {}
}
