package cn.edu.tongji.campusforum.forum;

final class ForumText {
    private ForumText() {}

    // Match String.trim() in the browser, including non-breaking spaces and BOM.
    static boolean space(int c) {
        return Character.isSpaceChar(c) || (c >= '\t' && c <= '\r') || c == '\uFEFF';
    }

    static boolean validBody(String body, int limit) {
        return body != null && body.codePointCount(0, body.length()) <= limit
                && !body.codePoints().allMatch(ForumText::space);
    }
}
