package cn.edu.tongji.campusforum.common;

public final class ActionReason {
    private ActionReason() {}
    public static void validate(String reason) {
        if (reason == null || reason.codePointCount(0, reason.length()) > 1000
                || reason.codePoints().allMatch(c -> Character.isSpaceChar(c)
                    || (c >= '\t' && c <= '\r') || c == '\uFEFF')) {
            throw new BusinessException(400, "INVALID_REQUEST", "请填写 1—1000 字处理理由");
        }
    }
}
