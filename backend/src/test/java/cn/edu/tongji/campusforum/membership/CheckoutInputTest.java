package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

class CheckoutInputTest {
    private final JsonMapper json = JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    @Test
    void acceptsOnlyExactClientNames() {
        for (var type : CheckoutClientType.values()) {
            assertThat(json.readValue("{\"clientType\":\"" + type + "\"}", CheckoutInput.class).clientType()).isEqualTo(type);
        }
        for (var input : new String[]{"{}", "{\"clientType\":null}", "{\"clientType\":0}", "{\"clientType\":false}",
                "{\"clientType\":\"mobile\"}", "{\"clientType\":\"MOBILE\",\"paid\":true}"}) {
            assertThatThrownBy(() -> json.readValue(input, CheckoutInput.class)).isInstanceOf(JacksonException.class);
        }
    }
}
