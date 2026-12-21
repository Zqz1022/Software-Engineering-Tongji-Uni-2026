package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.chat.api.ChatEvidence;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.ForumModeration;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.user.api.UserDirectory;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
public class ReportService {
    private final AccountPolicy accounts;
    private final ForumModeration forum;
    private final ChatEvidence chat;
    private final ReportMapper reports;
    private final ObjectMapper json;
    private final Clock clock;
    private final UserDirectory users;

    public ReportService(AccountPolicy accounts, ForumModeration forum, ChatEvidence chat,
            ReportMapper reports, ObjectMapper json, Clock clock, UserDirectory users) {
        this.accounts = accounts;
        this.forum = forum;
        this.chat = chat;
        this.reports = reports;
        this.json = json;
        this.clock = clock;
        this.users = users;
    }

    @Transactional
    public Report create(long actorId, ReportInput input) {
        // Serialize this reporter's submissions before any snapshot read; hold through evidence commit.
        // A concurrent request must see the preceding committed selection when checking overlap.
        accounts.lockUsers(Set.of(actorId));
        accounts.requireActive(actorId);
        input.validate();
        var now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        ReportMapper.NewReport row;
        if (input.targetType() == ReportInput.TargetType.MESSAGE) {
            var evidence = chat.snapshotReceived(actorId, input.messageIds());
            if (reports.hasPendingMessages(actorId, input.messageIds())) {
                throw new BusinessException(409, "REPORT_ALREADY_PENDING",
                        "所选私信中有消息已在你的待处理举报中，请调整选择后再提交。");
            }
            row = new ReportMapper.NewReport(actorId, input, evidence.senderId(), null, now);
            reports.insert(row);
            for (var message : evidence.messages()) {
                var snapshot = Map.of("id", message.id(), "conversationId", evidence.conversationId(),
                        "senderId", evidence.senderId(), "sequence", message.sequence(),
                        "body", message.body(), "createdAt", message.createdAt());
                reports.insertEvidence(row.id, message.id(), json.writeValueAsString(snapshot), now);
            }
        } else {
            var ref = new ForumModeration.ContentRef(
                    ForumModeration.ContentType.valueOf(input.targetType().name()), input.targetId());
            var evidence = forum.snapshotForReport(actorId, ref);
            if (reports.hasPendingContent(actorId, input.targetType().name(), input.targetId())) {
                String target = input.targetType() == ReportInput.TargetType.POST ? "这篇帖子" : "这条评论";
                throw new BusinessException(409, "REPORT_ALREADY_PENDING",
                        "你对" + target + "的举报仍待处理，请勿重复提交。");
            }
            row = new ReportMapper.NewReport(actorId, input, evidence.authorId(), evidence.boardId(), now);
            reports.insert(row);
            reports.insertEvidence(row.id, null, json.writeValueAsString(evidence), now);
        }
        return describe(actorId, reports.findOwn(actorId, row.id));
    }

    @Transactional(readOnly = true)
    public Report get(long actorId, long id) {
        return describe(actorId, findOwn(actorId, id));
    }

    @Transactional(readOnly = true)
    public ChatEvidence.MessageEvidence messages(long actorId, long id) {
        return selectedMessages(actorId, findOwn(actorId, id));
    }

    private Report findOwn(long actorId, long id) {
        accounts.requireActive(actorId);
        ReportInput.requireId(id);
        Report report = reports.findOwn(actorId, id);
        if (report == null) throw new BusinessException(404, "NOT_FOUND", "举报记录不存在");
        return report;
    }

    @Transactional(readOnly = true)
    public Report.Page list(long actorId, ReportQuery query) {
        accounts.requireActive(actorId);
        long total = reports.countOwn(actorId);
        return new Report.Page(query.offset() >= total ? List.of()
                : reports.listOwn(actorId, query.size(), query.offset()).stream().map(row -> describe(actorId, row)).toList(), query.page(), query.size(), total);
    }
    @Transactional
    public Report withdraw(long actorId, long id) {
        var report = lockOwn(actorId, id);
        if (reports.deleted(id)) throw missing();
        if (!"WITHDRAWN".equals(report.status())) {
            if (!"OPEN".equals(report.status())) {
                throw new BusinessException(409, "REPORT_ALREADY_RESOLVED", "举报已处理，无法撤回，请刷新查看处理结果");
            }
            reports.withdraw(id, clock.instant().truncatedTo(ChronoUnit.MILLIS));
        }
        return describe(actorId, reports.findOwn(actorId, id));
    }

    @Transactional
    public void delete(long actorId, long id) {
        var report = lockOwn(actorId, id);
        if ("OPEN".equals(report.status())) {
            throw new BusinessException(409, "REPORT_STILL_OPEN", "举报正在等待处理，请先撤回再删除记录");
        }
        reports.deleteOwn(id, clock.instant().truncatedTo(ChronoUnit.MILLIS));
    }

    private Report lockOwn(long actorId, long id) {
        accounts.lockUsers(Set.of(actorId));
        accounts.requireActive(actorId);
        ReportInput.requireId(id);
        var report = reports.lockOwn(actorId, id);
        if (report == null) throw missing();
        return report;
    }

    private Report describe(long actorId, Report report) {
        String authorName = users.get(report.targetAuthorId()).displayName();
        if ("MESSAGE".equals(report.targetType())) {
            // Reuse the recipient-only gateway; never reveal somebody else's conversation.
            try {
                var evidence = selectedMessages(actorId, report);
                var message = evidence.messages().getFirst();
                String body = message.body();
                String label = body.substring(0, body.offsetByCodePoints(0, Math.min(80, body.codePointCount(0, body.length()))));
                label += "等" + evidence.messages().size() + "条私信";
                return report.withTarget(authorName, label, "/chat/" + evidence.conversationId()
                        + "?reportId=" + report.id() + "#message-" + message.id());
            } catch (BusinessException failure) {
                if (failure.status() != 404) throw failure;
                return report.withTarget(authorName, "原消息已不可查看", null);
            }
        }
        var location = forum.locateForReport(actorId, new ForumModeration.ContentRef(
                ForumModeration.ContentType.valueOf(report.targetType()), report.targetId()));
        return report.withTarget(authorName, location.label(), location.url());
    }

    private ChatEvidence.MessageEvidence selectedMessages(long actorId, Report report) {
        if (!"MESSAGE".equals(report.targetType())) throw missing();
        var ids = reports.messageIds(report.id());
        if (ids.isEmpty()) throw missing();
        // Resolve the persisted selection, never a client-supplied set or the entire conversation.
        var evidence = chat.snapshotReceived(actorId, ids);
        return new ChatEvidence.MessageEvidence(evidence.conversationId(), evidence.senderId(),
                evidence.messages().stream().sorted(Comparator.comparingLong(ChatEvidence.EvidenceMessage::sequence)).toList());
    }

    private static BusinessException missing() {
        return new BusinessException(404, "NOT_FOUND", "举报记录不存在");
    }

}
