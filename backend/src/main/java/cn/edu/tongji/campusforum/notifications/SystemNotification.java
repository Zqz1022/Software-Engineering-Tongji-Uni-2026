package cn.edu.tongji.campusforum.notifications;

import java.time.Instant;
import java.util.List;

public record SystemNotification(long id, String targetType, long targetId, String targetLabel,
        String title, String content, Instant createdAt, Instant readAt) {
    public record Page(List<SystemNotification> items, long page, int size, long total) {}
    public record Unread(long unreadCount) {}
}
