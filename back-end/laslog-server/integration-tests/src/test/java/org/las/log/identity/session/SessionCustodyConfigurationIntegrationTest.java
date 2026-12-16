package org.las.log.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
        properties = {
            "laslog.sso.security-state.enabled=true",
            "laslog.sso.security-state.active-key-id=test",
            "laslog.sso.security-state.token-keys.test=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE="
        })
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class SessionCustodyConfigurationIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired SessionTokenCustody store;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;

    @Test
    void enabledCustodyStartsBeforeUseButDoesNotEnableAuthenticationRoutes() throws Exception {
        Instant now = Instant.now();
        var login =
                store.establish(
                        "test-http-session",
                        "https://auth.example",
                        UUID.randomUUID(),
                        null,
                        now.plusSeconds(60),
                        now.plusSeconds(600));
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        assertThat(store.load(login, "las-sso")).isPresent();
        assertThat(
                        jdbc.sql("SELECT generation FROM laslog.bff_process_generation")
                                .query(UUID.class)
                                .single())
                .isEqualTo(login.processGeneration());
        mvc.perform(get("/api/auth/session")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/entry-state")).andExpect(status().isUnauthorized());
    }
}
