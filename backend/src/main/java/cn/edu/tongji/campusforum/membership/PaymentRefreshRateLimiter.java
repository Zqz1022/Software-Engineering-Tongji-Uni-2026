package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.RateLimitException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

@Component
class PaymentRefreshRateLimiter {
    private record Key(long buyerId, String orderId) {}
    private static final Duration WINDOW = Duration.ofSeconds(5);
    private final ConcurrentHashMap<Key, Instant> deadlines = new ConcurrentHashMap<>();
    private final AtomicLong calls = new AtomicLong();
    private final Clock clock;

    PaymentRefreshRateLimiter(Clock clock) { this.clock = clock; }

    void checkAndRecord(long buyerId, String orderId) {
        if (calls.incrementAndGet() % 256 == 0) {
            Instant cutoff = clock.instant();
            deadlines.entrySet().removeIf(entry -> !entry.getValue().isAfter(cutoff));
        }
        deadlines.compute(new Key(buyerId, orderId), (key, deadline) -> {
            Instant now = clock.instant();
            if (deadline != null && deadline.isAfter(now)) {
                long remainingMillis = Duration.between(now, deadline).plusNanos(999_999).toMillis();
                throw new RateLimitException((int) Math.ceil(remainingMillis / 1000.0));
            }
            return now.plus(WINDOW);
        });
    }

    void clear() { deadlines.clear(); }
}
