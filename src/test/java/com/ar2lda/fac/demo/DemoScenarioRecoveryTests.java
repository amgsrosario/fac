package com.ar2lda.fac.demo;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class DemoScenarioRecoveryTests {
    private static class StubJdbc extends JdbcTemplate {
        final List<String> markers;
        boolean invoiceQueried;
        StubJdbc(List<String> markers) { this.markers = markers; }
        @Override public <T> List<T> queryForList(String sql, Class<T> type) {
            return markers.stream().map(type::cast).toList();
        }
        @Override public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
            invoiceQueried = true;
            assertThat(sql).contains("numero_documento_completo='FT DEMO26/4'");
            assertThat(args).containsExactly(42L);
            return List.of(type.cast("EMITIDO"));
        }
        @Override public <T> T queryForObject(String sql, Class<T> type) {
            return type.cast(sql.contains("ANULADO") ? 0L : 6L);
        }
    }

    @Test void resumesMarkedInvoiceAfterInterruptedSeed() {
        var db = new StubJdbc(List.of("42"));
        assertThat(DemoScenarioService.pendingSeedCancellation(db)).isEqualTo(42L);
        assertThat(db.invoiceQueried).isTrue();
    }

    @Test void refusesAmbiguousMarkersBeforeLookingUpAnInvoice() {
        var db = new StubJdbc(List.of("42", "43"));
        assertThatThrownBy(() -> DemoScenarioService.pendingSeedCancellation(db))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ambíguo");
        assertThat(db.invoiceQueried).isFalse();
    }
}
