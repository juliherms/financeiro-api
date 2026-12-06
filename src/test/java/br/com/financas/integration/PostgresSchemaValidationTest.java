package br.com.financas.integration;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Sobe o contexto completo contra PostgreSQL 16 real: roda as migrações Flyway e o
 * {@code ddl-auto=validate} do Hibernate (mapeamento entidade x tabela). Ignorado sem Docker.
 */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class PostgresSchemaValidationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired DataSource dataSource;

    @Test
    void migracoesEMapeamentosSaoValidosNoPostgres() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);

        Integer migracoes = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success = true", Integer.class);
        String produto = jdbc.queryForObject("SELECT version()", String.class);

        assertThat(migracoes).isEqualTo(5);
        assertThat(produto).contains("PostgreSQL 16");
    }
}
