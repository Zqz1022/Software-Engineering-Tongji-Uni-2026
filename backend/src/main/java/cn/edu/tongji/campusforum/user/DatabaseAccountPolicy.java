package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DatabaseAccountPolicy implements AccountPolicy {
    private final ProfileMapper profiles;
    private final UserService users;

    public DatabaseAccountPolicy(ProfileMapper profiles, UserService users) {
        this.profiles = profiles;
        this.users = users;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, UserBasic> lockUsers(Set<Long> ids) {
        Map<Long, UserBasic> result = new LinkedHashMap<>();
        for (long id : ids.stream().sorted().toList()) {
            UserBasic user = profiles.lock(id);
            if (user == null) throw new BusinessException(404, "NOT_FOUND", "用户不存在");
            result.put(id, user);
        }
        return Map.copyOf(result);
    }

    @Override
    public void requireActive(long userId) { users.requireActive(userId); }
}
