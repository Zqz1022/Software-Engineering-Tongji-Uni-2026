package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.Campus;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;

record PostInput(String title, String body, Long boardId, Campus campus) {
    // Jackson otherwise truncates fractional numbers when binding them to Long.
    @JsonCreator
    static PostInput read(@JsonProperty("title") String title, @JsonProperty("body") String body,
            @JsonProperty("boardId") JsonNode boardId, @JsonProperty("campus") String campus) {
        Long id = boardId != null && boardId.isIntegralNumber() && boardId.canConvertToLong()
                ? boardId.longValue() : null;
        return new PostInput(title, body, id, campus == null ? null : Campus.valueOf(campus));
    }

    PostInput {
        if (title != null) {
            int first = 0;
            int last = title.length();
            while (first < last && space(title.charAt(first))) first++;
            while (last > first && space(title.charAt(last - 1))) last--;
            title = title.substring(first, last);
        }
    }

    // Match String.trim() in the browser, including non-breaking spaces and BOM.
    private static boolean space(int c) {
        return Character.isSpaceChar(c) || (c >= '\t' && c <= '\r') || c == '\uFEFF';
    }

    void validate() {
        if (title == null || title.isEmpty() || title.codePointCount(0, title.length()) > 120) {
            throw new BusinessException(400, "INVALID_REQUEST", "标题须为 1–120 个字");
        }
        if (body == null || body.codePointCount(0, body.length()) > 20000
                || body.codePoints().allMatch(PostInput::space)) {
            throw new BusinessException(400, "INVALID_REQUEST", "正文不能为空或超过 20000 个字");
        }
        if (boardId == null || boardId < 1 || boardId > 9007199254740991L || campus == null) {
            throw new BusinessException(400, "INVALID_REQUEST", "请选择有效的板块和校区");
        }
    }
}
