package cn.edu.tongji.campusforum.moderation;

import cn.edu.tongji.campusforum.common.BusinessException;
import org.springframework.util.MultiValueMap;

record ReportQuery(long page, int size) {
    static ReportQuery parse(MultiValueMap<String, String> params) {
        return new ReportQuery(number(params, "page", 1, ReportInput.MAX_ID),
                (int) number(params, "size", 20, 100));
    }

    private static long number(MultiValueMap<String, String> params, String name, long fallback, long max) {
        var values = params.get(name);
        if (values == null) return fallback;
        try {
            if (values.size() != 1) throw new NumberFormatException();
            long result = Long.parseLong(values.getFirst());
            if (result < 1 || result > max) throw new NumberFormatException();
            return result;
        } catch (NumberFormatException ex) {
            throw new BusinessException(400, "INVALID_REQUEST", "举报列表分页参数不正确");
        }
    }

    long offset() { return (page - 1) * size; }
}
