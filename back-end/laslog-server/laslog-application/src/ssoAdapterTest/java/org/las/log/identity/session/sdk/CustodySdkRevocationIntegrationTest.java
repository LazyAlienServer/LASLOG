package org.las.log.identity.session.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.session.LocalLoginHandle;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.TokenRevocationCustody;
import org.las.log.identity.session.TokenRevocationCustody.Outcome;
import org.las.log.identity.session.TokenSnapshot;
import org.las.log.identity.session.TokenSnapshotCipher;
import org.las.log.identity.session.infrastructure.persistence.RevocationTaskMapper;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.sso.client.LasSsoRevocationTaskSink;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Local HTTP+PG only: never connects to the supplied deployed SSO. */
@SpringBootTest(
        classes = {LasLogApplication.class, CustodySdkRevocationIntegrationTest.Fixture.class},
        properties = {
            "laslog.sso.revocation.enabled=true",
            "laslog.sso.revocation.timeout=PT1S",
            "laslog.sso.revocation.lease=PT5S",
            "laslog.sso.revocation.max-attempts=3",
            "laslog.sso.revocation.backoff=PT2S",
            "laslog.sso.revocation.max-backoff=PT8S",
            "laslog.sso.revocation.receipt-retention=PT30S",
            "laslog.sso.revocation.failed-secret-retention=PT10S",
            "laslog.sso.revocation.cleanup-batch=10"
        })
