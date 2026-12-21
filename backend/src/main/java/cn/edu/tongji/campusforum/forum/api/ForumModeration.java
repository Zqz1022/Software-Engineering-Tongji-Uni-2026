package cn.edu.tongji.campusforum.forum.api;

import java.time.Instant;

/** Forum owns content writes; callers hold the actor lock and share the same transaction. */
public interface ForumModeration {
    PublicEvidence snapshotForReport(long actorId, ContentRef content);
    long lockForModeration(long actorId, ContentRef content);
    void applyAction(long actorId, ContentRef content, ContentAction action, String reason);
    enum ContentAction { HIDE, CLOSE_COMMENTS, OPEN_COMMENTS }

    ContentLocation locateForReport(long actorId, ContentRef content);
    record ContentLocation(String label, String url) {}

    enum ContentType { POST, COMMENT }
    record ContentRef(ContentType targetType, long targetId) {}
    record PublicEvidence(ContentType targetType, long targetId, long authorId, long boardId,
            String text, Instant createdAt) {}
}
