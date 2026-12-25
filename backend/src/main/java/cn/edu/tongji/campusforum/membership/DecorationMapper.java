package cn.edu.tongji.campusforum.membership;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface DecorationMapper {
    @Select("""
            SELECT code, name, preview_path, vip_only
            FROM membership_decoration
            ORDER BY code ASC
            """)
    List<MembershipDecoration> listAll();

    @Select("""
            SELECT code, name, preview_path, vip_only
            FROM membership_decoration
            WHERE code = #{code}
            """)
    MembershipDecoration findByCode(String code);

    @Update("""
            UPDATE membership_entitlement
            SET selected_decoration_code = #{code}, updated_at = #{now}
            WHERE user_id = #{userId}
            """)
    int updateSelection(long userId, String code, LocalDateTime now);
}
