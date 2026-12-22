package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.common.ActionReason;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.springframework.dao.ConcurrencyFailureException;
import cn.edu.tongji.campusforum.forum.api.ForumModeration;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ForumReportEvidence implements ForumModeration {
    private final AccountPolicy accounts;
    private final PostMapper posts;
    private final ForumManagementMapper management;
    private final Clock clock;

    public ForumReportEvidence(AccountPolicy accounts, PostMapper posts, ForumManagementMapper management, Clock clock) {
        this.accounts = accounts;
        this.posts = posts;
        this.management = management;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long lockForModeration(long actorId, ContentRef content) {
        accounts.requireActive(actorId);
        if (content == null || content.targetType() == null || content.targetId() < 1
                || content.targetId() > PageQuery.MAX_SAFE_INTEGER) {
            throw new BusinessException(400, "INVALID_REQUEST", "管理对象不正确");
        }
        Long postId = content.targetType() == ContentType.POST
                ? content.targetId() : posts.findCommentPost(content.targetId());
        if (postId == null) throw missing();
        Long boardId = posts.findBoardId(postId);
        if (boardId == null || management.lockBoard(boardId) == null) throw missing();
        Long current = management.lockPost(postId);
        if (current == null) throw missing();
        // A move may commit between discovery and locking: retry with a fresh transaction/snapshot.
        if (!boardId.equals(current)) throw new ConcurrencyFailureException("Content moved during moderation");
        accounts.requireBoardModerator(actorId, current);
        if (content.targetType() == ContentType.COMMENT
                && !postId.equals(management.lockComment(content.targetId()))) throw missing();
        // Hidden/deleted content and disabled boards retain evidence and current scope.
        return current;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void applyAction(long actorId, ContentRef content, ContentAction action, String reason) {
        ActionReason.validate(reason);
        if (action == null || (content.targetType() == ContentType.COMMENT
                && action != ContentAction.HIDE && action != ContentAction.RESTORE)) {
            throw new BusinessException(400, "INVALID_REQUEST", "评论仅支持隐藏或恢复展示");
        }
        lockForModeration(actorId, content);
        var now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        if (action == ContentAction.HIDE) {
            // Already hidden/deleted is safe and idempotent; never resurrect deleted content.
            if (content.targetType() == ContentType.POST) management.hidePost(content.targetId(), now);
            else management.hideComment(content.targetId(), now);
        } else if (action == ContentAction.RESTORE) {
            var current = inspectContent(actorId, content);
            if (!"HIDDEN".equals(current.visibility()) || !current.boardEnabled()
                    || !"VISIBLE".equals(current.parentVisibility())) {
                throw new BusinessException(409, "CONTENT_STATE_CHANGED", "内容已变化、已删除或所属帖子／板块不可见，请刷新后核查");
            }
            int changed = content.targetType() == ContentType.POST
                    ? management.restorePost(content.targetId(), now) : management.restoreComment(content.targetId(), now);
            if (changed != 1) throw new BusinessException(409, "CONTENT_STATE_CHANGED", "内容状态已变化，请刷新");
        } else if (management.comments(content.targetId(), action == ContentAction.OPEN_COMMENTS, now) == 0) {
            throw missing();
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ManagedContent inspectContent(long actorId, ContentRef content) {
        long boardId = lockForModeration(actorId, content);
        long postId = content.targetType() == ContentType.POST ? content.targetId() : posts.findCommentPost(content.targetId());
        var post = management.post(postId);
        var board = management.board(boardId);
        if (content.targetType() == ContentType.POST) {
            return new ManagedContent(ContentType.POST, post.id(), boardId, board.name(),
                    management.authorName(post.authorId()), post.title(), post.body(), post.visibility(),
                    board.enabled(), "VISIBLE", post.commentsEnabled(), post.createdAt());
        }
        var comment = management.comment(content.targetId());
        String body = comment.body();
        String label = body.substring(0, body.offsetByCodePoints(0, Math.min(120, body.codePointCount(0, body.length()))));
        return new ManagedContent(ContentType.COMMENT, comment.id(), boardId, board.name(),
                management.authorName(comment.authorId()), label, body, comment.visibility(), board.enabled(),
                post.visibility(), post.commentsEnabled(), comment.createdAt());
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
