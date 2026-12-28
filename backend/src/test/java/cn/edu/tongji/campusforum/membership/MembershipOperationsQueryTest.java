package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.*;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.membership.api.MembershipOperations.OrderQuery;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

class MembershipOperationsQueryTest {
    @Test void preservesDefaultBoundsAndSafeOffsetsForLargePages() {
        var query = new LinkedMultiValueMap<String, String>();
        assertThat(OrderQuery.parse(query)).isEqualTo(new OrderQuery(1, 20, null, null));
        query.add("page", "9007199254740991"); query.add("size", "100");
        assertThat(OrderQuery.parse(query).offset()).isEqualTo(900719925474099000L);
    }
    @Test void rejectsAmbiguousFiltersAndNonCanonicalIdentifiers() {
        for (String value : List.of("", "+1", "-1", "1.5", "0", "9007199254740992", "999999999999999999999999999")) {
            var query = new LinkedMultiValueMap<String, String>(); query.add("buyerId", value);
            assertThatThrownBy(() -> OrderQuery.parse(query)).isInstanceOf(BusinessException.class);
        }
        var query = new LinkedMultiValueMap<String, String>(); query.add("orderId", "A".repeat(32));
        assertThatThrownBy(() -> OrderQuery.parse(query)).isInstanceOf(BusinessException.class);
        query.set("orderId", "a".repeat(32)); query.add("orderId", "b".repeat(32));
        assertThatThrownBy(() -> OrderQuery.parse(query)).isInstanceOf(BusinessException.class);
    }
}
