package org.las.log.identity.session.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.las.log.identity.session.LogoutReplayCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.infrastructure.persistence.LogoutReplayMapper;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.time.TimeAuthority;
import org.las.sso.client.IndependentSdkFixture;
import org.las.sso.client.LasSsoIndependentSession.BackChannelLogout;
import org.las.sso.client.LasSsoLogoutReplayStore.Result;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
        classes = {IndependentSdkFixture.Context.class, IndependentPgFixture.Beans.class},
        properties = {
            "laslog.bff.enabled=true",
            "laslog.sso-backchannel.enabled=true",
            "laslog.sso-backchannel.replay-retention=PT10M"
        },
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
class CustodySdkBackChannelIntegrationTest extends IndependentPgFixture {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    private static final String DIGEST = "a".repeat(43);
    private static final Map<String, Map<String, String>> EVENTS =
            Map.of("http://schemas.openid.net/event/backchannel-logout", Map.of());

    @Autowired SessionCustodyMapper sessionMapper;
    @Autowired LogoutReplayMapper replayMapper;
    @Autowired PlatformTransactionManager transactions;
    @Autowired TimeAuthority time;

    @Test
    void sdkControllerCommitsIndependentEndAndReceiptExactlyOnce() throws Exception {
        UUID sid = UUID.randomUUID();
        UUID subject = UUID.randomUUID();
        var callback = callback(sid, subject);
        complete(callback);
        var handle = clients.currentLogin(callback.auth(), callback.request());
        var other = callback(UUID.randomUUID(), subject);
        complete(other);
        var otherHandle = clients.currentLogin(other.auth(), other.request());
        var token = token("delivery", sid).build();
        var mvc =
                MockMvcBuilders.standaloneSetup(
                                IndependentSdkFixture.controller(
                                        value -> token, ISSUER, RECIPIENT, clock, sdk))
                        .build();
        mvc.perform(deliver("same-delivery")).andExpect(status().isNoContent());
        assertThat(state(handle)).isEqualTo("ENDED");
        assertThat(state(otherHandle)).isEqualTo("ACTIVE");
        assertThat(IndependentSdkFixture.admit(sdk, request(callback.session()), callback.auth()))
                .isFalse();
        assertThat(IndependentSdkFixture.admit(sdk, request(other.session()), other.auth()))
                .isTrue();
        assertThat(receiptState()).isEqualTo("SUCCEEDED");
        assertThat(replayDeadline()).isEqualTo(clock.instant().plus(Duration.ofMinutes(10)));
        Instant originalGuard = guardDeadline();
        clock.time = clock.time.plusSeconds(1);
        mvc.perform(deliver("same-delivery")).andExpect(status().isNoContent());
        mvc.perform(deliver("same-jti-different-token")).andExpect(status().isBadRequest());
        assertThat(guardDeadline()).isEqualTo(originalGuard);
        assertThat(count("oidc_logout_replay")).isOne();
        assertThat(count("token_revocation_jobs")).isZero();
        assertThat(formal.state(SCOPE).appliedThrough()).isZero();
    }