@Testcontainers(disabledWithoutDocker = true)
@org.springframework.test.annotation.DirtiesContext(
        classMode =
                org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CustodySdkRevocationIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired TokenRevocationCustody tasks;
    @Autowired SessionTokenCustody sessions;
    @Autowired LasSsoRevocationTaskSink sink;
    @Autowired CustodyRevocationWorker worker;
    @Autowired RevocationTaskMapper mapper;
    @Autowired PlatformTransactionManager transactions;
    @Autowired MutableClock clock;
    @Autowired Registrations registrations;
    @Autowired CustodyRevocationProperties policy;
    private HttpServer server;
    private java.util.concurrent.ExecutorService httpExecutor;
    private final AtomicReference<Endpoint> endpoint = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<String> authorization = new AtomicReference<>();
    private final AtomicReference<Throwable> remoteFailure = new AtomicReference<>();
    private final TokenSnapshotCipher cipher =
            new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32]));

    @FunctionalInterface
    interface Endpoint {
        void respond(HttpExchange exchange) throws Exception;
    }

    @BeforeEach
    void reset() throws Exception {
        jdbc.sql(
                        "TRUNCATE laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_logout_replay,"
                                + "laslog.oidc_session_logout_guards,laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,"
                                + "laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpExecutor = java.util.concurrent.Executors.newCachedThreadPool();
        server.setExecutor(httpExecutor);
        endpoint.set(exchange -> respond(exchange, 200, ""));
        server.createContext(
                "/revoke",
                exchange -> {
                    try {
                        calls.incrementAndGet();
                        body.set(
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        StandardCharsets.UTF_8));
                        authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                        endpoint.get().respond(exchange);
                    } catch (Throwable failure) {
                        remoteFailure.set(failure);
                    } finally {
                        exchange.close();
                    }
                });
        server.start();
        registrations.set(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/revoke",
                "https://auth.example",
                "revocation-fixture");
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
        if (httpExecutor != null) httpExecutor.shutdownNow();
        assertThat(remoteFailure.get()).isNull();
    }

    @Test
    void sdkTaskAndHistoricalSourceDeduplicateAndAcknowledgeWithoutSecrets() {

        sessions.end(historicalClient("logout", true));
        submit("logout-refresh-secret");
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(count("token_revocation_jobs")).isOne();
        endpoint.set(
                exchange -> {
                    assertThat(
                                    jdbc.sql("SELECT state FROM laslog.token_revocation_tasks")
                                            .query(String.class)
                                            .single())
                            .isEqualTo("RUNNING");
                    assertThat(
                                    jdbc.sql(
                                                    "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE state='idle in transaction' AND datname=current_database())")
                                            .query(Boolean.class)
                                            .single())
                            .isFalse();
                    respond(exchange, 200, "");
                });
        assertThat(worker.runOne()).isTrue();
        assertThat(calls).hasValue(1);
        assertThat(body.get())
                .contains("token=logout-refresh-secret", "token_type_hint=refresh_token");
        assertThat(authorization.get())
                .isEqualTo(
                        "Basic "
                                + java.util.Base64.getEncoder()
                                        .encodeToString(
                                                "revocation-fixture:fixture-only-secret"
                                                        .getBytes(StandardCharsets.UTF_8)));
        assertState("ACKNOWLEDGED");
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.token_revocation_tasks WHERE ciphertext IS NOT NULL")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.token_revocation_jobs WHERE ciphertext IS NOT NULL")
                                .query(Long.class)
                                .single())
                .isZero();
        sink.submit(registration(), "logout-refresh-secret", "refresh_token");
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(worker.runOne()).isFalse();
    }

    @Test
    void repeatedAndConcurrentSinkSubmissionHasOneTaskWithKeyedDigest() throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a =
                    executor.submit(
                            () -> {
                                await(start);
                                sink.submit(registration(), "dedup-secret", "refresh_token");
                            });
            var b =
                    executor.submit(
                            () -> {
                                await(start);
                                sink.submit(registration(), "dedup-secret", "refresh_token");
                            });
            start.countDown();
            a.get(5, TimeUnit.SECONDS);
            b.get(5, TimeUnit.SECONDS);
        }
        assertThat(count("token_revocation_tasks")).isOne();
        byte[] bytes =
                jdbc.sql("SELECT ciphertext FROM laslog.token_revocation_tasks")
                        .query(byte[].class)
                        .single();
        assertThat(new String(bytes, StandardCharsets.ISO_8859_1)).doesNotContain("dedup-secret");
        assertThat(
                        jdbc.sql("SELECT token_digest FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .hasSize(64)
                .isNotEqualTo(
                        java.util.HexFormat.of()
                                .formatHex(
                                        java.security.MessageDigest.getInstance("SHA-256")
                                                .digest(
                                                        "dedup-secret"
                                                                .getBytes(
                                                                        StandardCharsets.UTF_8))));
    }

    @Test
    void historicalAccessOnlySourceChoosesAccessTokenHint() {
        sessions.end(historicalClient("access-only", false));
        assertThat(worker.runOne()).isTrue();
        assertThat(body.get())
                .contains("token=access-only-access-secret", "token_type_hint=access_token");
        assertThat(count("token_revocation_tasks")).isOne();
        assertState("ACKNOWLEDGED");
    }

    @Test
    void sourceWithoutSdkSubmissionSurvivesRestartAndExecutes() {
        sessions.end(historicalClient("destroyed", true));
        assertThat(count("token_revocation_tasks")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
        var restarted =
                new TokenRevocationCustody(mapper, cipher, transactions, clock, policy.policy());
        assertThat(
                        restarted.materialize(
                                id ->
                                        CustodyRevocationTaskSink.reference(
                                                registrations.findByRegistrationId(id))))
                .isTrue();
        assertThat(worker.runOne()).isTrue();
        assertState("ACKNOWLEDGED");
    }

    @Test
    void independentWorkersClaimOnceAndExpiredLeaseRejectsOldResult() {
        submit("lease-secret");
        var first = tasks.claim().orElseThrow();
        var independent =
                new TokenRevocationCustody(mapper, cipher, transactions, clock, policy.policy());
        assertThat(independent.claim()).isEmpty();
        clock.time = clock.time.plusSeconds(5);
        var second = independent.claim().orElseThrow();
        assertThat(second.leaseId()).isNotEqualTo(first.leaseId());
        assertThat(tasks.record(first, Outcome.ACKNOWLEDGED, "HTTP_200")).isFalse();
        assertThat(independent.record(second, Outcome.ACKNOWLEDGED, "HTTP_200")).isTrue();
        assertState("ACKNOWLEDGED");
    }

    @Test
    void transientHttpFailureRetriesWithBackoffButDoesNotRestoreLogin() {
        var historical = historicalClient("retry", true);
        sessions.end(historical);
        endpoint.set(exchange -> respond(exchange, 503, "dependency unavailable"));
        assertThat(worker.runOne()).isTrue();
        assertState("PENDING");
        assertThat(calls).hasValue(1);
        assertThat(worker.runOne()).isFalse();
        clock.time = clock.time.plusSeconds(2);
        endpoint.set(exchange -> respond(exchange, 200, ""));
        assertThat(worker.runOne()).isTrue();
        assertState("ACKNOWLEDGED");
        assertThat(calls).hasValue(2);
        assertThat(sessions.isActive(historical)).isFalse();
    }

    @Test
    void repeatedRetryExhaustionIsVisibleAndSecretErasureRespectsRetention() {
        submit("failed-secret");
        endpoint.set(exchange -> respond(exchange, 429, "limited"));
        worker.runOne();
        clock.time = clock.time.plusSeconds(2);
        worker.runOne();
        clock.time = clock.time.plusSeconds(4);
        worker.runOne();
        assertState("FAILED");
        assertThat(calls).hasValue(3);
        assertThat(worker.runOne()).isFalse();
        assertThat(
                        jdbc.sql("SELECT result_code FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .isEqualTo("HTTP_RETRY");
        clock.time = clock.time.plusSeconds(9);
        tasks.cleanup();
        assertThat(countSecrets()).isOne();
        clock.time = clock.time.plusSeconds(1);
        tasks.cleanup();
        assertThat(countSecrets()).isZero();
        assertThat(count("token_revocation_tasks")).isOne();
        clock.time = clock.time.plusSeconds(20);
        tasks.cleanup();
        assertThat(count("token_revocation_tasks")).isZero();
    }

    @Test
    void permanent4xxIsTerminalAndNeverStoresRemotePayload() {
        submit("bad-client-secret");
        endpoint.set(exchange -> respond(exchange, 401, "echo-sensitive-payload"));
        worker.runOne();
        assertState("FAILED");
        assertThat(worker.runOne()).isFalse();
        assertThat(
                        jdbc.sql("SELECT result_code FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .isEqualTo("HTTP_4XX");
    }

    @Test
    void http200InvalidTokenIsProtocolCompletionNotUnknownFamilyClaim() {
        submit("unknown-old-rt");
        endpoint.set(exchange -> respond(exchange, 200, "ignored-untrusted-body"));
        worker.runOne();
        assertState("ACKNOWLEDGED");
        assertThat(
                        jdbc.sql("SELECT result_code FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .isEqualTo("HTTP_200");
        assertThat(countSecrets()).isZero();
        assertThat(calls).hasValue(1);
    }

    @Test
    void redirectNeverForwardsCredentialsOrFollowsAnotherEndpoint() {
        var stolen = new AtomicInteger();
        server.createContext(
                "/steal",
                exchange -> {
                    stolen.incrementAndGet();
                    exchange.close();
                });
        submit("redirect-secret");
        endpoint.set(
                exchange -> {
                    exchange.getResponseHeaders().set("Location", "/steal");
                    exchange.sendResponseHeaders(302, -1);
                });
        worker.runOne();
        assertThat(stolen).hasValue(0);
        assertState("PENDING");
        assertThat(calls).hasValue(1);
    }

    @Test
    void slowBodyTimeoutReleasesForRetryAndKeepsKnownMaterial() {
        var release = new CountDownLatch(1);
        submit("slow-secret");
        endpoint.set(
                exchange -> {
                    exchange.sendResponseHeaders(200, 0);
                    exchange.getResponseBody().write(new byte[] {1});
                    exchange.getResponseBody().flush();
                    await(release);
                });
        long start = System.nanoTime();
        try {
            worker.runOne();
        } finally {
            release.countDown();
        }
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(3500);
        assertState("PENDING");
        assertThat(countSecrets()).isOne();
        assertThat(calls).hasValue(1);
    }

    @Test
    void oversizedRevocationBodyDoesNotAcknowledgeTruncatedResponse() {
        submit("oversize-secret");
        endpoint.set(exchange -> respond(exchange, 200, "x".repeat(20000)));
        worker.runOne();
        assertState("PENDING");
        assertThat(countSecrets()).isOne();
    }

    @Test
    void disabledOrChangedRegistrationDoesNotSendWithWrongClient() {
        submit("bound-client-token");
        registrations.set(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/revoke",
                "https://other.example",
                "other-client");
        worker.runOne();
        assertThat(calls).hasValue(0);
        assertState("PENDING");
        assertThat(
                        jdbc.sql("SELECT result_code FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .isEqualTo("CONFIG_UNAVAILABLE");
    }

    @Test
    void sinkRejectsUnreviewedRegistrationAndBadTokenHint() {
        var old = registration();
        registrations.set("https://other.example/revoke", "https://other.example", "other");
        assertThatThrownBy(() -> sink.submit(old, "token", "refresh_token"))
                .isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(() -> sink.submit(registration(), "token", "id_token"))
                .isInstanceOf(SecurityStateException.class);
        assertThat(count("token_revocation_tasks")).isZero();
    }

    @Test
    void databaseSubmissionFailureNeverPretendsAcceptance() {
        jdbc.sql(
                        "ALTER TABLE laslog.token_revocation_tasks ADD CONSTRAINT fixture_reject_accept CHECK(false)")
                .update();
        try {
            assertThatThrownBy(() -> submit("not-accepted"))
                    .isInstanceOf(SecurityStateException.class)
                    .hasNoCause();
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.token_revocation_tasks DROP CONSTRAINT fixture_reject_accept")
                    .update();
        }
        assertThat(count("token_revocation_tasks")).isZero();
        assertThat(calls).hasValue(0);
    }

    @Test
    void remoteSuccessLocalResultCommitFailureRetainsLeaseAndCanRetryAfterCrash() {
        submit("result-failure");
        jdbc.sql(
                        "ALTER TABLE laslog.token_revocation_tasks ADD CONSTRAINT fixture_reject_ack CHECK(state<>'ACKNOWLEDGED')")
                .update();
        try {
            assertThatThrownBy(() -> worker.runOne())
                    .isInstanceOf(SecurityStateException.class)
                    .hasNoCause();
            assertState("RUNNING");
        } finally {
            jdbc.sql("ALTER TABLE laslog.token_revocation_tasks DROP CONSTRAINT fixture_reject_ack")
                    .update();
        }
        assertThat(countSecrets()).isOne();
        clock.time = clock.time.plusSeconds(5);
        assertThat(worker.runOne()).isTrue();
        assertState("ACKNOWLEDGED");
        assertThat(calls).hasValue(2);
    }

    @Test
    void expiredLeaseResponseCannotConfirmReclaimedTask() {
        submit("late-result");
        endpoint.set(
                exchange -> {
                    clock.time = clock.time.plusSeconds(5);
                    respond(exchange, 200, "");
                });
        assertThat(worker.runOne()).isFalse();
        assertState("RUNNING");
        assertThat(countSecrets()).isOne();
        endpoint.set(exchange -> respond(exchange, 200, ""));
        assertThat(worker.runOne()).isTrue();
        assertState("ACKNOWLEDGED");
    }

    @Test
    void missingOldEncryptionKeyKeepsTaskForRepairInsteadOfSendingOrAcknowledging() {
        submit("key-failure");
        jdbc.sql("UPDATE laslog.token_revocation_tasks SET key_id='unavailable'").update();
        worker.runOne();
        assertState("PENDING");
        assertThat(calls).hasValue(0);
        assertThat(countSecrets()).isOne();
        jdbc.sql("UPDATE laslog.token_revocation_tasks SET key_id='fixture'").update();
        clock.time = clock.time.plusSeconds(2);
        assertThat(worker.runOne()).isTrue();
        assertState("ACKNOWLEDGED");
    }

    @Test
    void keyRotationMatchesPreviousDigestReceiptAndDecryptsOldQueuedMaterial() {
        submit("rotation-token");
        byte[] newer = new byte[32];
        java.util.Arrays.fill(newer, (byte) 7);
        var rotated =
                new TokenRevocationCustody(
                        mapper,
                        new TokenSnapshotCipher(
                                "new", Map.of("fixture", new byte[32], "new", newer)),
                        transactions,
                        clock,
                        policy.policy());
        rotated.accept(
                CustodyRevocationTaskSink.reference(registration()),
                "refresh_token",
                "rotation-token");
        assertThat(count("token_revocation_tasks")).isOne();
        var task = rotated.claim().orElseThrow();
        assertThat(rotated.token(task)).isEqualTo("rotation-token");
        assertThat(rotated.record(task, Outcome.ACKNOWLEDGED, "HTTP_200")).isTrue();
    }

    @Test
    void cleanupDeletesOnlyExpiredSuccessfulReplayAndEndedExpiredGuard() {
        // Store the same microsecond deadline that cleanup compares; JDBC can round nanoseconds up.
        clock.time = clock.time.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var until = java.time.OffsetDateTime.ofInstant(clock.time.minusSeconds(1), ZoneOffset.UTC);
        var future = java.time.OffsetDateTime.ofInstant(clock.time.plusSeconds(30), ZoneOffset.UTC);
        for (String state : List.of("SUCCEEDED", "READY", "RUNNING")) {
            jdbc.sql(
                            "INSERT INTO laslog.oidc_logout_replay(issuer,registration_id,jti,content_digest,state,lease_id,lease_until,retain_until,completed_at) "
                                    + "VALUES ('https://auth.example','las-sso',:jti,:digest,:state,:lease,:leaseUntil,:retain,:completed)")
                    .param("jti", state)
                    .param("digest", "a".repeat(43))
                    .param("state", state)
                    .param("lease", state.equals("RUNNING") ? UUID.randomUUID() : null)
                    .param("leaseUntil", state.equals("RUNNING") ? future : null)
                    .param("retain", until)
                    .param("completed", state.equals("SUCCEEDED") ? until : null)
                    .update();
        }
        jdbc.sql(
                        "INSERT INTO laslog.oidc_session_logout_guards(issuer,registration_id,sid,revoked_until) "
                                + "VALUES ('https://auth.example','las-sso','expired-guard',:until)")
                .param(
                        "until",
                        java.time.OffsetDateTime.ofInstant(
                                clock.time.plusSeconds(1), ZoneOffset.UTC))
                .update();
        submit("pending-must-stay");
        clock.time = clock.time.plusSeconds(1).minusNanos(1_000);
        tasks.cleanup();
        assertThat(count("oidc_session_logout_guards")).isOne();
        clock.time = clock.time.plusNanos(1_000);
        tasks.cleanup();
        assertThat(count("oidc_logout_replay")).isEqualTo(2);
        assertThat(count("oidc_session_logout_guards")).isZero();
        assertState("PENDING");
        assertThat(countSecrets()).isOne();
    }

    @Test
    void cleanupKeepsActiveSidGuardAndLimitsRowsPerBatch() {
        var historical = historicalClient("active-guard", true);
        jdbc.sql("UPDATE laslog.oidc_session_logout_guards SET revoked_until=:until")
                .param(
                        "until",
                        java.time.OffsetDateTime.ofInstant(
                                clock.time.minusSeconds(1), ZoneOffset.UTC))
                .update();
        var small =
                new TokenRevocationCustody(
                        mapper,
                        cipher,
                        transactions,
                        clock,
                        new TokenRevocationCustody.Policy(
                                Duration.ofSeconds(5),
                                3,
                                Duration.ofSeconds(2),
                                Duration.ofSeconds(8),
                                Duration.ofSeconds(30),
                                Duration.ofSeconds(10),
                                1));
        small.cleanup();
        assertThat(count("oidc_session_logout_guards")).isOne();
        assertThat(sessions.isActive(historical)).isTrue();
        for (int i = 0; i < 3; i++) {
            tasks.accept(
                    CustodyRevocationTaskSink.reference(registration()),
                    "refresh_token",
                    "done-" + i);
            var claim = tasks.claim().orElseThrow();
            tasks.record(claim, Outcome.ACKNOWLEDGED, "HTTP_200");
        }
        clock.time = clock.time.plusSeconds(30);
        small.cleanup();
        assertThat(count("token_revocation_tasks")).isEqualTo(2);
    }

    @Test
    void sourceFailureRollbackKeepsEncryptedMaterialAndCannotLoseKnownTask() {
        sessions.end(historicalClient("import-failure", true));
        jdbc.sql(
                        "ALTER TABLE laslog.token_revocation_tasks ADD CONSTRAINT fixture_import_reject CHECK(false)")
                .update();
        try {
            assertThatThrownBy(() -> worker.runOne()).isInstanceOf(SecurityStateException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.token_revocation_tasks DROP CONSTRAINT fixture_import_reject")
                    .update();
        }
        assertThat(count("token_revocation_tasks")).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT task_id IS NULL AND ciphertext IS NOT NULL FROM laslog.token_revocation_jobs")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(worker.runOne()).isTrue();
        assertState("ACKNOWLEDGED");
    }

    @Test
    void actualV7UpgradePreservesPendingSourceAndAddsNoExecutionUntilMaterialized()
            throws Exception {
        String database = "revocation_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection =
                        java.sql.DriverManager.getConnection(
                                POSTGRES.getJdbcUrl(),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword());
                var stmt = connection.createStatement()) {
            stmt.execute("CREATE DATABASE " + database);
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
                    .target("7")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID login = UUID.randomUUID(), generation = UUID.randomUUID();
            byte[] bytes = new byte[17];
            fixture.sql(
                            "INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,http_session_digest,created_at,idle_expires_at,absolute_expires_at,state) "
                                    + "VALUES (:login,:generation,'https://auth.example',:subject,:digest,now(),now()+interval '1 minute',now()+interval '3 minutes','ACTIVE')")
                    .param("login", login)
                    .param("generation", generation)
                    .param("subject", UUID.randomUUID())
                    .param("digest", "a".repeat(64))
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.token_revocation_jobs(login_id,registration_id,process_generation,key_id,nonce,ciphertext,accepted_at) "
                                    + "VALUES (:login,'las-sso',:generation,'fixture',:nonce,:bytes,now())")
                    .param("login", login)
                    .param("generation", generation)
                    .param("nonce", new byte[12])
                    .param("bytes", bytes)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT ciphertext FROM laslog.token_revocation_jobs")
                                    .query(byte[].class)
                                    .single())
                    .isEqualTo(bytes);
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.token_revocation_tasks")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM public.flyway_schema_history WHERE version='8' AND success")
                                    .query(Long.class)
                                    .single())
                    .isOne();
        } finally {
            try (var connection =
                            java.sql.DriverManager.getConnection(
                                    POSTGRES.getJdbcUrl(),
                                    POSTGRES.getUsername(),
                                    POSTGRES.getPassword());
                    var stmt = connection.createStatement()) {
                stmt.execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void unknownOriginalClientSourceStaysEncryptedAndDoesNotStarveOtherTasks() {
        sessions.end(historicalClient("unknown-original", true));
        jdbc.sql("UPDATE laslog.local_login_sessions SET sso_client_id=NULL").update();
        submit("independent-known-token");
        assertThat(worker.runOne()).isTrue();
        assertState("ACKNOWLEDGED");
        assertThat(calls).hasValue(1);
        assertThat(body.get())
                .contains("independent-known-token")
                .doesNotContain("unknown-original");
        assertThat(
                        jdbc.sql("SELECT import_code FROM laslog.token_revocation_jobs")
                                .query(String.class)
                                .single())
                .isEqualTo("CONFIG_UNAVAILABLE");
        assertThat(
                        jdbc.sql(
                                        "SELECT task_id IS NULL AND ciphertext IS NOT NULL FROM laslog.token_revocation_jobs")
                                .query(Boolean.class)
                                .single())
                .isTrue();
    }

    @Test
    void sourceBoundClientCannotBeImportedIntoAnotherClientEvenOnSameIssuer() {
        sessions.end(historicalClient("old-client", true));
        registrations.set(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/revoke",
                "https://auth.example",
                "new-client");
        assertThat(worker.runOne()).isFalse();
        assertThat(calls).hasValue(0);
        assertThat(count("token_revocation_tasks")).isZero();
        assertThat(
                        jdbc.sql("SELECT import_code FROM laslog.token_revocation_jobs")
                                .query(String.class)
                                .single())
                .isEqualTo("CONFIG_UNAVAILABLE");
        registrations.set(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/revoke",
                "https://auth.example",
                "revocation-fixture");
        clock.time = clock.time.plusSeconds(2);
        assertThat(worker.runOne()).isTrue();
        assertState("ACKNOWLEDGED");
    }

    @Test
    void parallelWorkersNeverExecuteOneTaskTwiceWhileItsLeaseIsCurrent() throws Exception {
        submit("parallel-workers");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        endpoint.set(
                exchange -> {
                    entered.countDown();
                    await(release);
                    respond(exchange, 200, "");
                });
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var first = executor.submit(worker::runOne);
            await(entered);
            assertThat(worker.runOne()).isFalse();
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(calls).hasValue(1);
        assertState("ACKNOWLEDGED");
    }

    @Test
    void recordRechecksLeaseAfterActualPostgresLockWait() throws Exception {
        submit("lease-after-lock");
        var claim = tasks.claim().orElseThrow();
        try (var connection =
                        java.sql.DriverManager.getConnection(
                                POSTGRES.getJdbcUrl(),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword());
                var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try (var stmt =
                    connection.prepareStatement(
                            "SELECT task_id FROM laslog.token_revocation_tasks WHERE task_id=? FOR UPDATE")) {
                stmt.setObject(1, claim.taskId());
                stmt.executeQuery().close();
            }
            var recording =
                    executor.submit(() -> tasks.record(claim, Outcome.ACKNOWLEDGED, "HTTP_200"));
            awaitPgLock("token_revocation_tasks");
            clock.time = claim.leaseUntil();
            connection.commit();
            assertThat(recording.get(5, TimeUnit.SECONDS)).isFalse();
        }
        assertState("RUNNING");
        assertThat(countSecrets()).isOne();
    }

    @Test
    void cleanupFailureRollsBackSourceReceiptRepairButDoesNotUndoTaskAcknowledgement() {
        sessions.end(historicalClient("cleanup-fault", true));
        jdbc.sql(
                        "ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT fixture_source_ack_failure CHECK(state<>'ACKNOWLEDGED')")
                .update();
        try {
            assertThatThrownBy(worker::runOne)
                    .isInstanceOf(SecurityStateException.class)
                    .hasNoCause();
            assertState("ACKNOWLEDGED");
            assertThat(countSecrets()).isZero();
            assertThat(
                            jdbc.sql("SELECT state FROM laslog.token_revocation_jobs")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("PENDING");
            assertThat(
                            jdbc.sql(
                                            "SELECT ciphertext IS NOT NULL FROM laslog.token_revocation_jobs")
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT fixture_source_ack_failure")
                    .update();
        }
        tasks.cleanup();
        assertThat(
                        jdbc.sql("SELECT state FROM laslog.token_revocation_jobs")
                                .query(String.class)
                                .single())
                .isEqualTo("ACKNOWLEDGED");
        assertThat(
                        jdbc.sql("SELECT ciphertext IS NULL FROM laslog.token_revocation_jobs")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(calls).hasValue(1);
    }

    @Test
    void damagedTaskIdentityBindingNeverSendsTokenWithDifferentHint() {
        submit("bound-hint-secret");
        jdbc.sql("UPDATE laslog.token_revocation_tasks SET token_hint='access_token'").update();
        worker.runOne();
        assertState("PENDING");
        assertThat(calls).hasValue(0);
        assertThat(
                        jdbc.sql("SELECT result_code FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .isEqualTo("TOKEN_UNAVAILABLE");
    }

    @Test
    void successfulCleanupDeletesSourceAndTaskAfterReceiptHorizonButNotBefore() {
        sessions.end(historicalClient("delete-after-success", true));
        worker.runOne();
        clock.time = clock.time.plusSeconds(29);
        tasks.cleanup();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(count("token_revocation_tasks")).isOne();
        clock.time = clock.time.plusSeconds(1);
        tasks.cleanup();
        assertThat(count("token_revocation_jobs")).isZero();
        assertThat(count("token_revocation_tasks")).isZero();
    }

    @Test
    void unknownIssuerOrMissingRevocationEndpointNeverUsesNetwork() {
        submit("missing-endpoint");
        registrations.registration =
                ClientRegistration.withClientRegistration(registration())
                        .providerConfigurationMetadata(Map.of())
                        .build();
        worker.runOne();
        assertState("PENDING");
        assertThat(calls).hasValue(0);
        assertThat(
                        jdbc.sql("SELECT result_code FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .isEqualTo("CONFIG_UNAVAILABLE");
    }

    @Test
    void disabledWorkerPolicyRequiresExplicitBudgetAttemptsAndRetention() {
        assertThatThrownBy(
                        () ->
                                new CustodyRevocationProperties(
                                        true,
                                        null,
                                        Duration.ofSeconds(5),
                                        3,
                                        Duration.ofSeconds(1),
                                        Duration.ofSeconds(2),
                                        Duration.ofSeconds(20),
                                        Duration.ofSeconds(10),
                                        10))
                .isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(
                        () ->
                                new CustodyRevocationProperties(
                                        true,
                                        Duration.ofSeconds(1),
                                        Duration.ofSeconds(2),
                                        3,
                                        Duration.ofSeconds(1),
                                        Duration.ofSeconds(2),
                                        Duration.ofSeconds(20),
                                        Duration.ofSeconds(10),
                                        10))
                .isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(
                        () ->
                                new TokenRevocationCustody.Policy(
                                        Duration.ofSeconds(5),
                                        0,
                                        Duration.ofSeconds(1),
                                        Duration.ofSeconds(2),
                                        Duration.ofSeconds(10),
                                        Duration.ofSeconds(20),
                                        10))
                .isInstanceOf(SecurityStateException.class);
    }

    @Test
    void crashedClaimsConsumeAttemptBudgetAndIdleTickMarksTaskAndSourceFailed() {
        sessions.end(historicalClient("crash-attempts", true));
        tasks.materialize(
                id -> CustodyRevocationTaskSink.reference(registrations.findByRegistrationId(id)));
        for (int i = 0; i < 3; i++) {
            assertThat(tasks.claim()).isPresent();
            clock.time = clock.time.plusSeconds(5);
        }
        assertThat(worker.runOne()).isFalse();
        assertState("FAILED");
        assertThat(
                        jdbc.sql("SELECT result_code FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .isEqualTo("ATTEMPTS_EXHAUSTED");
        assertThat(
                        jdbc.sql("SELECT state FROM laslog.token_revocation_jobs")
                                .query(String.class)
                                .single())
                .isEqualTo("FAILED");
        assertThat(calls).hasValue(0);
        assertThat(countSecrets()).isOne();
    }

    @Test
    void failedSourceAndTaskEraseAtSecretDeadlineThenDeleteAtReceiptDeadline() {
        sessions.end(historicalClient("failed-source", true));
        endpoint.set(exchange -> respond(exchange, 400, "invalid request"));
        worker.runOne();
        assertState("FAILED");
        assertThat(
                        jdbc.sql("SELECT ciphertext IS NOT NULL FROM laslog.token_revocation_jobs")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        clock.time = clock.time.plusSeconds(10);
        tasks.cleanup();
        assertThat(countSecrets()).isZero();
        assertThat(
                        jdbc.sql("SELECT ciphertext IS NULL FROM laslog.token_revocation_jobs")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        clock.time = clock.time.plusSeconds(20);
        tasks.cleanup();
        assertThat(count("token_revocation_tasks")).isZero();
        assertThat(count("token_revocation_jobs")).isZero();
    }

    @Test
    void revocationDedupSeparatesTokenTypeIssuerClientAndRegistration() {
        var ref = CustodyRevocationTaskSink.reference(registration());
        tasks.accept(ref, "refresh_token", "same-token");
        tasks.accept(ref, "access_token", "same-token");
        tasks.accept(
                new TokenRevocationCustody.Registration(
                        "other-registration", ref.issuer(), ref.clientId()),
                "refresh_token",
                "same-token");
        tasks.accept(
                new TokenRevocationCustody.Registration(
                        ref.id(), "https://other.example", ref.clientId()),
                "refresh_token",
                "same-token");
        tasks.accept(
                new TokenRevocationCustody.Registration(ref.id(), ref.issuer(), "other-client"),
                "refresh_token",
                "same-token");
        assertThat(count("token_revocation_tasks")).isEqualTo(5);
    }

    @Test
    void concurrentSourceImportForAlreadyAcknowledgedTokenRepairsOnlyOwnedRowsWithoutDeadlock()
            throws Exception {
        sessions.end(historicalClient("shared-import", true));
        sessions.end(historicalClient("shared-import", true));
        submit("shared-import-refresh-secret");
        var accepted = tasks.claim().orElseThrow();
        tasks.record(accepted, Outcome.ACKNOWLEDGED, "HTTP_200");
        var start = new CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a =
                    executor.submit(
                            () -> {
                                await(start);
                                return tasks.materialize(
                                        id ->
                                                CustodyRevocationTaskSink.reference(
                                                        registrations.findByRegistrationId(id)));
                            });
            var b =
                    executor.submit(
                            () -> {
                                await(start);
                                return tasks.materialize(
                                        id ->
                                                CustodyRevocationTaskSink.reference(
                                                        registrations.findByRegistrationId(id)));
                            });
            start.countDown();
            assertThat(a.get(5, TimeUnit.SECONDS)).isTrue();
            assertThat(b.get(5, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.token_revocation_jobs WHERE state='ACKNOWLEDGED' AND ciphertext IS NULL")
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
        assertThat(calls).hasValue(0);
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

    private void submit(String token) {
        sink.submit(registration(), token, "refresh_token");
    }

    private ClientRegistration registration() {
        return registrations.findByRegistrationId("las-sso");
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private long countSecrets() {
        return jdbc.sql(
                        "SELECT count(*) FROM laslog.token_revocation_tasks WHERE ciphertext IS NOT NULL")
                .query(Long.class)
                .single();
    }

    private void assertState(String state) {
        assertThat(
                        jdbc.sql("SELECT state FROM laslog.token_revocation_tasks")
                                .query(String.class)
                                .single())
                .isEqualTo(state);
    }

    // Historical encrypted rows are still a source of revocation work, but no browser creates them.
    private LocalLoginHandle historicalClient(String label, boolean withRefresh) {
        var subject = UUID.randomUUID();
        var issued = clock.instant();
        var registration = registration();
        var snapshot =
                new TokenSnapshot(
                        new TokenSnapshot.Token(
                                label + "-access-secret", issued, issued.plusSeconds(900)),
                        withRefresh
                                ? new TokenSnapshot.Token(
                                        label + "-refresh-secret",
                                        issued,
                                        issued.plusSeconds(86400))
                                : null,
                        Set.of("openid"),
                        subject.toString(),
                        "Bearer");
        return sessions.establishInitial(
                UUID.randomUUID().toString(),
                registration.getProviderDetails().getIssuerUri(),
                subject,
                label,
                issued.plusSeconds(60),
                issued.plusSeconds(180),
                registration.getRegistrationId(),
                registration.getClientId(),
                snapshot,
                null,
                false);
    }

    private static void respond(HttpExchange exchange, int status, String value) throws Exception {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) exchange.getResponseBody().write(bytes);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS))
                throw new IllegalStateException("fixture timeout");
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
        }
    }

    static class MutableClock extends Clock {
        volatile Instant time = Instant.now();

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return time;
        }
    }

    static class Registrations implements ClientRegistrationRepository {
        volatile ClientRegistration registration;

        void set(String revoke, String issuer, String client) {
            registration =
                    ClientRegistration.withRegistrationId("las-sso")
                            .clientId(client)
                            .clientSecret("fixture-only-secret")
                            .clientAuthenticationMethod(
                                    ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                            .redirectUri("https://log.example/callback")
                            .authorizationUri(issuer + "/authorize")
                            .tokenUri(issuer + "/token")
                            .jwkSetUri(issuer + "/jwks")
                            .issuerUri(issuer)
                            .providerConfigurationMetadata(Map.of("revocation_endpoint", revoke))
                            .scope("openid")
                            .userNameAttributeName("sub")
                            .build();
        }

        @Override
        public ClientRegistration findByRegistrationId(String id) {
            return "las-sso".equals(id) ? registration : null;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Import(CustodyRevocationConfiguration.class)
    static class Fixture {
        @Bean(name = "custodySessionClock")
        MutableClock clock() {
            return new MutableClock();
        }

        @Bean
        @org.springframework.context.annotation.Primary
        org.las.log.time.TimeAuthority sdkTime(MutableClock clock) {
            return new org.las.log.time.TimeAuthority(
                    clock,
                    () ->
                            java.time.Duration.between(java.time.Instant.EPOCH, clock.instant())
                                    .toNanos());
        }

        @Bean
        SecurityStateProperties fixtureKeys() {
            return new SecurityStateProperties(
                    false,
                    "fixture",
                    Map.of("fixture", java.util.Base64.getEncoder().encodeToString(new byte[32])));
        }

        @Bean(initMethod = "start")
        SessionTokenCustody sessions(
                SessionCustodyMapper mapper,
                PlatformTransactionManager tx,
                org.las.log.time.TimeAuthority authority) {
            return new SessionTokenCustody(
                    mapper,
                    new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32])),
                    tx,
                    authority);
        }

        @Bean
        Registrations registrations() {
            var regs = new Registrations();
            regs.set("https://auth.example/revoke", "https://auth.example", "revocation-fixture");
            return regs;
        }
    }
}
