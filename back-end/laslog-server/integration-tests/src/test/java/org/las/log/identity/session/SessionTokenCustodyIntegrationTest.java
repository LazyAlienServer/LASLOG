package org.las.log.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.identity.c2.FormalStreamStore;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class SessionTokenCustodyIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired SessionCustodyMapper mapper;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JdbcClient jdbc;
    @Autowired ApplicationContext context;
    private final MutableClock clock = new MutableClock();
    private final TokenSnapshotCipher cipher =
            new TokenSnapshotCipher("test", Map.of("test", TokenSnapshotFixtures.key(1)));
    private SessionTokenCustody store;

    @BeforeEach
    void reset() {
        jdbc.sql(
                        "TRUNCATE laslog.local_password_reauthentication,laslog.session_refresh_result_receipts,laslog.token_revocation_jobs,laslog.session_token_refresh_intents,"
                                + "laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        jdbc.sql("UPDATE laslog.bff_process_generation SET generation=NULL").update();
        clock.time = Instant.parse("2026-10-09T00:00:00.123456Z");
        store = nextStore();
    }

    @Test
    void defaultDisabledCleanMigrationCreatesNoLoginOrAuthority() {
        assertThat(context.getBeansOfType(SessionTokenCustody.class)).isEmpty();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.flyway_schema_history WHERE version='4' AND success")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(count("local_login_sessions")).isZero();
        assertThat(count("session_authorized_clients")).isZero();
    }

    @Test
    void independentBrowserSessionsDoNotShareTokensAndAtRestMaterialIsEncrypted() {
        UUID subject = UUID.randomUUID();
        var first = login("browser-a", subject);
        var second = login("browser-b", subject);
        store.saveInitial(first, "las-sso", TokenSnapshotFixtures.snapshot());
        assertThat(store.load(first, "las-sso")).contains(TokenSnapshotFixtures.snapshot());
        assertThat(store.load(second, "las-sso")).isEmpty();
        byte[] bytes =
                jdbc.sql(
                                "SELECT ciphertext FROM laslog.session_authorized_clients WHERE login_id=:id")
                        .param("id", first.loginId())
                        .query(byte[].class)
                        .single();
        assertThat(new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("secret-access", "secret-refresh");
        assertThat(
                        jdbc.sql(
                                        "SELECT http_session_digest FROM laslog.local_login_sessions WHERE login_id=:id")
                                .param("id", first.loginId())
                                .query(String.class)
                                .single())
                .isNotEqualTo("browser-a")
                .hasSize(64);
    }

    @Test
    void authenticatedActivityIsThrottledPerLoginAndCheckOnlyDoesNotRenew() {
        var formal = new java.util.concurrent.atomic.AtomicReference<FormalStreamStore>();
        var sessions =
                new SessionTokenCustody(
                        mapper,
                        cipher,
                        transactions,
                        new org.las.log.time.TimeAuthority(clock, System::nanoTime),
                        null,
                        formal::get);
        sessions.start();
        var stream = new FormalStreamStore(context.getBean(javax.sql.DataSource.class), sessions);
        formal.set(stream);
        var scope =
                new FormalStreamStore.Scope("https://auth.example", UUID.randomUUID().toString());
        var initial = stream.initialize(scope, "epoch");
        stream.observeHead(scope, initial, new FormalStreamStore.Head("epoch", 1, 0));
        var checkpoint = sessions.captureIndependentLogin(scope.issuer(), scope.recipient());
        var start = clock.instant();
        var idle = Duration.ofDays(14);
        var firstDeadline = start.plus(idle);
        var subject = UUID.randomUUID();
        var browserGeneration = UUID.randomUUID();
        java.util.function.Function<UUID, LocalLoginHandle> signIn =
                binding -> {
                    var issue =
                            new SessionTokenCustody.IndependentLogin(
                                    UUID.randomUUID(),
                                    binding,
                                    browserGeneration,
                                    scope.issuer(),
                                    subject,
                                    scope.recipient(),
                                    UUID.randomUUID().toString(),
                                    "epoch",
                                    start,
                                    firstDeadline,
                                    start.plus(Duration.ofDays(30)));
                    return sessions.establishIndependent(
                                    issue,
                                    binding.toString(),
                                    "las-sso",
                                    false,
                                    checkpoint,
                                    () -> true)
                            .orElseThrow();
                };
        var binding = UUID.randomUUID();
        var active = signIn.apply(binding);
        var unattended = signIn.apply(UUID.randomUUID());
        clock.time = start.plusSeconds(300).minusNanos(1_000);
        assertThat(sessions.admitBrowser(active, binding, browserGeneration, idle))
                .isEqualTo(firstDeadline);
        clock.time = start.plusSeconds(300);
        assertThat(sessions.isActive(unattended)).isTrue();
        assertThat(sessions.whileIndependentActive(unattended, () -> true)).isTrue();
        assertThat(sessions.admitBrowser(active, binding, browserGeneration, idle))
                .isEqualTo(firstDeadline.plusSeconds(300));
        clock.time = firstDeadline;
        assertThat(sessions.isActive(unattended)).isFalse();
        assertThat(sessions.isActive(active)).isTrue();
        clock.time = firstDeadline.plusSeconds(300);
        assertThat(sessions.admitBrowser(active, binding, browserGeneration, idle)).isNull();
    }

    @Test
    void operationInitiatorMustMatchAndDoesNotSurviveBrowserRotationOrLogout() {
        var subject = UUID.randomUUID();
        var login = login("initiating-browser", subject);
        String issuer = "https://auth.example";
        assertThat(store.initiatingLogin(UUID.randomUUID(), issuer, subject)).isNull();
        assertThat(store.initiatingLogin(login.loginId(), "https://another.example", subject))
                .isNull();
        assertThat(store.initiatingLogin(login.loginId(), issuer, UUID.randomUUID())).isNull();
        var owner = store.initiatingLogin(login.loginId(), issuer, subject);
        UUID observed = owner.withCurrent(LoginFacts::subject);
        assertThat(observed).isEqualTo(subject);
        var rotated = store.rotate(login, "another-binding").orElseThrow();
        assertThatThrownBy(() -> owner.withCurrent(LoginFacts::subject))
                .isInstanceOf(SecurityStateException.class);
        var current = store.initiatingLogin(rotated.loginId(), issuer, subject);
        store.end(rotated);
        assertThatThrownBy(() -> current.withCurrent(LoginFacts::subject))
                .isInstanceOf(SecurityStateException.class);
    }

    @Test
    void sessionIdRotationKeepsLoginButRejectsOldHandle() {
        var old = login("before", UUID.randomUUID());
        store.saveInitial(old, "las-sso", TokenSnapshotFixtures.snapshot());
        var rotated = store.rotate(old, "after").orElseThrow();
        assertThat(rotated.loginId()).isEqualTo(old.loginId());
        assertThat(store.load(old, "las-sso")).isEmpty();
        assertThat(store.load(rotated, "las-sso")).isPresent();
    }

    @Test
    void endAtomicallyQueuesRecoverableCiphertextAndIsIdempotent() {
        var login = login("end", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        store.end(login);
        store.end(login);
        assertThat(store.load(login, "las-sso")).isEmpty();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
        var encrypted =
                jdbc.sql("SELECT key_id,nonce,ciphertext FROM laslog.token_revocation_jobs")
                        .query(
                                (row, index) ->
                                        new EncryptedTokenSnapshot(
                                                row.getString("key_id"),
                                                row.getBytes("nonce"),
                                                row.getBytes("ciphertext")))
                        .single();
        assertThat(cipher.decrypt(login.processGeneration(), login.loginId(), "las-sso", encrypted))
                .isEqualTo(TokenSnapshotFixtures.snapshot());
        assertThat(
                        jdbc.sql("SELECT state FROM laslog.local_login_sessions")
                                .query(String.class)
                                .single())
                .isEqualTo("ENDED");
    }

    @Test
    void businessLoginCallbackRedactsSessionDetailsAndRollsBackAtTheFirstDeadline() {
        var subject = UUID.randomUUID();
        var handle = login("browser-sensitive", subject);
        store.saveInitial(handle, "las-sso", TokenSnapshotFixtures.snapshot());
        var deadline = clock.time.plusSeconds(60);
        var digest =
                jdbc.sql(
                                "SELECT http_session_digest FROM laslog.local_login_sessions WHERE login_id=:id")
                        .param("id", handle.loginId())
                        .query(String.class)
                        .single();
        var before =
                jdbc.sql(
                                "SELECT revision FROM laslog.session_authorized_clients WHERE login_id=:id")
                        .param("id", handle.loginId())
                        .query(Long.class)
                        .single();
        assertThatThrownBy(
                        () ->
                                store.withCurrentLogin(
                                        handle,
                                        login -> {
                                            assertThat(login.subject()).isEqualTo(subject);
                                            assertThat(login.loginId()).isEqualTo(handle.loginId());
                                            assertThat(login.processGeneration())
                                                    .isEqualTo(handle.processGeneration());
                                            assertThat(login.issuer())
                                                    .isEqualTo("https://auth.example");
                                            assertThat(login.expiresAt()).isEqualTo(deadline);
                                            assertThat(login.toString())
                                                    .doesNotContain(
                                                            "sso-session",
                                                            digest,
                                                            handle.loginId().toString(),
                                                            subject.toString());
                                            assertThat(
                                                            jdbc.sql(
                                                                            "UPDATE laslog.session_authorized_clients SET revision=revision+1 WHERE login_id=:id")
                                                                    .param("id", login.loginId())
                                                                    .update())
                                                    .isOne();
                                            clock.time = deadline;
                                            return true;
                                        }))
                .isInstanceOf(SecurityStateException.class);
        assertThat(clock.time).isEqualTo(deadline);
        assertThat(
                        jdbc.sql(
                                        "SELECT revision FROM laslog.session_authorized_clients WHERE login_id=:id")
                                .param("id", handle.loginId())
                                .query(Long.class)
                                .single())
                .isEqualTo(before);
    }

    @Test
    void exactIdleDeadlineEndsSessionAndQueuesTokensWithoutExtendingLifetime() {
        var login = login("expires", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        clock.time = clock.time.plusSeconds(60);
        assertThat(store.load(login, "las-sso")).isEmpty();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(count("session_authorized_clients")).isZero();
    }

    @Test
    void restartEndsPreviousGenerationKeepsJobsAndRefusesStaleStore() {
        var login = login("restart", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var restarted = nextStore();
        assertThat(restarted.load(login, "las-sso")).isEmpty();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(count("session_authorized_clients")).isZero();
        assertThatThrownBy(() -> store.load(login, "las-sso"))
                .isInstanceOf(SecurityStateException.class);
        nextStore();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void failedQueueCommitRollsBackDatabaseButLatchBlocksReloadUntilRepair() {
        var login = login("failure", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        jdbc.sql(
                        "ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT fixture_reject CHECK(false)")
                .update();
        try {
            assertThatThrownBy(() -> store.end(login))
                    .isInstanceOf(SecurityStateException.class)
                    .hasNoCause();
            assertThat(
                            jdbc.sql("SELECT state FROM laslog.local_login_sessions")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("ACTIVE");
            assertThat(count("session_authorized_clients")).isOne();
            assertThat(count("token_revocation_jobs")).isZero();
            assertThat(store.load(login, "las-sso")).isEmpty();
        } finally {
            jdbc.sql("ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT fixture_reject")
                    .update();
        }
        store.recoverInvalidated();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(store.load(login, "las-sso")).isEmpty();
    }

    @Test
    void staleAndEndedSessionsCannotAcquireNewInitialAuthorizationOrReplaceSnapshot() {
        var login = login("initial-only", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        assertThatThrownBy(
                        () -> store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot()))
                .isInstanceOf(SecurityStateException.class);
        store.end(login);
        assertThatThrownBy(
                        () -> store.saveInitial(login, "other", TokenSnapshotFixtures.snapshot()))
                .isInstanceOf(SecurityStateException.class);
        assertThat(count("session_authorized_clients")).isZero();
    }

    @Test
    void refreshIntentIsSingleFlightAndSuccessfulResultUsesRevisionCas() {
        var login = login("refresh", UUID.randomUUID());
        var original = TokenSnapshotFixtures.snapshot();
        var replacement =
                new TokenSnapshot(
                        new TokenSnapshot.Token(
                                "rotated-access",
                                original.accessToken().issuedAt(),
                                original.accessToken().expiresAt().plusSeconds(300)),
                        new TokenSnapshot.Token(
                                "rotated-refresh", original.refreshToken().issuedAt(), null),
                        original.scopes());
        store.saveInitial(login, "las-sso", original);

        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        assertThat(store.beginRefresh(login, "las-sso")).isEmpty();
        assertThat(store.load(login, "las-sso")).isEmpty();
        assertThat(store.completeRefresh(attempt, replacement)).isTrue();
        assertThat(store.load(login, "las-sso")).contains(replacement);
        assertThat(
                        jdbc.sql(
                                        "SELECT revision FROM laslog.session_authorized_clients WHERE login_id=:id")
                                .param("id", login.loginId())
                                .query(Long.class)
                                .single())
                .isEqualTo(1L);
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.session_token_refresh_intents WHERE attempt_id=:id")
                                .param("id", attempt.attemptId())
                                .query(String.class)
                                .single())
                .isEqualTo("APPLIED");
        assertThat(store.completeRefresh(attempt, replacement)).isTrue();
        assertThat(count("token_revocation_jobs")).isZero();
        assertThatThrownBy(() -> store.completeRefresh(attempt, original))
                .isInstanceOf(SecurityStateException.class);
        assertThat(store.load(login, "las-sso")).contains(replacement);
    }

    @Test
    void competingBeginsHaveOneWinnerAndCannotReuseTheRefreshToken() throws Exception {
        var login = login("competing-refresh", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first =
                    executor.submit(
                            () -> {
                                await(start);
                                return store.beginRefresh(login, "las-sso");
                            });
            var second =
                    executor.submit(
                            () -> {
                                await(start);
                                return store.beginRefresh(login, "las-sso");
                            });
            start.countDown();
            assertThat(
                            java.util.List.of(
                                    first.get(10, java.util.concurrent.TimeUnit.SECONDS)
                                            .isPresent(),
                                    second.get(10, java.util.concurrent.TimeUnit.SECONDS)
                                            .isPresent()))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(count("session_token_refresh_intents")).isOne();
        assertThat(store.load(login, "las-sso")).isEmpty();
    }

    @Test
    void completedRefreshNeverReplacesACompetingLogout() throws Exception {
        var login = login("race-refresh-logout", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var refresh =
                    executor.submit(
                            () -> {
                                await(start);
                                return store.completeRefresh(
                                        attempt, TokenSnapshotFixtures.snapshot());
                            });
            var logout =
                    executor.submit(
                            () -> {
                                await(start);
                                store.end(login);
                            });
            start.countDown();
            refresh.get(10, java.util.concurrent.TimeUnit.SECONDS);
            logout.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(store.load(login, "las-sso")).isEmpty();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isBetween(1L, 2L);
    }

    @Test
    void refreshResultAfterLogoutIsQueuedAndCannotReopenSession() {
        var login = login("refresh-logout", UUID.randomUUID());
        var original = TokenSnapshotFixtures.snapshot();
        var replacement =
                new TokenSnapshot(
                        new TokenSnapshot.Token(
                                "late-access", original.accessToken().issuedAt(), null),
                        original.refreshToken(),
                        original.scopes());
        store.saveInitial(login, "las-sso", original);
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        store.end(login);

        assertThat(store.completeRefresh(attempt, replacement)).isFalse();
        assertThat(store.load(login, "las-sso")).isEmpty();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isEqualTo(2L);
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.session_token_refresh_intents WHERE attempt_id=:id")
                                .param("id", attempt.attemptId())
                                .query(String.class)
                                .single())
                .isEqualTo("QUEUED");
        assertThat(store.completeRefresh(attempt, replacement)).isFalse();
        assertThat(count("token_revocation_jobs")).isEqualTo(2L);
    }

    @Test
    void abandonedRefreshEndsSessionAndQueuesOriginalMaterial() {
        var login = login("refresh-abandon", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();

        store.abandonRefresh(attempt);

        assertThat(store.load(login, "las-sso")).isEmpty();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.session_token_refresh_intents WHERE attempt_id=:id")
                                .param("id", attempt.attemptId())
                                .query(String.class)
                                .single())
                .isEqualTo("UNCERTAIN");
    }

    @Test
    void restartMarksPendingRefreshUncertainAndDoesNotRestoreOldSnapshot() {
        var login = login("refresh-restart", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        nextStore();

        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.session_token_refresh_intents WHERE attempt_id=:id")
                                .param("id", attempt.attemptId())
                                .query(String.class)
                                .single())
                .isEqualTo("UNCERTAIN");
        assertThatThrownBy(() -> store.load(login, "las-sso"))
                .isInstanceOf(SecurityStateException.class);
        assertThat(store.completeRefresh(attempt, TokenSnapshotFixtures.snapshot())).isFalse();
        assertThat(count("token_revocation_jobs")).isEqualTo(2L);
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.session_token_refresh_intents WHERE attempt_id=:id")
                                .param("id", attempt.attemptId())
                                .query(String.class)
                                .single())
                .isEqualTo("QUEUED");
    }

    @Test
    void failedRemoteResultSaveLatchesOldTokenAndRecoveryQueuesBothSnapshots() {
        var login = login("refresh-save-failure", UUID.randomUUID());
        var old = TokenSnapshotFixtures.snapshot();
        var next =
                new TokenSnapshot(
                        new TokenSnapshot.Token(
                                "returned-access", old.accessToken().issuedAt(), null),
                        new TokenSnapshot.Token(
                                "returned-refresh", old.refreshToken().issuedAt(), null),
                        old.scopes());
        store.saveInitial(login, "las-sso", old);
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        jdbc.sql(
                        "ALTER TABLE laslog.session_authorized_clients ADD CONSTRAINT fixture_reject_revision CHECK(revision=0)")
                .update();
        try {
            assertThatThrownBy(() -> store.completeRefresh(attempt, next))
                    .isInstanceOf(SecurityStateException.class)
                    .hasNoCause();
            assertThat(
                            jdbc.sql("SELECT revision FROM laslog.session_authorized_clients")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(store.load(login, "las-sso")).isEmpty();
            assertThat(count("token_revocation_jobs")).isZero();
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.session_authorized_clients DROP CONSTRAINT fixture_reject_revision")
                    .update();
        }
        store.recoverInvalidated();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isEqualTo(2L);
        var snapshots =
                jdbc.sql(
                                "SELECT process_generation,key_id,nonce,ciphertext FROM laslog.token_revocation_jobs")
                        .query(
                                (row, index) ->
                                        cipher.decrypt(
                                                row.getObject("process_generation", UUID.class),
                                                login.loginId(),
                                                "las-sso",
                                                new EncryptedTokenSnapshot(
                                                        row.getString("key_id"),
                                                        row.getBytes("nonce"),
                                                        row.getBytes("ciphertext"))))
                        .list();
        assertThat(snapshots).containsExactlyInAnyOrder(old, next);
        assertThat(
                        jdbc.sql(
                                        "SELECT state FROM laslog.session_token_refresh_intents WHERE attempt_id=:id")
                                .param("id", attempt.attemptId())
                                .query(String.class)
                                .single())
                .isEqualTo("QUEUED");
    }

    @Test
    void remoteFailureAndDatabaseFailureKeepOriginalMaterialUntilRepair() {
        var login = login("refresh-abandon-failure", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        jdbc.sql(
                        "ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT fixture_reject CHECK(false)")
                .update();
        try {
            assertThatThrownBy(() -> store.abandonRefresh(attempt))
                    .isInstanceOf(SecurityStateException.class);
            assertThat(store.load(login, "las-sso")).isEmpty();
            assertThat(count("session_authorized_clients")).isOne();
        } finally {
            jdbc.sql("ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT fixture_reject")
                    .update();
        }
        store.recoverInvalidated();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void failureBeforeFirstDatabaseReadRetainsReturnedTokenForRecovery() {
        var login = login("first-read-failure", UUID.randomUUID());
        var original = TokenSnapshotFixtures.snapshot();
        var returned =
                new TokenSnapshot(
                        new TokenSnapshot.Token("returned-before-db-read", clock.time, null),
                        new TokenSnapshot.Token("rotated-before-db-read", clock.time, null),
                        original.scopes());
        store.saveInitial(login, "las-sso", original);
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        jdbc.sql(
                        "ALTER TABLE laslog.bff_process_generation RENAME TO fixture_unavailable_generation")
                .update();
        try {
            assertThatThrownBy(() -> store.completeRefresh(attempt, returned))
                    .isInstanceOf(SecurityStateException.class)
                    .hasNoCause();
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.fixture_unavailable_generation RENAME TO bff_process_generation")
                    .update();
        }
        assertThat(store.load(login, "las-sso")).isEmpty();
        store.recoverInvalidated();
        assertThat(count("session_authorized_clients")).isZero();
        var snapshots =
                jdbc.sql("SELECT key_id,nonce,ciphertext FROM laslog.token_revocation_jobs")
                        .query(
                                (row, index) ->
                                        cipher.decrypt(
                                                login.processGeneration(),
                                                login.loginId(),
                                                "las-sso",
                                                new EncryptedTokenSnapshot(
                                                        row.getString("key_id"),
                                                        row.getBytes("nonce"),
                                                        row.getBytes("ciphertext"))))
                        .list();
        assertThat(snapshots).containsExactlyInAnyOrder(original, returned);
    }

    @Test
    void oldReceiptAndDelayedFailureCannotReplaceOrInvalidateLaterRefresh() {
        var login = login("two-refreshes", UUID.randomUUID());
        var original = TokenSnapshotFixtures.snapshot();
        var first =
                new TokenSnapshot(
                        new TokenSnapshot.Token("first-access", clock.time, null),
                        new TokenSnapshot.Token("first-refresh", clock.time, null),
                        original.scopes());
        var second =
                new TokenSnapshot(
                        new TokenSnapshot.Token("second-access", clock.time, null),
                        new TokenSnapshot.Token("second-refresh", clock.time, null),
                        original.scopes());
        store.saveInitial(login, "las-sso", original);
        var firstAttempt = store.beginRefresh(login, "las-sso").orElseThrow();
        assertThat(store.completeRefresh(firstAttempt, first)).isTrue();
        var secondAttempt = store.beginRefresh(login, "las-sso").orElseThrow();
        assertThat(store.completeRefresh(firstAttempt, first)).isFalse();
        assertThat(store.completeRefresh(secondAttempt, second)).isTrue();
        store.abandonRefresh(firstAttempt);
        assertThat(store.completeRefresh(firstAttempt, first)).isFalse();
        assertThat(store.load(login, "las-sso")).contains(second);
        store.end(login);
        assertThat(store.completeRefresh(firstAttempt, first)).isFalse();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(count("session_refresh_result_receipts")).isEqualTo(2L);
    }

    @Test
    void failedIntentCreationNeverReturnsRefreshCredentialOrBlocksExistingClient() {
        var login = login("begin-failure", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        jdbc.sql(
                        "ALTER TABLE laslog.session_token_refresh_intents ADD CONSTRAINT fixture_reject CHECK(false)")
                .update();
        try {
            assertThatThrownBy(() -> store.beginRefresh(login, "las-sso"))
                    .isInstanceOf(SecurityStateException.class)
                    .hasNoCause();
            assertThat(count("session_token_refresh_intents")).isZero();
            assertThat(store.load(login, "las-sso")).contains(TokenSnapshotFixtures.snapshot());
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.session_token_refresh_intents DROP CONSTRAINT fixture_reject")
                    .update();
        }
    }

    @Test
    void failedLateResultQueueRetainsResultForRetryWithoutReopeningLogin() {
        var login = login("late-queue-failure", UUID.randomUUID());
        var next =
                new TokenSnapshot(
                        new TokenSnapshot.Token("late-access", clock.time, null),
                        new TokenSnapshot.Token("late-refresh", clock.time, null),
                        java.util.Set.of("openid"));
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        store.end(login);
        jdbc.sql(
                        "ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT fixture_reject_new "
                                + "CHECK(source_id='00000000-0000-0000-0000-000000000000'::uuid)")
                .update();
        try {
            assertThatThrownBy(() -> store.completeRefresh(attempt, next))
                    .isInstanceOf(SecurityStateException.class);
            assertThat(count("session_refresh_result_receipts")).isZero();
            assertThat(count("token_revocation_jobs")).isOne();
            assertThat(store.load(login, "las-sso")).isEmpty();
        } finally {
            jdbc.sql("ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT fixture_reject_new")
                    .update();
        }
        store.recoverInvalidated();
        assertThat(store.completeRefresh(attempt, next)).isFalse();
        store.recoverInvalidated();
        assertThat(count("token_revocation_jobs")).isEqualTo(2L);
        assertThat(count("session_refresh_result_receipts")).isOne();
    }

    @Test
    void staleRevisionQueuesResultInsteadOfReportingSuccessfulCas() {
        var login = login("stale-revision", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        jdbc.sql(
                        "UPDATE laslog.session_authorized_clients SET revision=revision+1 WHERE login_id=:id")
                .param("id", login.loginId())
                .update();
        assertThat(store.completeRefresh(attempt, TokenSnapshotFixtures.snapshot())).isFalse();
        assertThat(store.load(login, "las-sso")).isEmpty();
        assertThat(count("token_revocation_jobs")).isEqualTo(2L);
        assertThat(
                        jdbc.sql("SELECT disposition FROM laslog.session_refresh_result_receipts")
                                .query(String.class)
                                .single())
                .isEqualTo("QUEUED");
    }

    @Test
    void missingOrExpiredRefreshCredentialCreatesNoIntent() {
        var missing = login("no-refresh", UUID.randomUUID());
        var expired = login("expired-refresh", UUID.randomUUID());
        var access = TokenSnapshotFixtures.snapshot().accessToken();
        store.saveInitial(missing, "las-sso", new TokenSnapshot(access, null, java.util.Set.of()));
        store.saveInitial(
                expired,
                "las-sso",
                new TokenSnapshot(
                        access,
                        new TokenSnapshot.Token(
                                "expired-refresh", clock.time.minusSeconds(30), clock.time),
                        java.util.Set.of()));
        assertThat(store.beginRefresh(missing, "las-sso")).isEmpty();
        assertThat(store.beginRefresh(expired, "las-sso")).isEmpty();
        assertThat(count("session_token_refresh_intents")).isZero();
    }

    @Test
    void completionRechecksExpiryAfterActualClientRowLockWait() throws Exception {
        var login = login("refresh-client-wait", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var attempt = store.beginRefresh(login, "las-sso").orElseThrow();
        try (var connection =
                        java.sql.DriverManager.getConnection(
                                POSTGRES.getJdbcUrl(),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword());
                var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try (var statement =
                    connection.prepareStatement(
                            "SELECT login_id FROM laslog.session_authorized_clients WHERE login_id=? FOR UPDATE")) {
                statement.setObject(1, login.loginId());
                statement.executeQuery().close();
            }
            var completion =
                    executor.submit(
                            () -> store.completeRefresh(attempt, TokenSnapshotFixtures.snapshot()));
            boolean waiting = false;
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline) {
                waiting =
                        jdbc.sql(
                                        "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' "
                                                + "AND query LIKE '%session_authorized_clients%')")
                                .query(Boolean.class)
                                .single();
                if (waiting) break;
                Thread.sleep(10);
            }
            clock.time = clock.time.plusSeconds(60);
            connection.commit();
            assertThat(waiting).isTrue();
            assertThat(completion.get(10, java.util.concurrent.TimeUnit.SECONDS)).isFalse();
        }
        assertThat(store.load(login, "las-sso")).isEmpty();
        assertThat(count("token_revocation_jobs")).isEqualTo(2L);
    }

    @Test
    void concurrentInitialSaveAndEndCannotLeaveUsableAuthorization() throws Exception {
        var login = login("save-end-race", UUID.randomUUID());
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var save =
                    executor.submit(
                            () -> {
                                await(start);
                                try {
                                    store.saveInitial(
                                            login, "las-sso", TokenSnapshotFixtures.snapshot());
                                    return true;
                                } catch (SecurityStateException exception) {
                                    return false;
                                }
                            });
            var end =
                    executor.submit(
                            () -> {
                                await(start);
                                store.end(login);
                            });
            start.countDown();
            boolean saved = save.get(10, java.util.concurrent.TimeUnit.SECONDS);
            end.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(count("token_revocation_jobs")).isEqualTo(saved ? 1 : 0);
        }
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(store.load(login, "las-sso")).isEmpty();
    }

    @Test
    void oldHandleLogoutStillEndsRotatedStableLogin() {
        var before = login("old-logout", UUID.randomUUID());
        store.saveInitial(before, "las-sso", TokenSnapshotFixtures.snapshot());
        var after = store.rotate(before, "new-logout").orElseThrow();
        store.end(before);
        assertThat(store.load(after, "las-sso")).isEmpty();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(count("session_authorized_clients")).isZero();
    }

    @Test
    void failedStartupDoesNotPublishGenerationOrPartiallyEndOldSessions() {
        var login = login("startup-rollback", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        var next =
                new SessionTokenCustody(
                        mapper,
                        cipher,
                        transactions,
                        new org.las.log.time.TimeAuthority(
                                clock,
                                () ->
                                        java.time.Duration.between(
                                                        java.time.Instant.EPOCH, clock.instant())
                                                .toNanos()));
        jdbc.sql(
                        "ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT fixture_reject CHECK(false)")
                .update();
        try {
            assertThatThrownBy(next::start).isInstanceOf(SecurityStateException.class);
            assertThat(store.load(login, "las-sso")).isPresent();
            assertThat(count("token_revocation_jobs")).isZero();
            assertThatThrownBy(() -> next.load(login, "las-sso"))
                    .isInstanceOf(SecurityStateException.class);
        } finally {
            jdbc.sql("ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT fixture_reject")
                    .update();
        }
        next.start();
        assertThat(next.load(login, "las-sso")).isEmpty();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void deadlineIsRecheckedAfterActualPostgresLockWait() throws Exception {
        var login = login("wait-expiry", UUID.randomUUID());
        store.saveInitial(login, "las-sso", TokenSnapshotFixtures.snapshot());
        try (var connection =
                        java.sql.DriverManager.getConnection(
                                POSTGRES.getJdbcUrl(),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword());
                var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try (var statement =
                    connection.prepareStatement(
                            "SELECT login_id FROM laslog.local_login_sessions WHERE login_id=? FOR UPDATE")) {
                statement.setObject(1, login.loginId());
                statement.executeQuery().close();
            }
            var read = executor.submit(() -> store.load(login, "las-sso"));
            boolean waiting = false;
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline) {
                waiting =
                        jdbc.sql(
                                        "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%local_login_sessions%')")
                                .query(Boolean.class)
                                .single();
                if (waiting) break;
                Thread.sleep(10);
            }
            clock.time = clock.time.plusSeconds(60);
            connection.commit();
            assertThat(waiting).isTrue();
            assertThat(read.get(10, java.util.concurrent.TimeUnit.SECONDS)).isEmpty();
        }
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void realV3UpgradePreservesObservationsAndStartsWithEmptySecurityState() throws Exception {
        String database = "custody_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
            Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("3")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            fixture.sql(
                            "INSERT INTO laslog.sso_deleted_principals(issuer,subject) VALUES ('https://auth.example',:subject)")
                    .param("subject", UUID.randomUUID())
                    .update();
            Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.sso_deleted_principals")
                                    .query(Long.class)
                                    .single())
                    .isOne();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.local_login_sessions")
                                    .query(Long.class)
                                    .single())
                    .isZero();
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

    @Test
    void upgradingV4PreservesEncryptedClientAndAddsRevisionAndRefreshIntent() throws Exception {
        String database = "refresh_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
            Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("4")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            var loginId = UUID.randomUUID();
            var process = UUID.randomUUID();
            fixture.sql(
                            """
                    INSERT INTO laslog.local_login_sessions
                        (login_id,process_generation,issuer,subject,http_session_digest,created_at,
                         idle_expires_at,absolute_expires_at,state)
                    VALUES (:login,:process,'https://auth.example',:subject,:digest,
                            now(),now()+interval '1 minute',now()+interval '10 minutes','ACTIVE')
                    """)
                    .param("login", loginId)
                    .param("process", process)
                    .param("subject", UUID.randomUUID())
                    .param("digest", "a".repeat(64))
                    .update();
            fixture.sql(
                            """
                    INSERT INTO laslog.session_authorized_clients
                        (login_id,registration_id,process_generation,key_id,nonce,ciphertext)
                    VALUES (:login,'las-sso',:process,'test',:nonce,:ciphertext)
                    """)
                    .param("login", loginId)
                    .param("process", process)
                    .param("nonce", new byte[12])
                    .param("ciphertext", new byte[17])
                    .update();
            Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();

            assertThat(
                            fixture.sql(
                                            "SELECT revision FROM laslog.session_authorized_clients WHERE login_id=:login")
                                    .param("login", loginId)
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.session_token_refresh_intents")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM public.flyway_schema_history WHERE version='5' AND success")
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

    private SessionTokenCustody nextStore() {
        var next =
                new SessionTokenCustody(
                        mapper,
                        cipher,
                        transactions,
                        new org.las.log.time.TimeAuthority(
                                clock,
                                () ->
                                        java.time.Duration.between(
                                                        java.time.Instant.EPOCH, clock.instant())
                                                .toNanos()));
        next.start();
        return next;
    }

    private LocalLoginHandle login(String sessionId, UUID subject) {
        return store.establish(
                sessionId,
                "https://auth.example",
                subject,
                "sso-session",
                clock.time.plusSeconds(60),
                clock.time.plusSeconds(600));
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private static void await(java.util.concurrent.CountDownLatch latch) {
        try {
            if (!latch.await(10, java.util.concurrent.TimeUnit.SECONDS))
                throw new IllegalStateException("fixture timeout");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("fixture interrupted");
        }
    }

    private static final class MutableClock extends Clock {
        volatile Instant time;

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
}