    @Test
    void missingLoginStillBlocksTheAlreadyStartedCallbackForTheFullSidHorizon() throws Exception {
        UUID sid = UUID.randomUUID();
        var callback = callback(sid, UUID.randomUUID());
        assertThat(receive("early", sid)).isEqualTo(Result.SUCCESS);
        assertThat(guardDeadline())
                .isEqualTo(clock.instant().plus(Duration.ofDays(90)).plus(Duration.ofHours(1)));
        assertThatThrownBy(() -> complete(callback))
                .isInstanceOf(OAuth2AuthenticationException.class);
        assertThat(count("local_login_sessions")).isZero();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(receiptState()).isEqualTo("SUCCEEDED");
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void restartPreservesReplaySuccessAndTheNoMatchSidBarrier() {
        UUID sid = UUID.randomUUID();
        assertThat(receive("restart", sid)).isEqualTo(Result.SUCCESS);
        Instant guard = guardDeadline();
        var next =
                new SessionTokenCustody(
                        sessionMapper, cipher(), transactions, time, null, () -> formal);
        next.start();
        var nextReplay = new LogoutReplayCustody(replayMapper, time, Duration.ofMinutes(10));
        var checkpoint = next.captureIndependentLogin(ISSUER, RECIPIENT);
        clock.time = clock.time.plusSeconds(1);
        assertThat(
                        next.receiveIndependentLogout(
                                nextReplay,
                                ISSUER,
                                RECIPIENT,
                                sid.toString(),
                                "restart",
                                DIGEST,
                                clock.time.plusSeconds(120),
                                Duration.ofDays(90).plusHours(1)))
                .isEqualTo(LogoutReplayCustody.State.SUCCESS);
        assertThat(guardDeadline()).isEqualTo(guard);
        var fresh =
                new SessionTokenCustody.IndependentLogin(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        ISSUER,
                        UUID.randomUUID(),
                        RECIPIENT,
                        sid.toString(),
                        EPOCH,
                        clock.time,
                        clock.time.plusSeconds(60),
                        clock.time.plusSeconds(180));
        assertThat(
                        next.establishIndependent(
                                fresh, "new-browser", REGISTRATION, false, checkpoint, () -> true))
                .isEmpty();
    }

    @Test
    void failedReceiptRollsBackTheSidGuardAndEndAndIdenticalDeliveryCanRetry() throws Exception {
        UUID sid = UUID.randomUUID();
        var local = login(sid);
        var token = token("receipt-failure", sid).build();
        var mvc =
                MockMvcBuilders.standaloneSetup(
                                IndependentSdkFixture.controller(
                                        value -> token, ISSUER, RECIPIENT, clock, sdk))
                        .build();
        jdbc.sql(
                        "ALTER TABLE laslog.oidc_logout_replay ADD CONSTRAINT fixture_reject_success CHECK (state <> 'SUCCEEDED')")
                .update();
        try {
            mvc.perform(deliver("retry-same-token")).andExpect(status().isServiceUnavailable());
            assertThat(state(local.handle())).isEqualTo("ACTIVE");
            assertThat(count("independent_bcl_sid_guards")).isZero();
            assertThat(count("oidc_logout_replay")).isZero();
        } finally {
            jdbc.sql("ALTER TABLE laslog.oidc_logout_replay DROP CONSTRAINT fixture_reject_success")
                    .update();
        }
        mvc.perform(deliver("retry-same-token")).andExpect(status().isNoContent());
        assertThat(state(local.handle())).isEqualTo("ENDED");
        assertThat(receiptState()).isEqualTo("SUCCEEDED");
    }

    @Test
    void waitingDeliveryMustStillBeFreshWhenThePostgresReceiptLockIsReleased() throws Exception {
        UUID sid = UUID.randomUUID();
        assertThat(receive("lock-expiry", sid)).isEqualTo(Result.SUCCESS);
        Instant expiry = clock.time.plusSeconds(1);
        var pending =
                new BackChannelLogout(
                        ISSUER, RECIPIENT, sid.toString(), null, "lock-expiry", DIGEST, expiry);
        try (var connection =
                        java.sql.DriverManager.getConnection(
                                POSTGRES.getJdbcUrl(),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword());
                var executor = Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try (var statement =
                    connection.prepareStatement(
                            "SELECT jti FROM laslog.oidc_logout_replay WHERE jti='lock-expiry' FOR UPDATE")) {
                statement.executeQuery().close();
            }
            var delivery = executor.submit(() -> adapter.receiveBackChannel(pending));
            try {
                awaitPgLock("oidc_logout_replay");
                clock.time = expiry;
            } finally {
                connection.commit();
            }
            assertThatThrownBy(() -> delivery.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(SecurityStateException.class);
        }
        assertThat(receiptState()).isEqualTo("SUCCEEDED");
        assertThat(count("independent_bcl_sid_guards")).isOne();
    }

    @Test
    void foreignScopeAndNonceCannotExecuteIndependentLogout() throws Exception {
        UUID sid = UUID.randomUUID();
        var local = login(sid);
        assertThatThrownBy(
                        () ->
                                adapter.receiveBackChannel(
                                        new BackChannelLogout(
                                                ISSUER,
                                                "other-client",
                                                sid.toString(),
                                                null,
                                                "foreign-client",
                                                DIGEST,
                                                clock.time.plusSeconds(120))))
                .isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(
                        () ->
                                adapter.receiveBackChannel(
                                        new BackChannelLogout(
                                                "https://other.example",
                                                RECIPIENT,
                                                sid.toString(),
                                                null,
                                                "foreign-issuer",
                                                DIGEST,
                                                clock.time.plusSeconds(120))))
                .isInstanceOf(SecurityStateException.class);
        Jwt invalid = token("nonce", sid).claim("nonce", "forbidden").build();
        var mvc =
                MockMvcBuilders.standaloneSetup(
                                IndependentSdkFixture.controller(
                                        value -> invalid, ISSUER, RECIPIENT, clock, sdk))
                        .build();
        mvc.perform(deliver("bad-nonce")).andExpect(status().isBadRequest());
        assertThat(state(local.handle())).isEqualTo("ACTIVE");
        assertThat(count("oidc_logout_replay")).isZero();
    }

    @Test
    void realRs256DecoderAndSdkEnvelopePrecedeDurableExecution() throws Exception {
        UUID sid = UUID.randomUUID();
        var local = login(sid);
        var generator = java.security.KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var keys = generator.generateKeyPair();
        var verifier =
                NimbusJwtDecoder.withPublicKey(
                                (java.security.interfaces.RSAPublicKey) keys.getPublic())
                        .validateType(false)
                        .build();
        verifier.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        new JwtTimestampValidator(),
                        new JwtIssuerValidator(ISSUER),
                        new JwtTypeValidator("logout+jwt")));
        var signed =
                new com.nimbusds.jwt.SignedJWT(
                        new com.nimbusds.jose.JWSHeader.Builder(
                                        com.nimbusds.jose.JWSAlgorithm.RS256)
                                .type(new com.nimbusds.jose.JOSEObjectType("logout+jwt"))
                                .build(),
                        new com.nimbusds.jwt.JWTClaimsSet.Builder()
                                .issuer(ISSUER)
                                .audience(RECIPIENT)
                                .jwtID("signed-jti")
                                .issueTime(Date.from(clock.time))
                                .expirationTime(Date.from(clock.time.plusSeconds(120)))
                                .claim("sid", sid.toString())
                                .claim("events", EVENTS)
                                .build());
        signed.sign(
                new com.nimbusds.jose.crypto.RSASSASigner(
                        (java.security.interfaces.RSAPrivateKey) keys.getPrivate()));
        String serialized = signed.serialize();
        var segments = serialized.split("\\.");
        String forged = segments[0] + ".e30." + segments[2];
        var mvc =
                MockMvcBuilders.standaloneSetup(
                                IndependentSdkFixture.controller(
                                        verifier, ISSUER, RECIPIENT, clock, sdk))
                        .build();
        mvc.perform(deliver(forged)).andExpect(status().isBadRequest());
        assertThat(state(local.handle())).isEqualTo("ACTIVE");
        assertThat(count("oidc_logout_replay")).isZero();
        mvc.perform(deliver(serialized)).andExpect(status().isNoContent());
        assertThat(state(local.handle())).isEqualTo("ENDED");
        assertThat(
                        jdbc.sql("SELECT content_digest FROM laslog.oidc_logout_replay")
                                .query(String.class)
                                .single())
                .doesNotContain(serialized)
                .hasSize(43);
    }

