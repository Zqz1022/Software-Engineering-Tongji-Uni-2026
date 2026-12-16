package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.membership.api.MembershipView;
import cn.edu.tongji.campusforum.user.api.Campus;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import java.time.Instant;
import java.util.List;

public record PostPage(List<PostSummary> items, long page, int size, long total) {
    public record PostSummary(long id, String title, String excerpt, long boardId, Campus campus,
            PublicUser author, long commentCount, Instant createdAt, Instant updatedAt,
            boolean commentsEnabled) {
        static PostSummary from(PostMapper.Row row, PublicUser user) {
            return new PostSummary(row.id(), row.title(), row.excerpt(), row.boardId(), row.campus(),
                    user, row.commentCount(), row.createdAt(), row.updatedAt(), row.commentsEnabled());
        }
    }

    public record PublicUser(long id, String displayName, String avatarUrl, Campus campus,
            MembershipView membership) {
        static PublicUser from(UserBasic author, MembershipView membership) {
            return new PublicUser(author.id(), author.displayName(), author.avatarUrl(),
                    author.campus(), membership);
        }
    }
}
