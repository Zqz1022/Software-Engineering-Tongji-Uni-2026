package cn.edu.tongji.campusforum.forum;

final class ForumText {
    private ForumText() {}

    // Match String.trim() in the browser, including non-breaking spaces and BOM.
    private static boolean space(int c) {
        return Character.isSpaceChar(c) || (c >= '\t' && c <= '\r') || c == '\uFEFF';
    }

    static String trim(String text) {
        int first = 0;
        int last = text.length();
        while (first < last && space(text.charAt(first))) first++;
        while (last > first && space(text.charAt(last - 1))) last--;
        return text.substring(first, last);
    }

    static boolean validBody(String body, int limit) {
        return body != null && body.codePointCount(0, body.length()) <= limit
                && !body.codePoints().allMatch(ForumText::space);
    }
}
