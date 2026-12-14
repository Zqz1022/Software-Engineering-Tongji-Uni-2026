package cn.edu.tongji.campusforum.membership;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MembershipReaderTest {
    private static final Instant NOW = Instant.parse("2026-12-11T08:00:00Z");

    @Test
    void expiryBoundaryRemovesDisplayBenefitsWithoutOverwritingStoredChoice() {
        Entitlement row = new Entitlement(1, NOW, "campus");
        assertThat(row.at(NOW.minusMillis(1)).goldName()).isTrue();
        assertThat(row.at(NOW.minusMillis(1)).decorationCode()).isEqualTo("campus");
        assertThat(row.at(NOW).active()).isFalse();
        assertThat(row.at(NOW).goldName()).isFalse();
        assertThat(row.at(NOW).decorationCode()).isNull();
        assertThat(row.at(NOW).expiresAt()).isEqualTo(NOW);
        assertThat(row.decorationCode()).isEqualTo("campus");
    }

    @Test
    void batchFillsMissingRecordsButNeverHidesDatabaseFailures() {
        EntitlementMapper mapper = mock(EntitlementMapper.class);
        var reader = new DatabaseMembershipReader(mapper);
        when(mapper.findBatch(Set.of(1L, 2L))).thenReturn(List.of(new Entitlement(1, NOW.plusSeconds(1), null)));
        var result = reader.getBatch(Set.of(1L, 2L), NOW);
        assertThat(result.get(1L).active()).isTrue();
        assertThat(result.get(2L).active()).isFalse();
        assertThat(result.get(2L).expiresAt()).isNull();
        assertThat(reader.getBatch(Set.of(), NOW)).isEmpty();
        when(mapper.findBatch(Set.of(1L))).thenThrow(new IllegalStateException("database unavailable"));
        assertThatThrownBy(() -> reader.get(1L, NOW)).isInstanceOf(IllegalStateException.class);
    }
}
