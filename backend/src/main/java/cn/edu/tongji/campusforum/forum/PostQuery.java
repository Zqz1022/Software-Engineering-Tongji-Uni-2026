package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.Campus;
import org.springframework.util.MultiValueMap;

record PostQuery(long page, int size, Long boardId, Campus campus, String keyword) {
    private static final long MAX_SAFE_INTEGER = 9007199254740991L;

    static PostQuery parse(MultiValueMap<String, String> params) {
        String page = single(params, "page");
        String size = single(params, "size");
        String board = single(params, "boardId");
        String campus = single(params, "campus");
        String keyword = single(params, "keyword");
        if (keyword != null) {
            keyword = keyword.replaceAll("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$", "");
            int length = keyword.codePointCount(0, keyword.length());
            if (length < 1 || length > 100) throw invalid();
        }
        try {
            return new PostQuery(page == null ? 1 : positive(page, MAX_SAFE_INTEGER),
                    size == null ? 20 : (int) positive(size, 100),
                    board == null ? null : positive(board, MAX_SAFE_INTEGER),
                    campus == null ? null : Campus.valueOf(campus), keyword);
        } catch (IllegalArgumentException invalidValue) {
            throw invalid();
        }
    }

    private static String single(MultiValueMap<String, String> params, String name) {
        var values = params.get(name);
        if (values == null) return null;
        if (values.size() != 1 || values.getFirst() == null) throw invalid();
        return values.getFirst();
    }

    private static long positive(String value, long max) {
        long number = Long.parseLong(value);
        if (number < 1 || number > max) throw invalid();
        return number;
    }

    private static BusinessException invalid() {
        return new BusinessException(400, "INVALID_REQUEST", "帖子列表查询参数不正确");
    }

    long offset() {
        return (page - 1) * size;
    }

    public String keywordPattern() {
        if (keyword == null) return null;
        return "%" + keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
