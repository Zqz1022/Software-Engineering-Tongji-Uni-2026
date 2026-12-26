package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PaymentGatewayPolicyTest {
    @Test
    void onlyExplicitLocalProfilesMayEnableTheDouble() {
        for (var profiles : List.of(Set.<String>of(), Set.of("default"), Set.of("staging"), Set.of("prod"),
                Set.of("dev", "prod"), Set.of("test", "prod"))) {
            PaymentGatewayPolicy.validate(profiles, false);
            assertThatThrownBy(() -> PaymentGatewayPolicy.validate(profiles, true))
                    .isInstanceOf(IllegalStateException.class);
        }
        PaymentGatewayPolicy.validate(Set.of("dev"), true);
        PaymentGatewayPolicy.validate(Set.of("test"), true);
        PaymentGatewayPolicy.validate(Set.of("dev", "test"), true);
    }
}
