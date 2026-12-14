package cn.edu.tongji.campusforum.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.Campus;
import org.junit.jupiter.api.Test;

class ProfileUpdateTest {
    @Test
    void trimsUnicodeWhitespaceAndCountsCodePointsInsteadOfUtf16Units() {
        assertThat(new ProfileUpdate(" \t\u3000\u00a0同济同学\ufeff\n", Campus.JIADING).displayName())
                .isEqualTo("同济同学");
        assertThat(new ProfileUpdate("😀".repeat(40), Campus.SIPING).displayName()).hasSize(80);
        assertThat(new ProfileUpdate("同😀", Campus.SIPING).displayName()).isEqualTo("同😀");
        for (String invalid : new String[]{"", "  ", "\u3000\u00a0", "😀", "同".repeat(41), "😀".repeat(41)}) {
            assertThatThrownBy(() -> new ProfileUpdate(invalid, Campus.SIPING)).isInstanceOf(BusinessException.class);
        }
    }

    @Test
    void requiresBothFields() {
        assertThatThrownBy(() -> new ProfileUpdate(null, Campus.SIPING)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new ProfileUpdate("同济", null)).isInstanceOf(BusinessException.class);
    }
}
