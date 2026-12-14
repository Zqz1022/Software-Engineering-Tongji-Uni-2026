package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.membership.api.MembershipView;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class DatabaseMembershipReader implements MembershipReader {
    private final EntitlementMapper entitlements;

    public DatabaseMembershipReader(EntitlementMapper entitlements) { this.entitlements = entitlements; }

    @Override
    public MembershipView get(long userId, Instant now) { return getBatch(Set.of(userId), now).get(userId); }

    @Override
    public Map<Long, MembershipView> getBatch(Set<Long> ids, Instant now) {
        if (ids.isEmpty()) return Map.of();
        Map<Long, MembershipView> result = new HashMap<>();
        ids.forEach(id -> result.put(id, MembershipView.inactive()));
        entitlements.findBatch(ids).forEach(row -> result.put(row.userId(), row.at(now)));
        return Map.copyOf(result);
    }
}
