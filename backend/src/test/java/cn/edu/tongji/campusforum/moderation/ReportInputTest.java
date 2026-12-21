package cn.edu.tongji.campusforum.moderation;

import static org.assertj.core.api.Assertions.*;
import cn.edu.tongji.campusforum.common.BusinessException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class ReportInputTest {
    @Test
    void countsUnicodeCodePointsAndRejectsWhitespaceAndOversizedReasons() {
        assertThatCode(() -> new ReportInput(ReportInput.TargetType.POST, 1L, "😀".repeat(1000), null).validate())
                .doesNotThrowAnyException();
        for (String reason : new String[]{null, "", " \t\n　\u00A0\uFEFF", "😀".repeat(1001)}) {
            invalid(new ReportInput(ReportInput.TargetType.POST, 1L, reason, null));
        }
    }

    @Test
    void enforcesTargetTypeSafeIdsAndExactEvidenceSelection() {
        invalid(new ReportInput(null, 1L, "原因", null));
        for (Long id : Arrays.asList(null, 0L, -1L, ReportInput.MAX_ID + 1)) {
            invalid(new ReportInput(ReportInput.TargetType.POST, id, "原因", null));
        }
        invalid(new ReportInput(ReportInput.TargetType.COMMENT, 1L, "原因", List.of(1L)));
        invalid(new ReportInput(ReportInput.TargetType.POST, 1L, "原因", List.of()));
        invalid(new ReportInput(ReportInput.TargetType.MESSAGE, 1L, "原因", null));
        for (List<Long> ids : List.of(List.<Long>of(), List.of(2L), List.of(1L, 1L),
                Arrays.asList(1L, null), List.of(1L, 0L), List.of(1L, ReportInput.MAX_ID + 1),
                LongStream.rangeClosed(1, 21).boxed().toList())) {
            invalid(new ReportInput(ReportInput.TargetType.MESSAGE, 1L, "原因", ids));
        }
        assertThatCode(() -> new ReportInput(ReportInput.TargetType.MESSAGE, 20L, "原因",
                LongStream.rangeClosed(1, 20).boxed().toList()).validate()).doesNotThrowAnyException();
    }

    private void invalid(ReportInput input) {
        assertThatThrownBy(input::validate).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.status()).isEqualTo(400));
    }
}
