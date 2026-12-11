package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import cn.edu.tongji.campusforum.user.api.UserDirectory;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class DatabaseUserDirectory implements UserDirectory {
    private final ProfileMapper profiles;

    public DatabaseUserDirectory(ProfileMapper profiles) { this.profiles = profiles; }

    @Override
    public UserBasic get(long id) {
        UserBasic user = profiles.find(id);
        if (user == null) throw new BusinessException(404, "NOT_FOUND", "用户不存在");
        return user;
    }

    @Override
    public Map<Long, UserBasic> getBatch(Set<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return profiles.findBatch(ids).stream()
                .collect(Collectors.toUnmodifiableMap(UserBasic::id, Function.identity()));
    }
}
