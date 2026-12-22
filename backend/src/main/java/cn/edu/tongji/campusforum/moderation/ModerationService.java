package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.ForumModeration;
import cn.edu.tongji.campusforum.forum.api.ForumModeration.ContentRef;
import cn.edu.tongji.campusforum.notifications.api.SystemNotifications;
import cn.edu.tongji.campusforum.user.api.AccountPolicy;
import cn.edu.tongji.campusforum.moderation.ModerationModels.*;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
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
    private final AuditMapper auditRecords;
    private final SystemNotifications notifications;
    private final TransactionTemplate transaction;
    private final ObjectMapper json;
    private final Clock clock;

    public ModerationService(AccountPolicy accounts, ForumModeration forum, ModerationMapper reports,
            AuditWriter audits, AuditMapper auditRecords, SystemNotifications notifications, TransactionTemplate transaction, ObjectMapper json, Clock clock) {
        this.accounts=accounts; this.forum=forum; this.reports=reports; this.audits=audits;
        this.notifications=notifications; this.transaction=transaction; this.json=json; this.clock=clock;
        this.auditRecords=auditRecords;
    }

    public Queue list(long actorId, Query query) {
        return execute(actorId,"LIST_REPORT_TARGETS",null,() -> Set.of(actorId), lockedIds -> {
            var permissions=accounts.permissions(actorId);
            if (!permissions.canModerate()) throw forbidden();
            long total=reports.count(actorId,permissions.administrator(),query);
            var page=query.pagination();
            return new Queue(page.offset() >= total ? List.of()
                    : reports.list(actorId,permissions.administrator(),query,page.offset()),page.page(),page.size(),total);
        });
    }

    public Evidence evidence(long actorId, ContentRef ref) {
        validate(ref);
        return execute(actorId,"VIEW_REPORT_EVIDENCE",ref.targetId(),() -> Set.of(actorId),lockedIds -> {
            var rows=lockPublic(actorId,ref);
            if (rows.isEmpty()) throw missing();
            audits.append(actorId,"VIEW_REPORT_EVIDENCE",ref.targetType().name(),Long.toString(ref.targetId()),"核查授权板块公开举报");
            return describe(actorId,ref,rows);
        });
    }

    public Evidence resolve(long actorId, ContentRef ref, Resolution input) {
        validate(ref);
        input.validate();
        // Discovery is outside the transaction on each attempt. Actor and notification recipient
        // must both be locked before content locks, including when the recipient is restricted.
        return execute(actorId,"RESOLVE_REPORT_TARGET",ref.targetId(),() -> {
            Long authorId=reports.authorId(ref.targetType().name(),ref.targetId());
            return authorId==null ? Set.of(actorId) : Set.copyOf(List.of(actorId,authorId));
        },lockedIds -> {
            var rows=lockPublic(actorId,ref);
            if (!rows.isEmpty() && !lockedIds.contains(rows.getFirst().targetAuthorId()))
                throw new ConcurrencyFailureException("New report arrived during lock discovery");
            var ids=input.reportIds().stream().sorted().toList();
            var selected=rows.stream().filter(row -> ids.contains(row.id())).toList();
            // Only an exact replay of an already committed batch is idempotent.
            if (selected.size()==ids.size() && selected.stream().allMatch(row ->
                    input.action().name().equals(row.outcome()) && input.reason().equals(row.resolutionReason())
                    && row.resolutionAuditId()!=null && !"OPEN".equals(row.status()))) {
                long auditId=selected.getFirst().resolutionAuditId();
                if (selected.stream().allMatch(row -> row.resolutionAuditId()==auditId)
                        && reports.resolvedBatch(auditId).equals(ids)) return describe(actorId,ref,rows);
            }
            var pending=rows.stream().filter(row -> "OPEN".equals(row.status())).map(Row::id).sorted().toList();
            if (!pending.equals(ids)) throw changed();
            long recipientId=rows.getFirst().targetAuthorId();
            String label=labelForNotification(snapshot(selected.getFirst()));
            if (input.action()==ResolutionAction.HIDE_CONTENT)
                forum.applyAction(actorId,ref,ForumModeration.ContentAction.HIDE,input.reason());
            var audit=audits.append(actorId,"RESOLVE_REPORT_"+input.action(),ref.targetType().name(),Long.toString(ref.targetId()),input.reason());
            String status=input.action()==ResolutionAction.DISMISS ? "REJECTED" : "RESOLVED";
            if (reports.resolve(ids,actorId,status,input.action().name(),input.reason(),
                    clock.instant().truncatedTo(ChronoUnit.MILLIS),audit.id())!=ids.size()) throw changed();
            if (input.action()==ResolutionAction.HIDE_CONTENT)
                notifications.reportUpheld(recipientId,audit.id(),ref.targetType().name(),ref.targetId(),label,input.reason());
            return describe(actorId,ref,reports.lockTarget(ref.targetType().name(),ref.targetId()));
        });
    }

    public AuditWriter.Audit moderate(long actorId, ContentInput input) {
        input.validate();
        return execute(actorId,"CONTENT_"+input.action(),input.targetId(),() -> Set.of(actorId),lockedIds -> {
            if (input.action() == ForumModeration.ContentAction.RESTORE) {
                forum.lockForModeration(actorId, input.content());
                var previous = auditRecords.latestVisibility(input.targetType().name(), input.targetId());
                if (!isHide(previous) || previous.id() != input.expectedHideAuditId())
                    throw new BusinessException(409,"CONTENT_STATE_CHANGED","隐藏操作已变化，请刷新核查后再恢复");
            }
            forum.applyAction(actorId,input.content(),input.action(),input.reason());
            return audits.append(actorId,input.action().name(),input.targetType().name(),Long.toString(input.targetId()),input.reason());
        });
    }

    public ActivityPage activities(long actorId, ActivityQuery query) {
        return execute(actorId,"LIST_CONTENT_ACTIONS",query.targetId(),() -> Set.of(actorId), lockedIds -> {
            var permissions = accounts.permissions(actorId);
            if (!permissions.canModerate()) throw forbidden();
            if (query.targetId() != null)
                forum.lockForModeration(actorId, new ContentRef(ForumModeration.ContentType.valueOf(query.targetType()),query.targetId()));
            long total = auditRecords.countActivities(actorId, permissions.administrator(), query);
            var page = query.pagination();
            return new ActivityPage(page.offset() >= total ? List.of()
                    : auditRecords.activities(actorId, permissions.administrator(), query, page.offset()),page.page(),page.size(),total);
        });
    }

    public ContentDetail inspect(long actorId, ContentRef ref) {
        validate(ref);
        return execute(actorId,"VIEW_MANAGED_CONTENT",ref.targetId(),() -> Set.of(actorId),lockedIds -> {
            var current = forum.inspectContent(actorId, ref);
            var previous = auditRecords.latestVisibility(ref.targetType().name(),ref.targetId());
            String blocked = "DELETED".equals(current.visibility()) ? "内容已删除，不能恢复展示。"
                    : !"HIDDEN".equals(current.visibility()) ? "此内容当前未被隐藏。"
                    : !current.boardEnabled() ? "所属板块已停用，暂不能恢复展示。"
                    : !"VISIBLE".equals(current.parentVisibility()) ? "所属帖子不可见，请先恢复帖子；已删除的帖子不能恢复。"
                    : !isHide(previous) ? "缺少可关联的隐藏记录，不能恢复展示。" : null;
            return new ContentDetail(current,isHide(previous) ? previous.id() : null,blocked==null,blocked,
                    forum.locateForReport(actorId,ref).url());
        });
    }

    private static boolean isHide(AuditWriter.Audit audit) {
        return audit != null && (audit.action().equals("HIDE") || audit.action().equals("RESOLVE_REPORT_HIDE_CONTENT"));
    }

    private List<Row> lockPublic(long actorId, ContentRef ref) {
        if (!accounts.permissions(actorId).canModerate()) throw forbidden();
        long boardId=forum.lockForModeration(actorId,ref);
        var rows=reports.lockTarget(ref.targetType().name(),ref.targetId());
        if (rows.stream().anyMatch(row -> row.boardId()!=boardId))
            throw new IllegalStateException("Report scope differs from locked content");
        return rows;
    }
    private Evidence describe(long actorId, ContentRef ref, List<Row> rows) {
        var location=forum.locateForReport(actorId,ref);
        long pending=rows.stream().filter(row -> "OPEN".equals(row.status())).count();
        String status=pending>0 ? "OPEN" : rows.stream().anyMatch(row -> "RESOLVED".equals(row.status())) ? "RESOLVED" : "REJECTED";
        var first=rows.getFirst();
        var target=new Target(ref.targetType().name(),ref.targetId(),first.boardId(),first.targetAuthorName(),status,
                rows.size(),pending,rows.stream().map(Row::createdAt).min(Comparator.naturalOrder()).orElseThrow(),
                rows.stream().map(Row::createdAt).max(Comparator.naturalOrder()).orElseThrow());
        var reasons=rows.stream().sorted(Comparator.comparing((Row row) -> !"OPEN".equals(row.status()))
                .thenComparing(Row::createdAt).thenComparingLong(Row::id)).map(row ->
                    new Reason(row.id(),row.reason(),row.status(),row.createdAt(),snapshot(row).text(),
                            row.outcome(),row.resolutionReason(),row.resolvedAt())).toList();
        return new Evidence(target,location.label(),location.url(),reasons);
    }
    private ForumModeration.PublicEvidence snapshot(Row row) {
        var snapshots=reports.publicSnapshots(row.id());
        if (snapshots.size()!=1) throw new IllegalStateException("Public report must have one snapshot");
        return json.readValue(snapshots.getFirst(),ForumModeration.PublicEvidence.class);
    }
    private String labelForNotification(ForumModeration.PublicEvidence evidence) {
        String label=evidence.targetType()==ForumModeration.ContentType.POST
                ? evidence.text().split("\\n",2)[0] : evidence.text();
        return label.substring(0,label.offsetByCodePoints(0,Math.min(120,label.codePointCount(0,label.length()))));
    }
    private <T> T execute(long actorId,String action,Long targetId,Supplier<Set<Long>> discover,Function<Set<Long>,T> task) {
        for (int attempt=0; ; attempt++) {
            try {
                Set<Long> lockedIds=discover.get();
                return transaction.execute(status -> {
                    accounts.lockUsers(lockedIds);
                    return task.apply(lockedIds);
                });
            } catch (TransientDataAccessException failure) { if (attempt==2) throw failure; }
            catch (BusinessException failure) {
                LOG.info("Moderation request rejected: actor={}, action={}, target={}, code={}",actorId,action,targetId,failure.code());
                throw failure;
            }
        }
    }
    private static void validate(ContentRef ref) {
        ReportInput.requireId(ref.targetId());
        if (ref.targetType()==null) throw new BusinessException(400,"INVALID_REQUEST","举报对象不正确");
    }
    private static BusinessException forbidden() { return new BusinessException(403,"FORBIDDEN","没有查看或处理此举报对象的权限"); }
    private static BusinessException missing() { return new BusinessException(404,"NOT_FOUND","没有可查看的举报"); }
    private static BusinessException changed() { return new BusinessException(409,"REPORT_SET_CHANGED","待处理举报已变化，请刷新核查后再处理"); }
}
