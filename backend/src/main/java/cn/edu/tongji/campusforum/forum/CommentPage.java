package cn.edu.tongji.campusforum.forum;

import java.time.Instant;
import java.util.List;

public record CommentPage(List<Comment> items, long page, int size, long total) {
    public record Comment(long id, long postId, String body, PostPage.PublicUser author,
            Instant createdAt, boolean canDelete, boolean canReport) {}
}
