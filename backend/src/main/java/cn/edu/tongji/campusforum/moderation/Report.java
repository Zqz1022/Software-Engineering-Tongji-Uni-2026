package cn.edu.tongji.campusforum.moderation;

import java.time.Instant;
import java.util.List;

public record Report(long id, String targetType, long targetId, String reason, String status,
        Instant createdAt, Instant resolvedAt, String outcome, String resolutionReason) {
    public record Page(List<Report> items, long page, int size, long total) {}
}
