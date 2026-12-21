package cn.edu.tongji.campusforum.moderation;

import com.fasterxml.jackson.annotation.JsonIgnore;
import cn.edu.tongji.campusforum.common.ActionReason;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.forum.api.ForumModeration;
import java.time.Instant;
import java.util.List;
import org.springframework.util.MultiValueMap;

public final class ModerationModels {
    private ModerationModels() {}
    public record QueueItem(long id, String targetType, long targetId, String status,
            Instant createdAt, Instant resolvedAt, String outcome, long reporterId,
            Long boardId, Long assignedAdminId, String targetAuthorName) {}
    public record Queue(List<QueueItem> items, long page, int size, long total) {}
    public record Detail(long id, String targetType, long targetId, String reason, String status,
            Instant createdAt, Instant resolvedAt, String outcome, String resolutionReason,
            long reporterId, Long boardId, Long assignedAdminId, Instant withdrawnAt,
            @JsonIgnore long targetAuthorId, String targetAuthorName, String targetLabel, String targetUrl) {
        Detail withLocation(ForumModeration.ContentLocation location) {
            return new Detail(id, targetType, targetId, reason, status, createdAt, resolvedAt,
                    outcome, resolutionReason, reporterId, boardId, assignedAdminId, withdrawnAt,
                    targetAuthorId, targetAuthorName, location.label(), location.url());
        }
        Report asReport() {
            return new Report(id, targetType, targetId, reason, status, createdAt, resolvedAt,
                    outcome, resolutionReason, withdrawnAt, targetLabel, targetUrl, targetAuthorId, targetAuthorName);
        }
        ForumModeration.ContentRef content() {
            return new ForumModeration.ContentRef(ForumModeration.ContentType.valueOf(targetType), targetId);
        }
    }
    // US-16 only exposes public evidence; private evidence remains closed until US-17.
    public record Evidence(Detail report, List<Object> messages, String contentSnapshot) {}
    public enum ResolutionAction { HIDE_CONTENT, RESTRICT_ACCOUNT, NO_ACTION, DISMISS }
    public record Resolution(ResolutionAction action, String reason) {
        void validate() {
            ActionReason.validate(reason);
            if (action == null || action == ResolutionAction.RESTRICT_ACCOUNT) throw invalid();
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
            if (values != null && (values.size() != 1 || !List.of("OPEN", "RESOLVED", "REJECTED", "WITHDRAWN").contains(values.getFirst()))) throw invalid();
            return new Query(ReportQuery.parse(params), values == null ? null : values.getFirst());
        }
    }
    private static BusinessException invalid() {
        return new BusinessException(400, "INVALID_REQUEST", "处理操作或筛选条件不正确");
    }
}
