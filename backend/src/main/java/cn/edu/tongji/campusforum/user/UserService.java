package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import org.springframework.stereotype.Service;

@Service
public class UserService {
    private final UserMapper users;

    public UserService(UserMapper users) {
        this.users = users;
    }

    public UserAccount requireActive(long id) {
        UserAccount user = users.findById(id);
        if (user == null || !user.active()) {
            throw new BusinessException(403, "ACCOUNT_RESTRICTED", "账号不可用");
        }
        return user;
    }
}
