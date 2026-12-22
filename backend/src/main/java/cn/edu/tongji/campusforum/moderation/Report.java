package cn.edu.tongji.campusforum.moderation;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;
import java.util.List;

public record Report(long id, String targetType, long targetId, String reason, String status,
        Instant createdAt, Instant resolvedAt, String outcome, String resolutionReason,
        Instant withdrawnAt, String targetLabel, String targetUrl,
        @JsonIgnore long targetAuthorId, String targetAuthorName) {
    Report withTarget(String authorName, String label, String url) {
        return new Report(id, targetType, targetId, reason, status, createdAt, resolvedAt, outcome,
                resolutionReason, withdrawnAt, label, url, targetAuthorId, authorName);
    }

    public record Page(List<Report> items, long page, int size, long total) {}
}
