package cn.edu.tongji.campusforum.forum.api;

import java.time.Instant;

/** Forum owns content writes; callers hold the actor lock and share the same transaction. */
public interface ForumModeration {
    PublicEvidence snapshotForReport(long actorId, ContentRef content);
    long lockForModeration(long actorId, ContentRef content);
    void applyAction(long actorId, ContentRef content, ContentAction action, String reason);
    enum ContentAction { HIDE, RESTORE, CLOSE_COMMENTS, OPEN_COMMENTS }

    ManagedContent inspectContent(long actorId, ContentRef content);
    record ManagedContent(ContentType targetType, long targetId, long boardId, String boardName,
            String authorName, String label, String body, String visibility, boolean boardEnabled,
            String parentVisibility, boolean commentsEnabled, Instant createdAt) {}

    ContentLocation locateForReport(long actorId, ContentRef content);
    record ContentLocation(String label, String url) {}

    enum ContentType { POST, COMMENT }
    record ContentRef(ContentType targetType, long targetId) {}
    record PublicEvidence(ContentType targetType, long targetId, long authorId, long boardId,
            String text, Instant createdAt) {}
}
