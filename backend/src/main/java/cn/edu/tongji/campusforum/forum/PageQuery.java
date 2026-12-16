package cn.edu.tongji.campusforum.forum;

import cn.edu.tongji.campusforum.common.BusinessException;
import org.springframework.util.MultiValueMap;

record PageQuery(long page, int size) {
    static final long MAX_SAFE_INTEGER = 9007199254740991L;

    static PageQuery parse(MultiValueMap<String, String> params) {
        String page = single(params, "page");
        String size = single(params, "size");
        return new PageQuery(page == null ? 1 : positive(page, MAX_SAFE_INTEGER),
                size == null ? 20 : (int) positive(size, 100));
    }

    static String single(MultiValueMap<String, String> params, String name) {
        var values = params.get(name);
        if (values == null) return null;
        if (values.size() != 1 || values.getFirst() == null) throw invalid();
        return values.getFirst();
    }

    static long positive(String value, long max) {
        try {
            long number = Long.parseLong(value);
            if (number < 1 || number > max) throw invalid();
            return number;
        } catch (NumberFormatException failure) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(400, "INVALID_REQUEST", "列表查询参数不正确");
    }

    long offset() {
        return (page - 1) * size;
    }
}
