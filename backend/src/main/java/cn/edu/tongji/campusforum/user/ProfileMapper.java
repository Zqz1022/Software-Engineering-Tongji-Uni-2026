package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.user.api.Campus;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ProfileMapper {
    @Select("SELECT id, display_name, avatar_url, campus, status FROM app_user WHERE id = #{id}")
    UserBasic find(long id);

    @Select("SELECT id, display_name, avatar_url, campus, status FROM app_user WHERE id = #{id} FOR UPDATE")
    UserBasic lock(long id);

    @Select("""
            <script>
            SELECT id, display_name, avatar_url, campus, status FROM app_user WHERE id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<UserBasic> findBatch(Set<Long> ids);

    @Update("""
            UPDATE app_user SET display_name = #{displayName}, campus = #{campus}, updated_at = #{now}
            WHERE id = #{id}
            """)
    void update(long id, String displayName, Campus campus, Instant now);

    @Update("UPDATE app_user SET avatar_url = #{url}, updated_at = #{now} WHERE id = #{id}")
    void updateAvatar(long id, String url, Instant now);
}
