package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.util.List;
import java.util.ArrayList;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;

public record ReportInput(TargetType targetType, Long targetId, String reason, List<Long> messageIds) {
    public enum TargetType { POST, COMMENT, MESSAGE }
    static final long MAX_ID = 9007199254740991L;

    // Distinguish an omitted optional array from an explicitly null or malformed array.
    @JsonCreator
    public static ReportInput fromJson(@JsonProperty("targetType") TargetType targetType,
            @JsonProperty("targetId") Long targetId, @JsonProperty("reason") String reason,
            @JsonProperty("messageIds") JsonNode ids) {
        List<Long> selected = null;
        if (ids != null) {
            if (!ids.isArray() || ids.isEmpty() || ids.size() > 20) throw invalid();
            selected = new ArrayList<>();
            for (JsonNode id : ids) {
                if (!id.isIntegralNumber() || !id.canConvertToLong()) throw invalid();
                selected.add(id.asLong());
            }
        }
        return new ReportInput(targetType, targetId, reason, selected);
    }

    void validate() {
        requireId(targetId);
        if (targetType == null || reason == null || reason.codePointCount(0, reason.length()) > 1000
                || reason.codePoints().allMatch(c -> Character.isSpaceChar(c)
                    || (c >= '\t' && c <= '\r') || c == '\uFEFF')) throw invalid();
        if (targetType == TargetType.MESSAGE) {
            if (messageIds == null || messageIds.isEmpty() || messageIds.size() > 20
                    || messageIds.stream().distinct().count() != messageIds.size()
                    || !messageIds.contains(targetId)) throw invalid();
            messageIds.forEach(ReportInput::requireId);
        } else if (messageIds != null) throw invalid();
    }

    static void requireId(Long id) {
        if (id == null || id < 1 || id > MAX_ID) throw invalid();
    }

    private static BusinessException invalid() {
        return new BusinessException(400, "INVALID_REQUEST", "请填写 1—1000 字举报原因，并选择有效的举报对象与证据");
    }
}
