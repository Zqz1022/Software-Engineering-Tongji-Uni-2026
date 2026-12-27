package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.edu.tongji.campusforum.common.BusinessException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

class MembershipOrderQueryTest {
    @Test
    void defaultsAndBoundaries() {
        var params = new LinkedMultiValueMap<String, String>();
        assertThat(MembershipOrderQuery.parse(params)).isEqualTo(new MembershipOrderQuery(1, 20));
        params.set("page", "3");
        params.set("size", "10");
        var query = MembershipOrderQuery.parse(params);
        assertThat(query).isEqualTo(new MembershipOrderQuery(3, 10));
        assertThat(query.beyondLastPage(0)).isTrue();
        assertThat(query.beyondLastPage(20)).isTrue();
        assertThat(query.beyondLastPage(21)).isFalse();
        params.set("page", "9007199254740991");
        params.set("size", "100");
        var last = MembershipOrderQuery.parse(params);
        assertThat(last).isEqualTo(new MembershipOrderQuery(9_007_199_254_740_991L, 100));
        assertThat(last.beyondLastPage(100)).isTrue();
    }

    @Test
    void rejectsUnknownRepeatedAndInvalidValues() {
        var params = new LinkedMultiValueMap<String, String>();
        for (var key : List.of("buyerId", "userId", "status", "paid", "unknown", "page", "size")) {
            params.clear();
            params.add(key, "1");
            if (key.equals("page") || key.equals("size")) params.add(key, "2");
            invalid(params);
        }
        for (var key : List.of("page", "size")) {
            params.clear();
            for (var value : List.of("0", "-1", "1.5", "+1", " 1", "1 ", "", " ", "x", "１", "1e2",
                    "9999999999999999999999", key.equals("page") ? "9007199254740992" : "101")) {
                params.set(key, value);
                invalid(params);
            }
        }
    }

    private void invalid(LinkedMultiValueMap<String, String> params) {
        assertThatThrownBy(() -> MembershipOrderQuery.parse(params))
                .isInstanceOfSatisfying(BusinessException.class, cause -> {
                    assertThat(cause.status()).isEqualTo(400);
                    assertThat(cause.code()).isEqualTo("INVALID_REQUEST");
                });
    }
}
