package cn.edu.tongji.campusforum.membership;

import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface EntitlementMapper {
    @Select("""
            <script>
            SELECT e.user_id, e.expires_at, d.code AS decoration_code FROM membership_entitlement e
            LEFT JOIN membership_decoration d ON d.code = e.selected_decoration_code
            WHERE e.user_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Entitlement> findBatch(Set<Long> ids);
}
