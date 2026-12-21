package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.ActionReason;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.ForumModeration;
import java.time.Instant;
import java.util.List;
import org.springframework.util.MultiValueMap;

public final class ModerationModels {
    private ModerationModels() {}
    public record Target(String targetType, long targetId, long boardId, String targetAuthorName,
            String status, long reportCount, long pendingCount, Instant firstReportedAt, Instant lastReportedAt) {}
    public record Queue(List<Target> items, long page, int size, long total) {}
    public record Reason(long id, String reason, String status, Instant createdAt, String contentSnapshot,
            String outcome, String resolutionReason, Instant resolvedAt) {}
    public record Evidence(Target target, String targetLabel, String targetUrl, List<Reason> reports) {}
    // Internal rows only. WITHDRAWN rows are never returned by the management mapper.
    record Row(long id, String reason, String status, Instant createdAt, String outcome,
            String resolutionReason, Instant resolvedAt, long targetAuthorId, long boardId,
            String targetAuthorName, Long resolutionAuditId) {}
    public enum ResolutionAction { HIDE_CONTENT, DISMISS }
    public record Resolution(ResolutionAction action, String reason, List<Long> reportIds) {
        void validate() {
            ActionReason.validate(reason);
            if (action == null || reportIds == null || reportIds.isEmpty()
                    || reportIds.stream().distinct().count() != reportIds.size()) throw invalid();
            reportIds.forEach(ReportInput::requireId);
        }
    }
    public record ContentInput(ForumModeration.ContentType targetType, Long targetId,
            ForumModeration.ContentAction action, String reason) {
        void validate() {
            ReportInput.requireId(targetId);
            ActionReason.validate(reason);
            if (targetType == null || action == null
                    || (targetType == ForumModeration.ContentType.COMMENT && action != ForumModeration.ContentAction.HIDE)) throw invalid();
        }
        ForumModeration.ContentRef content() { return new ForumModeration.ContentRef(targetType, targetId); }
    }
    record Query(ReportQuery pagination, String status) {
        static Query parse(MultiValueMap<String,String> params) {
            var values = params.get("status");
            if (values != null && (values.size() != 1 || !List.of("OPEN", "RESOLVED", "REJECTED").contains(values.getFirst()))) throw invalid();
            return new Query(ReportQuery.parse(params), values == null ? null : values.getFirst());
        }
    }
    private static BusinessException invalid() {
        return new BusinessException(400, "INVALID_REQUEST", "处理操作、举报集合或筛选条件不正确");
    }
}
