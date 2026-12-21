package cn.edu.tongji.campusforum.notifications.api;

/** Internal transactional delivery; there is no public API for users to create system messages. */
public interface SystemNotifications {
    void reportUpheld(long recipientId, long auditId, String type, long targetId, String label, String reason);
}
