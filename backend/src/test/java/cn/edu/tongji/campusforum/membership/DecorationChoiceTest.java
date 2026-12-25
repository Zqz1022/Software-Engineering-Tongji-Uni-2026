package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DecorationChoiceTest {
    @Test
    void acceptsBuiltInSlugCodesAndNullToClear() {
        assertThat(DecorationChoice.read(null).decorationCode()).isNull();
        assertThat(DecorationChoice.read("tongji-gold").decorationCode()).isEqualTo("tongji-gold");
        assertThat(DecorationChoice.read("a").decorationCode()).isEqualTo("a");
        String max = "a" + "-b".repeat(19) + "9";
        assertThat(max).hasSize(40);
        assertThat(DecorationChoice.read(max).decorationCode()).isEqualTo(max);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            " ",
            " tongji-gold",
            "tongji-gold ",
            "-leading-dash",
            "UPPERCASE",
            "under_score",
            "<script>alert(1)</script>",
            "background:url(javascript:alert(1))",
            "https://evil.example/theme.css",
            "../etc/passwd",
            "a0123456789012345678901234567890123456789"
    })
    void rejectsBlankInvalidOverlongOrMarkupCodes(String value) {
        assertThatThrownBy(() -> DecorationChoice.read(value))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
