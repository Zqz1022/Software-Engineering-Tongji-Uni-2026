package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.chat.api.ChatAccess;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.PostMoved;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import cn.edu.tongji.campusforum.user.api.UserBasic;
import cn.edu.tongji.campusforum.user.api.UserDirectory;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PostService {
    private final AccountPolicy accounts;
    private final BoardMapper boards;
    private final PostMapper posts;
    private final UserDirectory users;
    private final MembershipReader membership;
    private final ChatAccess chat;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final ApplicationEventPublisher events;

    public PostService(AccountPolicy accounts, BoardMapper boards, PostMapper posts,
            UserDirectory users, MembershipReader membership, ChatAccess chat, Clock clock,
            TransactionTemplate transaction, ApplicationEventPublisher events) {
        this.accounts = accounts;
        this.boards = boards;
        this.posts = posts;
        this.users = users;
        this.membership = membership;
        this.chat = chat;
        this.clock = clock;
        this.transaction = transaction;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public PostPage list(long actorId, PostQuery query) {
        accounts.requireActive(actorId);
        if (query.boardId() != null && !boards.isEnabled(query.boardId())) {
            throw new BusinessException(404, "NOT_FOUND", "板块不存在或已停用");
        }

        long total = posts.count(query);
        if (query.offset() >= total) {
            return new PostPage(List.of(), query.page(), query.size(), total);
        }

        var rows = posts.findPage(query, query.offset());
        var ids = rows.stream().map(PostMapper.Row::authorId).collect(Collectors.toSet());
        var authors = publicAuthors(ids);
        var items = rows.stream().map(row -> PostPage.PostSummary.from(row, authors.get(row.authorId()))).toList();
        return new PostPage(items, query.page(), query.size(), total);
    }

    private Map<Long, PostPage.PublicUser> publicAuthors(Set<Long> ids) {
        var authors = users.getBatch(ids);
        var memberships = membership.getBatch(ids, clock.instant());
        return ids.stream().collect(Collectors.toMap(id -> id,
                id -> PostPage.PublicUser.from(authors.get(id), memberships.get(id))));
    }

    @Transactional(readOnly = true)
    public CommentPage listComments(long actorId, long postId, PageQuery query) {
        accounts.requireActive(actorId);
        validatePostId(postId);
        Long total = posts.countVisibleComments(postId);
        if (total == null) throw notFound();
        if (query.offset() >= total) {
            return new CommentPage(List.of(), query.page(), query.size(), total);
        }

        var rows = posts.findComments(postId, query.size(), query.offset());
        var authors = publicAuthors(rows.stream().map(PostMapper.CommentRow::authorId).collect(Collectors.toSet()));
        var items = rows.stream().map(row -> {
            boolean own = actorId == row.authorId();
            return new CommentPage.Comment(row.id(), postId, row.body(), authors.get(row.authorId()),
                    row.createdAt(), own, !own);
        }).toList();
        return new CommentPage(items, query.page(), query.size(), total);
    }

    public CommentPage.Comment createComment(long actorId, long postId, CommentInput input) {
        return writeAs(actorId, author -> {
            validatePostId(postId);
            Long boardId = posts.lockCommentBoard(postId);
            if (boardId == null) throw notFound();
            // Recheck board membership and visibility under the parent lock, including after a move.
            Boolean enabled = posts.lockCommentsEnabled(postId, boardId);
            if (enabled == null) throw notFound();
            if (!enabled) throw new BusinessException(409, "COMMENTS_CLOSED", "该帖已关闭评论");
            input.validate();

            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            var comment = new PostMapper.NewComment(postId, actorId, input.body(), now);
            posts.insertComment(comment);
            var user = PostPage.PublicUser.from(author, membership.get(actorId, now));
            return new CommentPage.Comment(comment.id, postId, input.body(), user, now, true, false);
        });
    }

    public void deletePost(long actorId, long postId) {
        writeAs(actorId, author -> {
            validatePostId(postId);
            requireAuthor(actorId, posts.lockPostAuthor(postId));
            posts.softDeletePost(postId, clock.instant().truncatedTo(ChronoUnit.MILLIS));
            return null;
        });
    }

    public void deleteComment(long actorId, long commentId) {
        writeAs(actorId, author -> {
            if (commentId < 1 || commentId > PageQuery.MAX_SAFE_INTEGER) {
                throw new BusinessException(400, "INVALID_REQUEST", "评论编号不正确");
            }
            // A known comment remains deletable by its author even if the parent is unavailable.
            requireAuthor(actorId, posts.lockCommentAuthor(commentId));
            posts.softDeleteComment(commentId, clock.instant().truncatedTo(ChronoUnit.MILLIS));
            return null;
        });
    }

    private static void requireAuthor(long actorId, Long authorId) {
        if (authorId == null) throw new BusinessException(404, "NOT_FOUND", "内容不存在");
        if (authorId != actorId) throw new BusinessException(403, "FORBIDDEN", "只能删除本人发布的内容");
    }

    private <T> T writeAs(long actorId, Function<UserBasic, T> action) {
        // Retry only transient database failures after rollback, never a lost HTTP response.
        for (int attempt = 1; ; attempt++) {
            try {
                return transaction.execute(status -> {
                    var author = accounts.lockUsers(Set.of(actorId)).get(actorId);
                    accounts.requireActive(actorId);
                    return action.apply(author);
                });
            } catch (TransientDataAccessException failure) {
                if (attempt == 3) throw failure;
            }
        }
    }

    public Post create(long actorId, PostInput input) {
        return writeAs(actorId, author -> {
            input.validate();
            if (boards.lockEnabled(input.boardId()) == null) {
                throw new BusinessException(404, "NOT_FOUND", "板块不存在或已停用");
            }
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            var post = new PostMapper.NewPost(actorId, input, now);
            posts.insert(post);
            return detail(actorId, post.id, now);
        });
    }

    @Transactional(readOnly = true)
    public Post get(long actorId, long postId) {
        accounts.requireActive(actorId);
        validatePostId(postId);
        return detail(actorId, postId, clock.instant());
    }

    public Post update(long actorId, long postId, PostInput input) {
        return writeAs(actorId, author -> {
            validatePostId(postId);
            input.validate();
            // Discover the lock set first. Recheck the original board and visibility under the post lock.
            Long source = posts.findBoardId(postId);
            if (source == null) throw notFound();
            long target = input.boardId();
            if (boards.lockEnabled(Math.min(source, target)) == null
                    || (source != target && boards.lockEnabled(Math.max(source, target)) == null)) {
                throw new BusinessException(404, "NOT_FOUND", "帖子不可见或板块已停用");
            }
            Long owner = posts.lockVisibleAuthor(postId, source);
            if (owner == null) throw notFound();
            if (owner != author.id()) {
                throw new BusinessException(403, "FORBIDDEN", "只能编辑本人发布的帖子");
            }

            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            posts.update(postId, input, now);
            if (source != target) events.publishEvent(new PostMoved(postId, target));
            return detail(actorId, postId, now);
        });
    }

    private static void validatePostId(long postId) {
        if (postId < 1 || postId > PageQuery.MAX_SAFE_INTEGER) {
            throw new BusinessException(400, "INVALID_REQUEST", "帖子编号不正确");
        }
    }

    private static BusinessException notFound() {
        return new BusinessException(404, "NOT_FOUND", "帖子不存在或不可见");
    }

    private Post detail(long actorId, long postId, Instant now) {
        var row = posts.findVisible(postId);
        if (row == null) throw notFound();
        boolean own = actorId == row.authorId();
        var permissions = new Post.Permissions(own, own, row.commentsEnabled(), !own,
                chat.canOpen(actorId, row.authorId()));
        var summary = PostPage.PostSummary.from(row, PostPage.PublicUser.from(
                users.get(row.authorId()), membership.get(row.authorId(), now)));
        return Post.from(summary, row.body(), permissions);
    }
}
