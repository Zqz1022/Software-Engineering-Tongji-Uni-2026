package cn.edu.tongji.campusforum.moderation;

import java.time.Instant;
import java.util.List;

public record Report(long id, String targetType, long targetId, String reason, String status,
        Instant createdAt, Instant resolvedAt, String outcome, String resolutionReason,
        Instant withdrawnAt, String targetLabel, String targetUrl) {
    Report withTarget(String label, String url) {
        return new Report(id, targetType, targetId, reason, status, createdAt, resolvedAt, outcome,
                resolutionReason, withdrawnAt, label, url);
    }

    public record Page(List<Report> items, long page, int size, long total) {}
}
