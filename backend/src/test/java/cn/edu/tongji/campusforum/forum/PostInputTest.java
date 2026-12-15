package cn.edu.tongji.campusforum.forum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.edu.tongji.campusforum.common.BusinessException;
import cn.edu.tongji.campusforum.user.api.Campus;
import org.junit.jupiter.api.Test;

class PostInputTest {
    @Test
    void countsCodePointsAfterTrimmingOnlyTheTitle() {
        String body = " \n" + "😀".repeat(19997) + " ";
        var input = new PostInput("\uFEFF\u00a0" + "😀".repeat(120) + "　", body, 1L, Campus.HUXI);
        input.validate();
        assertThat(input.title()).isEqualTo("😀".repeat(120));
        assertThat(input.body()).isEqualTo(body);
        new PostInput("题", "文", 9007199254740991L, Campus.HUBEI).validate();
    }

    @Test
    void rejectsBlankMissingAndOversizeTextAndMissingTags() {
        for (String value : new String[]{null, "", "\t　\n\u00a0\uFEFF"}) {
            invalid(new PostInput(value, "文", 1L, Campus.SIPING));
            invalid(new PostInput("题", value, 1L, Campus.SIPING));
        }
        invalid(new PostInput("😀".repeat(121), "文", 1L, Campus.SIPING));
        invalid(new PostInput("题", "😀".repeat(20000) + " ", 1L, Campus.SIPING));
        invalid(new PostInput("题", "文", 1L, null));
        for (Long board : new Long[]{null, 0L, -1L, 9007199254740992L}) {
            invalid(new PostInput("题", "文", board, Campus.SIPING));
        }
    }

    private void invalid(PostInput input) {
        assertThatThrownBy(input::validate).isInstanceOfSatisfying(BusinessException.class, error -> {
            assertThat(error.status()).isEqualTo(400);
            assertThat(error.code()).isEqualTo("INVALID_REQUEST");
        });
    }
}