    @Test
    void upgradingV6PreservesCiphertextAndCreatesEmptyReplayBarriers() throws Exception {
        String database = "backchannel_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection =
                        java.sql.DriverManager.getConnection(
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
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("6")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID login = UUID.randomUUID(), generation = UUID.randomUUID();
            byte[] ciphertext = new byte[17];
            fixture.sql(
                            """
                INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,sso_sid,http_session_digest,
                    created_at,idle_expires_at,absolute_expires_at,state)
                VALUES (:login,:generation,'https://auth.example',:subject,'legacy-sid',:digest,now(),now()+interval '1 minute',
                    now()+interval '3 minutes','ACTIVE')
                """)
                    .param("login", login)
                    .param("generation", generation)
                    .param("subject", UUID.randomUUID())
                    .param("digest", "a".repeat(64))
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.session_authorized_clients(login_id,registration_id,process_generation,key_id,nonce,ciphertext) "
                                    + "VALUES (:login,'las-sso',:generation,'fixture',:nonce,:ciphertext)")
                    .param("login", login)
                    .param("generation", generation)
                    .param("nonce", new byte[12])
                    .param("ciphertext", ciphertext)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT ciphertext FROM laslog.session_authorized_clients")
                                    .query(byte[].class)
                                    .single())
                    .isEqualTo(ciphertext);
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.oidc_logout_replay")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.oidc_session_logout_guards")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM laslog.local_login_sessions WHERE sso_registration_id IS NULL")
                                    .query(Long.class)
                                    .single())
                    .isOne();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM public.flyway_schema_history WHERE version='7' AND success")
                                    .query(Long.class)
                                    .single())
                    .isOne();
        } finally {
            try (var connection =
                            java.sql.DriverManager.getConnection(
                                    POSTGRES.getJdbcUrl(),
                                    POSTGRES.getUsername(),
                                    POSTGRES.getPassword());
                    var statement = connection.createStatement()) {
                statement.execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private Result receive(String jti, UUID sid) {
        return adapter.receiveBackChannel(
                new BackChannelLogout(
                        ISSUER,
                        RECIPIENT,
                        sid.toString(),
                        null,
                        jti,
                        DIGEST,
                        clock.time.plusSeconds(120)));
    }

    private String receiptState() {
        return jdbc.sql("SELECT state FROM laslog.oidc_logout_replay").query(String.class).single();
    }

    private Instant replayDeadline() {
        return jdbc.sql("SELECT retain_until FROM laslog.oidc_logout_replay")
                .query(OffsetDateTime.class)
                .single()
                .toInstant();
    }

    private Instant guardDeadline() {
        return jdbc.sql("SELECT revoked_until FROM laslog.independent_bcl_sid_guards")
                .query(OffsetDateTime.class)
                .single()
                .toInstant();
    }

    private Jwt.Builder token(String jti, UUID sid) {
        return Jwt.withTokenValue("verified-envelope-fixture")
                .header("alg", "RS256")
                .header("typ", "logout+jwt")
                .issuer(ISSUER)
                .audience(List.of(RECIPIENT))
                .issuedAt(clock.time)
                .expiresAt(clock.time.plusSeconds(120))
                .jti(jti)
                .claim("sid", sid.toString())
                .claim("events", EVENTS);
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
            deliver(String value) {
        return post("/internal/oidc/backchannel-logout")
                .contentType("application/x-www-form-urlencoded")
                .param("logout_token", value);
    }

    private void awaitPgLock(String table) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (jdbc.sql(
                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE :query)")
                    .param("query", "%" + table + "%")
                    .query(Boolean.class)
                    .single()) return;
            Thread.sleep(10);
        }
        throw new AssertionError("actual PostgreSQL lock wait not observed");
    }
}
