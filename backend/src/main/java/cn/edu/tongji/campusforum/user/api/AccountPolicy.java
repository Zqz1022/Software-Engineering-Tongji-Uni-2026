package cn.edu.tongji.campusforum.user.api;

import java.util.Map;
import java.util.Set;

/** Shared account checks; administrative authorization will be supplied by governance. */
public interface AccountPolicy {
    Map<Long, UserBasic> lockUsers(Set<Long> ids);
    void requireActive(long userId);
}
