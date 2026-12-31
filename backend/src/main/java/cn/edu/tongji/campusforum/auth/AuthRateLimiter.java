package cn.edu.tongji.campusforum.auth;

import cn.edu.tongji.campusforum.common.RateLimitException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthRateLimiter {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public AuthRateLimiter(JdbcTemplate jdbc, Clock clock) { this.jdbc = jdbc; this.clock = clock; }

    // Committed separately: failed credentials and SMTP failures still consume quota.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void acquire(String key, int limit, int seconds) {
        String bucket = hash(key);
        var now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        jdbc.update("INSERT INTO auth_rate_limit(bucket,window_start,hits) VALUES (?,?,0) ON DUPLICATE KEY UPDATE bucket=bucket", bucket, now);
        var state = jdbc.queryForObject("SELECT window_start,hits FROM auth_rate_limit WHERE bucket=? FOR UPDATE",
                (rs,n) -> new Window(rs.getObject(1, LocalDateTime.class),rs.getInt(2)), bucket);
        if (!now.isBefore(state.start().plusSeconds(seconds))) {
            jdbc.update("UPDATE auth_rate_limit SET window_start=?,hits=1 WHERE bucket=?", now, bucket);
        } else {
            if (state.hits() >= limit) throw new RateLimitException((int)java.time.Duration.between(now, state.start().plusSeconds(seconds)).toSeconds() + 1);
            jdbc.update("UPDATE auth_rate_limit SET hits=hits+1 WHERE bucket=?", bucket);
        }
    }

    @Scheduled(fixedDelay = 3600000)
    public void cleanup() {
        var cutoff = LocalDateTime.ofInstant(clock.instant().minusSeconds(86400), ZoneOffset.UTC);
        jdbc.update("DELETE FROM auth_rate_limit WHERE window_start < ?", cutoff);
        jdbc.update("DELETE FROM email_verification WHERE expires_at < ?", cutoff);
    }

    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
    }
    private record Window(LocalDateTime start, int hits) {}
}
