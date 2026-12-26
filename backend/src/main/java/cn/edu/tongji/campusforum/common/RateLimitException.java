package cn.edu.tongji.campusforum.common;

public class RateLimitException extends BusinessException {
    private final int retryAfterSeconds;

    public RateLimitException(int retryAfterSeconds) {
        super(429, "RATE_LIMITED", "刷新过于频繁，请稍后重试");
        this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    }

    public int retryAfterSeconds() { return retryAfterSeconds; }
}
