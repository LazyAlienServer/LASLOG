package org.las.log;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.DriverManager;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class FoundationDatabaseIntegrationTest {

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine")
                    .withDatabaseName("laslog_test")
                    .withUsername("laslog_test")
                    .withPassword("test-only-laslog");

    @Autowired JdbcClient jdbc;

    @Autowired MockMvc mvc;

    @Autowired ApplicationContext context;

    @Test
    void isolatedPostgresStartsWithSuccessfulFlywayBaselineAndReadiness() throws Exception {
        assertThat(context.getBeansOfType(UserDetailsService.class)).isEmpty();
        assertThat(
                        context.getBeansOfType(
                                org.las.log.identity.access.SsoAccessObservationService.class))
                .isEmpty();
        assertThat(context.getBeansOfType(org.las.log.identity.session.SessionTokenCustody.class))
                .isEmpty();
        assertThat(jdbc.sql("SELECT current_database()").query(String.class).single())
                .isEqualTo("laslog_test");
        assertThat(
                        jdbc.sql("SELECT count(*) FROM pg_namespace WHERE nspname = 'laslog'")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '1' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '2' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '3' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '4' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '5' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '6' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '7' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '8' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '9' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '10' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '11' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '12' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '13' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '14' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '15' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '16' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version = '17' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT version FROM public.flyway_schema_history WHERE version IN ('72', '105') AND success")
                                .query(String.class)
                                .list())
                .containsExactly("105");
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/api/v1/gateway/connections")).andExpect(status().isUnauthorized());
    }

    @Test
    void upgradingV2DiscardsUnscopedObservationsButPreservesConfirmedDeletion() throws Exception {
        String database = "epoch_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection =
                        DriverManager.getConnection(
                                POSTGRES.getJdbcUrl(),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword());
                var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://"
                        + POSTGRES.getHost()
                        + ":"
                        + POSTGRES.getMappedPort(5432)
                        + "/"
                        + database;
        try {
            Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("2")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID deleted = UUID.randomUUID();
            fixture.sql(
                            """
                    INSERT INTO laslog.observed_sso_access
                        (issuer, subject, state_version, decision, reason, changed_at,
                         query_id, query_started_at, valid_until)
                    VALUES ('https://auth.example', :subject, 10, 'DENIED', 'ACCOUNT_DELETED', now(),
                            :query, now(), now() + interval '1 minute')
                    """)
                    .param("subject", deleted)
                    .param("query", UUID.randomUUID())
                    .update();
            fixture.sql(
                            """
                    INSERT INTO laslog.observed_sso_access
                        (issuer, subject, state_version, decision, reason, changed_at,
                         query_id, query_started_at, valid_until)
                    VALUES ('https://auth.example', :subject, 0, 'DENIED', 'PRINCIPAL_NOT_FOUND', NULL,
                            :query, now(), now() + interval '1 minute')
                    """)
                    .param("subject", UUID.randomUUID())
                    .param("query", UUID.randomUUID())
                    .update();
            Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();

            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.observed_sso_access")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.sso_access_epoch_barrier")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT subject FROM laslog.sso_deleted_principals")
                                    .query(UUID.class)
                                    .single())
                    .isEqualTo(deleted);
        } finally {
            try (var connection =
                            DriverManager.getConnection(
                                    POSTGRES.getJdbcUrl(),
                                    POSTGRES.getUsername(),
                                    POSTGRES.getPassword());
                    var statement = connection.createStatement()) {
                statement.execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }
}
