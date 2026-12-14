package cn.edu.tongji.campusforum.membership.api;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

public interface MembershipReader {
    MembershipView get(long userId, Instant now);
    Map<Long, MembershipView> getBatch(Set<Long> ids, Instant now);
}
