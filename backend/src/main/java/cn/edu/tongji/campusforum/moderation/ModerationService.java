package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.ForumModeration;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.moderation.ModerationModels.*;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@Service
public class ModerationService {
    private static final Logger LOG = LoggerFactory.getLogger(ModerationService.class);
    private final AccountPolicy accounts;
    private final ForumModeration forum;
    private final ModerationMapper reports;
    private final AuditWriter audits;
    private final TransactionTemplate transaction;
    private final ObjectMapper json;
    private final Clock clock;

    public ModerationService(AccountPolicy accounts, ForumModeration forum, ModerationMapper reports,
            AuditWriter audits, TransactionTemplate transaction, ObjectMapper json, Clock clock) {
        this.accounts=accounts; this.forum=forum; this.reports=reports; this.audits=audits;
        this.transaction=transaction; this.json=json; this.clock=clock;
    }

    public Queue list(long actorId, Query query) {
        return execute(actorId, "LIST_REPORTS", null, () -> {
            accounts.lockUsers(Set.of(actorId));
            var permissions = accounts.permissions(actorId);
            if (!permissions.canModerate()) throw forbidden();
            long total = reports.count(actorId, permissions.administrator(), query);
            var page = query.pagination();
            return new Queue(page.offset() >= total ? List.of()
                    : reports.list(actorId, permissions.administrator(), query, page.offset()),
                    page.page(), page.size(), total);
        });
    }

    public Evidence evidence(long actorId, long id) {
        return execute(actorId, "VIEW_REPORT_EVIDENCE", id, () -> {
            var report = lockPublic(actorId, id);
            var snapshots = reports.publicSnapshots(id);
            if (snapshots.size() != 1) throw new IllegalStateException("Public report must have one snapshot");
            var snapshot = json.readValue(snapshots.getFirst(), ForumModeration.PublicEvidence.class);
            audits.append(actorId, "VIEW_REPORT_EVIDENCE", "REPORT", Long.toString(id), "核查授权板块公开举报");
            return new Evidence(describe(actorId, report), List.of(), snapshot.text());
        });
    }

    public Report resolve(long actorId, long id, Resolution input) {
        input.validate();
        return execute(actorId, "RESOLVE_REPORT", id, () -> {
            var report = lockPublic(actorId, id);
            if (!"OPEN".equals(report.status())) {
                if (("RESOLVED".equals(report.status()) || "REJECTED".equals(report.status()))
                        && input.action().name().equals(report.outcome()) && input.reason().equals(report.resolutionReason())) {
                    return describe(actorId, report).asReport();
                }
                throw resolved();
            }
            if (input.action() == ResolutionAction.HIDE_CONTENT) {
                // Content locks were acquired before the report lock; this call reuses them.
                forum.applyAction(actorId, report.content(), ForumModeration.ContentAction.HIDE, input.reason());
            }
            String status = input.action() == ResolutionAction.DISMISS ? "REJECTED" : "RESOLVED";
            if (reports.resolve(id, actorId, status, input.action().name(), input.reason(),
                    clock.instant().truncatedTo(ChronoUnit.MILLIS)) != 1) throw resolved();
            audits.append(actorId, "RESOLVE_REPORT_" + input.action().name(), "REPORT", Long.toString(id), input.reason());
            return describe(actorId, reports.detail(id)).asReport();
        });
    }

    public AuditWriter.Audit moderate(long actorId, ContentInput input) {
        input.validate();
        return execute(actorId, "CONTENT_" + input.action(), input.targetId(), () -> {
            accounts.lockUsers(Set.of(actorId));
            forum.applyAction(actorId, input.content(), input.action(), input.reason());
            return audits.append(actorId, input.action().name(), input.targetType().name(),
                    Long.toString(input.targetId()), input.reason());
        });
    }

    private Detail lockPublic(long actorId, long id) {
        ReportInput.requireId(id);
        accounts.lockUsers(Set.of(actorId));
        var permissions = accounts.permissions(actorId);
        if (!permissions.canModerate()) throw forbidden();
        var metadata = reports.find(id);
        if (metadata == null) throw new BusinessException(404, "NOT_FOUND", "举报记录不存在");
        // No private reasons, snapshots, or private resolution, even for administrators in US-16.
        if ("MESSAGE".equals(metadata.targetType())) throw forbidden();
        var ref = new ForumModeration.ContentRef(ForumModeration.ContentType.valueOf(metadata.targetType()), metadata.targetId());
        long boardId = forum.lockForModeration(actorId, ref);
        if (reports.lock(id) == null) throw new BusinessException(404, "NOT_FOUND", "举报记录不存在");
        var report = reports.detail(id);
        if (report.boardId() == null || report.boardId() != boardId) {
            throw new IllegalStateException("Report scope is inconsistent with locked content");
        }
        return report;
    }

    private Detail describe(long actorId, Detail report) {
        return report.withLocation(forum.locateForReport(actorId, report.content()));
    }
    private <T> T execute(long actorId, String action, Long targetId, Supplier<T> task) {
        for (int attempt=0; ; attempt++) {
            try { return transaction.execute(status -> task.get()); }
            catch (TransientDataAccessException failure) { if (attempt == 2) throw failure; }
            catch (BusinessException failure) {
                LOG.info("Moderation request rejected: actor={}, action={}, target={}, code={}",
                        actorId, action, targetId, failure.code());
                throw failure;
            }
        }
    }
    private static BusinessException forbidden() {
        return new BusinessException(403, "FORBIDDEN", "没有查看或处理此举报的权限");
    }
    private static BusinessException resolved() {
        return new BusinessException(409, "REPORT_ALREADY_RESOLVED", "举报已撤回或已处理，请刷新查看最新状态");
    }
}
