package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.ForumModeration;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ForumReportEvidence implements ForumModeration {
    private final AccountPolicy accounts;
    private final PostMapper posts;

    public ForumReportEvidence(AccountPolicy accounts, PostMapper posts) {
        this.accounts = accounts;
        this.posts = posts;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public PublicEvidence snapshotForReport(long actorId, ContentRef content) {
        accounts.requireActive(actorId);
        if (content == null || content.targetType() == null || content.targetId() < 1
                || content.targetId() > PageQuery.MAX_SAFE_INTEGER) {
            throw new BusinessException(400, "INVALID_REQUEST", "举报对象不正确");
        }
        Long postId = content.targetType() == ContentType.POST
                ? content.targetId() : posts.findCommentPost(content.targetId());
        if (postId == null) throw missing();
        // Same board -> parent -> comment order as forum writes. Current reads prevent stale evidence.
        Long boardId = posts.lockCommentBoard(postId);
        if (boardId == null) throw missing();
        var post = posts.lockReportPost(postId, boardId);
        if (post == null) throw missing();
        if (content.targetType() == ContentType.POST) {
            return new PublicEvidence(ContentType.POST, postId, post.authorId(), boardId,
                    post.title() + "\n" + post.body(), post.createdAt());
        }
        var comment = posts.lockReportComment(content.targetId(), postId);
        if (comment == null) throw missing();
        return new PublicEvidence(ContentType.COMMENT, comment.id(), comment.authorId(), boardId,
                comment.body(), comment.createdAt());
    }

    @Override
    @Transactional(readOnly = true)
    public ContentLocation locateForReport(long actorId, ContentRef content) {
        accounts.requireActive(actorId);
        if (content.targetType() == ContentType.POST) {
            var post = posts.findVisible(content.targetId());
            return post == null ? new ContentLocation("原帖子已不可查看", null)
                    : new ContentLocation(post.title(), "/posts/" + post.id());
        }
        var comment = posts.locateComment(content.targetId());
        return comment == null ? new ContentLocation("原评论已不可查看", null)
                : new ContentLocation(comment.label(), "/posts/" + comment.postId()
                        + "?commentPage=" + (comment.position() / 20 + 1) + "#comment-" + content.targetId());
    }

    private static BusinessException missing() {
        return new BusinessException(404, "NOT_FOUND", "举报对象不存在或不可见");
    }
}
