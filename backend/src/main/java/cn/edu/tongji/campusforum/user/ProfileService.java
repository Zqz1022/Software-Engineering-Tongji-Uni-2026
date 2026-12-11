package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {
    private final ProfileMapper profiles;
    private final Clock clock;

    public ProfileService(ProfileMapper profiles, Clock clock) {
        this.profiles = profiles;
        this.clock = clock;
    }

    @Transactional
    public UserBasic update(long actorId, ProfileUpdate input) {
        UserBasic actor = profiles.lock(actorId);
        if (actor == null || !"ACTIVE".equals(actor.status())) {
            throw new BusinessException(403, "ACCOUNT_RESTRICTED", "账号不可用");
        }
        profiles.update(actorId, input.displayName(), input.campus(), clock.instant());
        return profiles.find(actorId);
    }
}
