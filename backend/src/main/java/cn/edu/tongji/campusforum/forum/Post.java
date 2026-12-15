package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.user.api.Campus;
import java.time.Instant;

public record Post(long id, String title, String excerpt, long boardId, Campus campus,
        PostPage.PublicUser author, long commentCount, Instant createdAt, Instant updatedAt,
        boolean commentsEnabled, String body, Permissions permissions) {
    public record Permissions(boolean canEdit, boolean canDelete, boolean canComment,
            boolean canReport, boolean canChatWithAuthor) {}

    static Post from(PostPage.PostSummary summary, String body, Permissions permissions) {
        return new Post(summary.id(), summary.title(), summary.excerpt(), summary.boardId(),
                summary.campus(), summary.author(), summary.commentCount(), summary.createdAt(),
                summary.updatedAt(), summary.commentsEnabled(), body, permissions);
    }
}
