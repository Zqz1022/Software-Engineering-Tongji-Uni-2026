package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AvatarService {
    private final ProfileMapper profiles;
    private final AvatarMapper avatars;
    private final Clock clock;

    public AvatarService(ProfileMapper profiles, AvatarMapper avatars, Clock clock) {
        this.profiles = profiles;
        this.avatars = avatars;
        this.clock = clock;
    }

    @Transactional
    public String save(long actorId, byte[] normalizedImage) {
        var actor = profiles.lock(actorId);
        if (actor == null || !"ACTIVE".equals(actor.status())) {
            throw new BusinessException(403, "ACCOUNT_RESTRICTED", "账号不可用");
        }
        String version = UUID.randomUUID().toString();
        String url = "/api/v1/users/" + actorId + "/avatar?v=" + version;
        var now = clock.instant();
        avatars.save(actorId, version, normalizedImage, now);
        profiles.updateAvatar(actorId, url, now);
        return url;
    }

    public byte[] read(long userId, String version) {
        var stored = avatars.findImage(userId, version);
        if (stored == null) throw new BusinessException(404, "NOT_FOUND", "头像不存在或已更新");
        return stored.image();
    }
}
