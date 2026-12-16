package org.las.log.platform.recovery.host;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.recovery.HostPlatformRecoveryService;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class PlatformHostContextIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Test
    void nonWebHostContextRequiresPreexistingMigrationAndNeverRotatesBrowserCustody() {
        var foundation = application(MigrationFixture.class);
        try (var context = foundation.run()) {
            var jdbc = context.getBean(JdbcClient.class);
            UUID generation = UUID.randomUUID();
            UUID login = UUID.randomUUID();
            // Existing browser metadata is sufficient to detect accidental custody startup.
            jdbc.sql(
                            "UPDATE laslog.bff_process_generation SET generation=:generation WHERE singleton")
                    .param("generation", generation)
                    .update();
            jdbc.sql(
                            "INSERT INTO laslog.local_login_sessions(login_id,http_session_digest,process_generation,issuer,subject,state,created_at,idle_expires_at,absolute_expires_at) "
                                    + "VALUES(:login,:digest,:generation,'https://auth.example',:subject,'ACTIVE',:now,:idle,:absolute)")
                    .param("login", login)
                    .param("digest", "a".repeat(64))
                    .param("generation", generation)
                    .param("subject", UUID.randomUUID())
                    .param("now", Instant.now().atOffset(java.time.ZoneOffset.UTC))
                    .param(
                            "idle",
                            Instant.now().plusSeconds(600).atOffset(java.time.ZoneOffset.UTC))
                    .param(
                            "absolute",
                            Instant.now().plusSeconds(3600).atOffset(java.time.ZoneOffset.UTC))
                    .update();
            var host = application(PlatformHostApplication.class);
            try (var maintenance =
                    host.run(
                            "--laslog.host-tool.enabled=true",
                            "--laslog.sso.access.enabled=true",
                            "--laslog.sso.access.issuer=https://auth.example",
                            "--laslog.sso.access.query-base-uri=https://auth.example",
                            "--laslog.sso.access.client-id=fixture-query",
                            "--laslog.sso.access.client-secret=fixture-secret",
                            "--laslog.sso.security-state.active-key-id=fixture",
                            "--laslog.sso.security-state.token-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")) {
                assertThat(maintenance.getBeansOfType(SessionTokenCustody.class)).isEmpty();
                assertThat(maintenance.getBean(HostPlatformRecoveryService.class)).isNotNull();
                assertThat(
                                jdbc.sql(
                                                "SELECT generation FROM laslog.bff_process_generation WHERE singleton")
                                        .query(UUID.class)
                                        .single())
                        .isEqualTo(generation);
                assertThat(
                                jdbc.sql(
                                                "SELECT state FROM laslog.local_login_sessions WHERE login_id=:id")
                                        .param("id", login)
                                        .query(String.class)
                                        .single())
                        .isEqualTo("ACTIVE");
                assertThat(
                                org.springframework.util.ClassUtils.isPresent(
                                        "org.springframework.boot.web.server.WebServerFactory",
                                        maintenance.getClassLoader()))
                        .isFalse();
            }
        }
    }

    @org.springframework.boot.SpringBootConfiguration
    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    @org.springframework.context.annotation.Import({
        org.las.log.config.MyBatisPersistenceConfiguration.class,
        org.las.log.config.TimeAuthorityConfiguration.class,
        org.las.log.config.WorkStorageHealthConfiguration.class
    })
    static class MigrationFixture {}

    private SpringApplication application(Class<?> source) {
        var app = new SpringApplication(source);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setRegisterShutdownHook(false);
        app.addInitializers(
                context ->
                        context.getEnvironment()
                                .getPropertySources()
                                .addFirst(
                                        new org.springframework.core.env.MapPropertySource(
                                                "fixture-database",
                                                java.util.Map.of(
                                                        "spring.datasource.url",
                                                        POSTGRES.getJdbcUrl(),
                                                        "spring.datasource.username",
                                                        POSTGRES.getUsername(),
                                                        "spring.datasource.password",
                                                        POSTGRES.getPassword(),
                                                        "spring.main.banner-mode",
                                                        "off",
                                                        "server.port",
                                                        "0"))));
        return app;
    }
}
