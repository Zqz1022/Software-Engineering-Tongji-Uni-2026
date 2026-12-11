package cn.edu.tongji.campusforum.user.api;

import java.util.Map;
import java.util.Set;

public interface UserDirectory {
    UserBasic get(long id);
    // Missing IDs are omitted; account status does not hide historical author identity.
    Map<Long, UserBasic> getBatch(Set<Long> ids);
}
