package cn.edu.tongji.campusforum.membership;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.util.Set;
import org.springframework.util.MultiValueMap;

record MembershipOrderQuery(long page, int size) {
    static MembershipOrderQuery parse(MultiValueMap<String, String> params) {
        if (!Set.of("page", "size").containsAll(params.keySet())) throw invalid();
        return new MembershipOrderQuery(number(params, "page", 1, 9_007_199_254_740_991L),
                (int) number(params, "size", 20, 100));
    }

    private static long number(MultiValueMap<String, String> params, String name, long fallback, long max) {
        var values = params.get(name);
        if (values == null) return fallback;
        if (values.size() != 1 || !values.getFirst().matches("[0-9]+")) throw invalid();
        try {
            long value = Long.parseLong(values.getFirst());
            if (value < 1 || value > max) throw invalid();
            return value;
        } catch (NumberFormatException failure) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(400, "INVALID_REQUEST", "订单列表分页参数不正确");
    }

    boolean beyondLastPage(long total) {
        return total == 0 || page - 1 > (total - 1) / size;
    }
}
