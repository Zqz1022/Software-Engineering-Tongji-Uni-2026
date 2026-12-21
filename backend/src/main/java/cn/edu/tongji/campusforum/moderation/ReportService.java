package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.chat.api.ChatEvidence;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.ForumModeration;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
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

    public ReportService(AccountPolicy accounts, ForumModeration forum, ChatEvidence chat,
            ReportMapper reports, ObjectMapper json, Clock clock) {
        this.accounts = accounts;
        this.forum = forum;
        this.chat = chat;
        this.reports = reports;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public Report create(long actorId, ReportInput input) {
        accounts.lockUsers(Set.of(actorId));
        accounts.requireActive(actorId);
        input.validate();
        var now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        ReportMapper.NewReport row;
        if (input.targetType() == ReportInput.TargetType.MESSAGE) {
            var evidence = chat.snapshotReceived(actorId, input.messageIds());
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
            row = new ReportMapper.NewReport(actorId, input, evidence.authorId(), evidence.boardId(), now);
            reports.insert(row);
            reports.insertEvidence(row.id, null, json.writeValueAsString(evidence), now);
        }
        return describe(actorId, reports.findOwn(actorId, row.id));
    }

    @Transactional(readOnly = true)
    public Report get(long actorId, long id) {
        accounts.requireActive(actorId);
        ReportInput.requireId(id);
        Report report = reports.findOwn(actorId, id);
        if (report == null) throw new BusinessException(404, "NOT_FOUND", "举报记录不存在");
        return describe(actorId, report);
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
        if ("MESSAGE".equals(report.targetType())) {
            // Reuse the recipient-only gateway; never reveal somebody else's conversation.
            try {
                var evidence = chat.snapshotReceived(actorId, List.of(report.targetId()));
                var message = evidence.messages().getFirst();
                String body = message.body();
                String label = body.substring(0, body.offsetByCodePoints(0, Math.min(80, body.codePointCount(0, body.length()))));
                return report.withTarget(label, "/chat/" + evidence.conversationId()
                        + "?messageSequence=" + message.sequence() + "#message-" + message.id());
            } catch (BusinessException failure) {
                if (failure.status() != 404) throw failure;
                return report.withTarget("原消息已不可查看", null);
            }
        }
        var location = forum.locateForReport(actorId, new ForumModeration.ContentRef(
                ForumModeration.ContentType.valueOf(report.targetType()), report.targetId()));
        return report.withTarget(location.label(), location.url());
    }

    private static BusinessException missing() {
        return new BusinessException(404, "NOT_FOUND", "举报记录不存在");
    }

}
