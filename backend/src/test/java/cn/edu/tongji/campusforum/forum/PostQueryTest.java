package cn.edu.tongji.campusforum.forum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.edu.tongji.campusforum.common.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.util.LinkedMultiValueMap;

class PostQueryTest {
    private final LinkedMultiValueMap<String, String> params = new LinkedMultiValueMap<>();

    @Test
    void defaultsOnlyApplyToMissingParametersAndLargeOffsetsStayExact() {
        assertThat(PostQuery.parse(params)).isEqualTo(new PostQuery(1, 20, null, null, null));
        params.add("page", "9007199254740991");
        params.add("size", "100");
        assertThat(PostQuery.parse(params).offset()).isEqualTo(900719925474099000L);
    }

    @ParameterizedTest
    @CsvSource({"page,0", "page,1.1", "page,9007199254740992", "size,-1", "size,101",
            "boardId,''", "boardId,0", "boardId,9007199254740992", "campus,OTHER", "keyword,'　 '"})
    void checksBoundsAndEnums(String name, String value) {
        params.add(name, value);
        assertInvalid();
    }

    @Test
    void commentsOnlyUsePagingAndRejectAmbiguousOrEmptyValues() {
        params.add("keyword", "");
        assertThat(PageQuery.parse(params)).isEqualTo(new PageQuery(1, 20));
        params.set("page", "9007199254740991");
        params.set("size", "100");
        assertThat(PageQuery.parse(params).offset()).isEqualTo(900719925474099000L);
        params.add("size", "20");
        assertThatThrownBy(() -> PageQuery.parse(params)).isInstanceOf(BusinessException.class);
        params.set("size", "");
        assertThatThrownBy(() -> PageQuery.parse(params)).isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsAmbiguousBoardSelection() {
        params.add("boardId", "1");
        params.add("boardId", "2");
        assertInvalid();
    }

    @Test
    void trimsOnlyTheEndsAndEscapesEachLikeMetacharacter() {
        params.set("keyword", "\uFEFF\t　课程  设计!%_\\😀\u00A0\n");
        var query = PostQuery.parse(params);
        assertThat(query.keyword()).isEqualTo("课程  设计!%_\\😀");
        assertThat(query.keywordPattern()).isEqualTo("%课程  设计!!!%!_\\😀%");
    }

    @Test
    void countsCodePointsAfterTrimming() {
        params.set("keyword", "　" + "😀".repeat(100) + " ");
        assertThat(PostQuery.parse(params).keyword()).isEqualTo("😀".repeat(100));
        params.set("keyword", "😀".repeat(101));
        assertInvalid();
    }

    private void assertInvalid() {
        assertThatThrownBy(() -> PostQuery.parse(params)).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.code()).isEqualTo("INVALID_REQUEST"));
    }
}
