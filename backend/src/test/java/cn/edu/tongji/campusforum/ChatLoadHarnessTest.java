package cn.edu.tongji.campusforum;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ChatLoadHarnessTest {
    @ParameterizedTest
    @ValueSource(strings = {"jdbc:mysql://127.0.0.1:3307/campus_forum", "jdbc:mysql://example.com:3308/campus_forum_test",
            "jdbc:mysql://127.0.0.1:3308/campus_forum", "jdbc:mysql://127.0.0.1:3308/campus_forum_test_other"})
    void rejectsNonIsolatedTargetsBeforeApplicationStartup(String url) {
        assertThatThrownBy(() -> ChatLoadHarness.validateDatabaseUrl(url)).isInstanceOf(IllegalStateException.class);
    }
    @Test void acceptsOnlyExplicitLocalTestDatabase() {
        assertThatCode(() -> ChatLoadHarness.validateDatabaseUrl("jdbc:mysql://127.0.0.1:3308/campus_forum_test?connectionTimeZone=UTC")).doesNotThrowAnyException();
    }
}
