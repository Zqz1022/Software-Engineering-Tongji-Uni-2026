package cn.edu.tongji.campusforum.forum.api;

import java.time.Instant;

/** Public-content evidence only; management actions are provided by the governance stories. */
public interface ForumModeration {
    PublicEvidence snapshotForReport(long actorId, ContentRef content);

    ContentLocation locateForReport(long actorId, ContentRef content);
    record ContentLocation(String label, String url) {}

    enum ContentType { POST, COMMENT }
    record ContentRef(ContentType targetType, long targetId) {}
    record PublicEvidence(ContentType targetType, long targetId, long authorId, long boardId,
            String text, Instant createdAt) {}
}
