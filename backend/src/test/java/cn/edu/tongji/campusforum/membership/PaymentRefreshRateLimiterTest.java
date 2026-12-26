package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.edu.tongji.campusforum.common.RateLimitException;
import org.junit.jupiter.api.Test;

class PaymentRefreshRateLimiterTest {
    @Test
    void independentWindowsRoundUpAndDoNotSlideOnRejection() {
        var clock = new PaymentFixtures.TestClock();
        var limiter = new PaymentRefreshRateLimiter(clock);
        limiter.checkAndRecord(1, "first");
        limiter.checkAndRecord(2, "first");
        limiter.checkAndRecord(1, "second");
        for (int seconds = 0; seconds < 5; seconds++) {
            clock.now = PaymentFixtures.NOW.plusSeconds(seconds).plusMillis(999);
            int expected = 5 - seconds;
            assertThatThrownBy(() -> limiter.checkAndRecord(1, "first"))
                    .isInstanceOfSatisfying(RateLimitException.class, failure ->
                            assertThat(failure.retryAfterSeconds()).isEqualTo(expected));
        }
        clock.now = PaymentFixtures.NOW.plusSeconds(5);
        limiter.checkAndRecord(1, "first");
    }
}
