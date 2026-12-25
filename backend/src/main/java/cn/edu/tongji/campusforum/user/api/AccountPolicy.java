package cn.edu.tongji.campusforum.user.api;

import java.util.Map;
import java.util.Set;

/** Read authorization from the database on every request; VIP grants no management rights. */
public interface AccountPolicy {
    Map<Long, UserBasic> lockUsers(Set<Long> ids);
    void requireActive(long userId);
    PermissionSet permissions(long userId);
    void requireAdministrator(long actorId);
    void requireManageableAccount(long actorId, long targetId);
    void requireBoardModerator(long actorId, long boardId);
}
