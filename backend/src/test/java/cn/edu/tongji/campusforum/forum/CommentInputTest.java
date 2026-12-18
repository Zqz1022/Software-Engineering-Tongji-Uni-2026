package cn.edu.tongji.campusforum.forum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.edu.tongji.campusforum.common.BusinessException;
import org.junit.jupiter.api.Test;

class CommentInputTest {
    @Test
    void acceptsOneToTwoThousandCodePointsWithoutTrimming() {
        new CommentInput("好").validate();
        String body = " \n" + "😀".repeat(1997) + " ";
        var comment = new CommentInput(body);
        comment.validate();
        assertThat(comment.body()).isEqualTo(body);
    }

    @Test
    void rejectsMissingBlankAndOversizeComments() {
        for (String body : new String[]{null, "", " \t\r\n　\u00A0\uFEFF", "😀".repeat(2000) + " "}) {
            assertThatThrownBy(new CommentInput(body)::validate)
                    .isInstanceOfSatisfying(BusinessException.class, error -> {
                        assertThat(error.status()).isEqualTo(400);
                        assertThat(error.code()).isEqualTo("INVALID_REQUEST");
                    });
        }
    }
}
