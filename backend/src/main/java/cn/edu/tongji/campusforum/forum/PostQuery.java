package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.Campus;
import org.springframework.util.MultiValueMap;

record PostQuery(long page, int size, Long boardId, Campus campus, String keyword) {
    static PostQuery parse(MultiValueMap<String, String> params) {
        PageQuery paging = PageQuery.parse(params);
        String board = PageQuery.single(params, "boardId");
        String campus = PageQuery.single(params, "campus");
        String keyword = PageQuery.single(params, "keyword");
        if (keyword != null) {
            keyword = keyword.replaceAll("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$", "");
            int length = keyword.codePointCount(0, keyword.length());
            if (length < 1 || length > 100) throw invalid();
        }
        try {
            return new PostQuery(paging.page(), paging.size(),
                    board == null ? null : PageQuery.positive(board, PageQuery.MAX_SAFE_INTEGER),
                    campus == null ? null : Campus.valueOf(campus), keyword);
        } catch (IllegalArgumentException invalidValue) {
            throw invalid();
        }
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
