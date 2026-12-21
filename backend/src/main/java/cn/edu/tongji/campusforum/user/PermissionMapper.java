package cn.edu.tongji.campusforum.user;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
interface PermissionMapper {
    @Select("SELECT administrator FROM app_user WHERE id=#{id}")
    boolean administrator(long id);
    @Select("SELECT board_id FROM user_board_role WHERE user_id=#{id} ORDER BY board_id")
    List<Long> boards(long id);
}
