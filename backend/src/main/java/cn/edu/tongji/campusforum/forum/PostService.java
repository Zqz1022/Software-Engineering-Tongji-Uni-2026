package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipReader;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.user.api.UserDirectory;
import java.time.Clock;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PostService {
    private final AccountPolicy accounts;
    private final BoardMapper boards;
    private final PostMapper posts;
    private final UserDirectory users;
    private final MembershipReader membership;
    private final Clock clock;

    public PostService(AccountPolicy accounts, BoardMapper boards, PostMapper posts,
            UserDirectory users, MembershipReader membership, Clock clock) {
        this.accounts = accounts;
        this.boards = boards;
        this.posts = posts;
        this.users = users;
        this.membership = membership;
        this.clock = clock;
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
        var authors = users.getBatch(ids);
        var memberships = membership.getBatch(ids, clock.instant());
        var items = rows.stream().map(row -> PostPage.PostSummary.from(row,
                authors.get(row.authorId()), memberships.get(row.authorId()))).toList();
        return new PostPage(items, query.page(), query.size(), total);
    }
}
