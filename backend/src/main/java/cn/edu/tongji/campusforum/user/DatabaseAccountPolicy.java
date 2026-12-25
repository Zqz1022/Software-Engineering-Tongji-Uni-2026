package cn.edu.tongji.campusforum.user;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import cn.edu.tongji.campusforum.user.api.PermissionSet;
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
    private final PermissionMapper permissions;

    public DatabaseAccountPolicy(ProfileMapper profiles, UserService users, PermissionMapper permissions) {
        this.profiles = profiles;
        this.users = users;
        this.permissions = permissions;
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

    @Override
    @Transactional(readOnly = true)
    public PermissionSet permissions(long userId) {
        requireActive(userId);
        return new PermissionSet(permissions.administrator(userId), permissions.boards(userId));
    }

    @Override
    public void requireAdministrator(long actorId) {
        if (!permissions(actorId).administrator()) throw forbidden();
    }

    @Override
    public void requireManageableAccount(long actorId, long targetId) {
        requireAdministrator(actorId);
        // Caller holds both account rows. Check the role even for a restricted target.
        if (actorId != targetId && permissions.administrator(targetId)) {
            throw new BusinessException(409, "ADMIN_PEER_PROTECTED", "不能修改其他管理员的授权、账号状态或 VIP 期限");
        }
    }

    @Override
    public void requireBoardModerator(long actorId, long boardId) {
        if (!permissions(actorId).canModerate(boardId)) throw forbidden();
    }

    private static BusinessException forbidden() {
        return new BusinessException(403, "FORBIDDEN", "没有管理此内容的权限");
    }
}
