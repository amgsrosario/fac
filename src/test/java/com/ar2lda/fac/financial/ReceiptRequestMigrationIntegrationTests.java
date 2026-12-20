package com.ar2lda.fac.financial;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

/** Executa exclusivamente numa base de teste isolada, preparada a partir da V41. */
@SpringBootTest(properties = "spring.flyway.target=41")
class ReceiptRequestMigrationIntegrationTests {
    @Autowired DataSource source;
    @Autowired JdbcTemplate db;

    @Test void preservesOriginalV43HistoryWhenAddingClosedRequests() {
        var old = Flyway.configure().dataSource(source).target("43").cleanDisabled(true).load();
        assertThat(old.migrate().migrationsExecuted).isEqualTo(2);
        assertThat(db.queryForObject("select checksum from flyway_schema_history where version='43'", Integer.class))
                .isEqualTo(-1349831796);
        var current = Flyway.configure().dataSource(source).cleanDisabled(true).load();
        assertThat(current.migrate().migrationsExecuted).isEqualTo(2);
        current.validate();
        assertThat(current.migrate().migrationsExecuted).isZero();
        assertThat(db.queryForObject("select checksum from flyway_schema_history where version='43'", Integer.class))
                .isEqualTo(-1349831796);
        assertThat(db.queryForObject("select count(*) from pg_trigger where tgname='recibo_pedido_encerrado_imutavel' and not tgisinternal", Integer.class))
                .isEqualTo(1);
    }
}
