package org.las.log.identity.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class SsoAccessObservationServiceTest {

    private static final HttpServer SSO = fixture();
    private static final AtomicInteger HTTP_CALLS = new AtomicInteger();
    private static final AtomicReference<String> HTTP_EPOCH = new AtomicReference<>("epoch-a");
    private static final AtomicInteger HTTP_VERSION = new AtomicInteger(1);

    @DynamicPropertySource
    static void ssoConfiguration(DynamicPropertyRegistry values) {
        values.add("laslog.sso.access.enabled", () -> "true");
        values.add("laslog.sso.access.issuer", () -> "https://auth.example");
        values.add(
                "laslog.sso.access.query-base-uri",
                () -> "http://127.0.0.1:" + SSO.getAddress().getPort());
        values.add("laslog.sso.access.client-id", () -> "fixture-client");
        values.add("laslog.sso.access.client-secret", () -> "fixture-only-secret");
    }

    @AfterAll
    static void stopFixture() {
        SSO.stop(0);
    }

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired JdbcSsoAccessObservationRepository repository;
    @Autowired SsoAccessObservationService configuredService;
    @Autowired PlatformTransactionManager transactions;

    @BeforeEach
    void clearObservations() {
        HTTP_EPOCH.set("epoch-a");
        HTTP_VERSION.set(1);
        jdbc.sql(
                        "TRUNCATE laslog.observed_sso_access, laslog.sso_access_epoch_barrier, "
                                + "laslog.sso_retired_access_epochs, laslog.sso_deleted_principals")
                .update();
    }

    @Test
    void sameCompleteFactsRefreshPreservesCapturedProofAndExecutesProtectedCallbackOnce() {
        var clock = new MutableClock(Instant.parse("2026-11-05T00:00:00Z"));
        var state = allowed(1, clock.instant());
        var access = service(ignored -> state, clock);
        UUID subject = UUID.randomUUID();
        var captured = access.refresh(subject);
        clock.current = clock.current.minusSeconds(1);
        var replacement = access.refresh(subject);
        clock.advance(Duration.ofSeconds(2));
        assertThat(replacement.state()).isEqualTo(captured.state());
        assertThat(replacement.issuanceOrder()).isGreaterThan(captured.issuanceOrder());
        assertThat(replacement.queryStartedAt()).isBefore(captured.queryStartedAt());
        jdbc.sql(
                        "CREATE TABLE IF NOT EXISTS public.sso_protected_callback_fixture(id uuid PRIMARY KEY)")
                .update();
        UUID marker = UUID.randomUUID();
        var calls = new AtomicInteger();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.sso_protected_callback_fixture WHERE id=:id")
                                .param("id", marker)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        access.withCurrent(
                                captured,
                                () -> {
                                    calls.incrementAndGet();
                                    jdbc.sql(
                                                    "INSERT INTO public.sso_protected_callback_fixture VALUES(:id)")
                                            .param("id", marker)
                                            .update();
                                    return "protected";
                                }))
                .isEqualTo("protected");
        assertThat(calls).hasValue(1);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.sso_protected_callback_fixture WHERE id=:id")
                                .param("id", marker)
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void completeFactsCompatibilityDoesNotGrantAllowedDecisionOrRequireReplacementTiming() {
        var clock = new MutableClock(Instant.parse("2026-11-05T00:00:00Z"));
        var state = denied(1, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant());
        var access = service(ignored -> state, clock);
        var captured = access.refresh(UUID.randomUUID());
        clock.advance(Duration.ofSeconds(1));
        // Another service commits its own timing after the DB row; captured proof remains the only
        // proof used here.
        var other = service(ignored -> state, clock);
        var replacement = other.refresh(captured.subject());
        assertThat(replacement.queryId()).isNotEqualTo(captured.queryId());
        assertThat(access.withCurrent(captured, () -> captured.state().decision()))
                .isEqualTo(SsoAccessState.Decision.DENIED);
    }

    @Test
    void protectedReadRejectsChangedCompleteStateAndInvalidCurrentEligibility() {
        for (String change :
                java.util.List.of(
                        "version",
                        "changedAt",
                        "decision",
                        "reason",
                        "blocked",
                        "epoch",
                        "retired",
                        "conflict",
                        "exact-watermark",
                        "replacement-watermark",
                        "older-query",
                        "future-query",
                        "expired-current",
                        "foreign-subject",
                        "foreign-issuer",
                        "altered-deadline",
                        "missing-timing",
                        "old-expired")) {
            clearObservations();
            var clock = new MutableClock(Instant.parse("2026-11-05T00:00:00Z"));
            var initial =
                    change.equals("reason")
                            ? denied(1, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant())
                            : allowed(1, clock.instant());
            var response = new AtomicReference<>(initial);
            var access = service(ignored -> response.get(), clock);
            var captured = access.refresh(UUID.randomUUID());
            clock.advance(Duration.ofSeconds(1));
            switch (change) {
                case "version" -> {
                    response.set(allowed(2, initial.changedAt()));
                    access.refresh(captured.subject());
                }
                case "changedAt" -> {
                    response.set(allowed(1, initial.changedAt().plusSeconds(1)));
                    assertThatThrownBy(() -> access.refresh(captured.subject()))
                            .isInstanceOf(SsoStateUnavailableException.class);
                }
                case "decision" -> {
                    response.set(denied(2, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant()));
                    access.refresh(captured.subject());
                }
                case "reason" -> {
                    response.set(
                            denied(2, SsoAccessState.Reason.DELETION_PENDING, initial.changedAt()));
                    access.refresh(captured.subject());
                }
                case "blocked" ->
                        jdbc.sql(
                                        "UPDATE laslog.sso_access_epoch_barrier SET blocked=true WHERE issuer=:i")
                                .param("i", captured.issuer())
                                .update();
                case "epoch" -> {
                    response.set(inEpoch("epoch-b", allowed(1, clock.instant())));
                    assertThatThrownBy(() -> access.refresh(captured.subject()))
                            .isInstanceOf(SsoStateUnavailableException.class);
                }
                case "retired" ->
                        jdbc.sql(
                                        "INSERT INTO laslog.sso_retired_access_epochs(issuer,state_epoch) VALUES(:i,:e)")
                                .param("i", captured.issuer())
                                .param("e", captured.state().stateEpoch())
                                .update();
                case "conflict" ->
                        jdbc.sql(
                                        "UPDATE laslog.observed_sso_access SET conflicted=true WHERE subject=:s")
                                .param("s", captured.subject())
                                .update();
                case "exact-watermark" ->
                        jdbc.sql(
                                        "UPDATE laslog.observed_sso_access SET security_effects_eligible=false WHERE subject=:s")
                                .param("s", captured.subject())
                                .update();
                case "replacement-watermark" ->
                        repository.recordExpiredWatermark(
                                observation(captured.subject(), initial, clock.instant()),
                                repository.generation(captured.issuer()));
                case "older-query" ->
                        jdbc.sql(
                                        "UPDATE laslog.observed_sso_access SET query_id=:q,issuance_order=:order WHERE subject=:s")
                                .param("q", UUID.randomUUID())
                                .param("order", captured.issuanceOrder() - 1)
                                .param("s", captured.subject())
                                .update();
                case "future-query" ->
                        jdbc.sql(
                                        "UPDATE laslog.observed_sso_access SET query_id=:q,issuance_order=:order,query_started_at=:start,valid_until=:until WHERE subject=:s")
                                .param("q", UUID.randomUUID())
                                .param("order", repository.issueQueryOrder())
                                .param(
                                        "start",
                                        clock.instant().plusSeconds(1).atOffset(ZoneOffset.UTC))
                                .param(
                                        "until",
                                        clock.instant().plusSeconds(61).atOffset(ZoneOffset.UTC))
                                .param("s", captured.subject())
                                .update();
                case "expired-current" ->
                        jdbc.sql(
                                        "UPDATE laslog.observed_sso_access SET query_id=:q,issuance_order=:order,valid_until=:until WHERE subject=:s")
                                .param("q", UUID.randomUUID())
                                .param("order", repository.issueQueryOrder())
                                .param("until", clock.instant().atOffset(ZoneOffset.UTC))
                                .param("s", captured.subject())
                                .update();
                case "old-expired" -> {
                    clock.advance(Duration.ofSeconds(29));
                    access.refresh(captured.subject());
                    clock.advance(Duration.ofSeconds(30));
                }
                default -> {}
            }
            var supplied =
                    switch (change) {
                        case "foreign-subject" ->
                                new SsoAccessObservation(
                                        captured.issuer(),
                                        UUID.randomUUID(),
                                        captured.state(),
                                        captured.queryId(),
                                        captured.issuanceOrder(),
                                        captured.queryStartedAt(),
                                        captured.validUntil(),
                                        false);
                        case "foreign-issuer" ->
                                new SsoAccessObservation(
                                        "https://other.example",
                                        captured.subject(),
                                        captured.state(),
                                        captured.queryId(),
                                        captured.issuanceOrder(),
                                        captured.queryStartedAt(),
                                        captured.validUntil(),
                                        false);
                        case "altered-deadline" ->
                                new SsoAccessObservation(
                                        captured.issuer(),
                                        captured.subject(),
                                        captured.state(),
                                        captured.queryId(),
                                        captured.issuanceOrder(),
                                        captured.queryStartedAt().plusSeconds(1),
                                        captured.validUntil().plusSeconds(1),
                                        false);
                        default -> captured;
                    };
            var consumer =
                    change.equals("missing-timing") ? service(ignored -> initial, clock) : access;
            var calls = new AtomicInteger();
            assertThatThrownBy(
                            () ->
                                    consumer.withCurrent(
                                            supplied,
                                            () -> {
                                                calls.incrementAndGet();
                                                return "must-not-run";
                                            }))
                    .as(change)
                    .isInstanceOf(SsoStateUnavailableException.class);
            assertThat(calls).as(change).hasValue(0);
        }
    }

    @Test
    void multiProofCompatibilityIsAtomicAndCallsOnceInStableOwnerOrder() {
        var clock = new MutableClock(Instant.parse("2026-11-05T00:00:00Z"));
        var response = new AtomicReference<>(allowed(1, clock.instant()));
        var access = service(ignored -> response.get(), clock);
        var first = access.refresh(UUID.randomUUID());
        var second = access.refresh(UUID.randomUUID());
        clock.advance(Duration.ofSeconds(1));
        access.refresh(first.subject());
        access.refresh(second.subject());
        var calls = new AtomicInteger();
        assertThat(
                        access.withCurrentAll(
                                java.util.List.of(second, first, second),
                                () -> calls.incrementAndGet()))
                .isOne();
        response.set(allowed(2, clock.instant()));
        access.refresh(second.subject());
        jdbc.sql(
                        "CREATE TABLE IF NOT EXISTS public.sso_protected_callback_fixture(id uuid PRIMARY KEY)")
                .update();
        UUID marker = UUID.randomUUID();
        assertThatThrownBy(
                        () ->
                                access.withCurrentAll(
                                        java.util.List.of(second, first),
                                        () -> {
                                            calls.incrementAndGet();
                                            jdbc.sql(
                                                            "INSERT INTO public.sso_protected_callback_fixture VALUES(:id)")
                                                    .param("id", marker)
                                                    .update();
                                            return "must-not-run";
                                        }))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(calls).hasValue(1);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM public.sso_protected_callback_fixture WHERE id=:id")
                                .param("id", marker)
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void replacementCannotExtendOldDeadlineAndShorterCurrentDeadlineAlsoRollsBack() {
        jdbc.sql(
                        "CREATE TABLE IF NOT EXISTS public.sso_protected_callback_fixture(id uuid PRIMARY KEY)")
                .update();
        for (boolean shorter : java.util.List.of(false, true))
            for (boolean atCommit : java.util.List.of(false, true)) {
                clearObservations();
                var clock = new MutableClock(Instant.parse("2026-11-05T00:00:00Z"));
                var state = allowed(1, clock.instant());
                var access = service(ignored -> state, clock);
                var captured = access.refresh(UUID.randomUUID());
                clock.advance(Duration.ofSeconds(1));
                access.refresh(captured.subject());
                if (shorter)
                    jdbc.sql(
                                    "UPDATE laslog.observed_sso_access SET valid_until=:until WHERE subject=:s")
                            .param("until", clock.instant().plusSeconds(1).atOffset(ZoneOffset.UTC))
                            .param("s", captured.subject())
                            .update();
                Duration remaining = Duration.ofSeconds(shorter ? 1 : 59);
                UUID marker = UUID.randomUUID();
                var calls = new AtomicInteger();
                assertThatThrownBy(
                                () ->
                                        access.withCurrent(
                                                captured,
                                                () -> {
                                                    calls.incrementAndGet();
                                                    jdbc.sql(
                                                                    "INSERT INTO public.sso_protected_callback_fixture VALUES(:id)")
                                                            .param("id", marker)
                                                            .update();
                                                    if (atCommit)
                                                        org.springframework.transaction.support
                                                                .TransactionSynchronizationManager
                                                                .registerSynchronization(
                                                                        new org.springframework
                                                                                .transaction.support
                                                                                .TransactionSynchronization() {
                                                                            public int getOrder() {
                                                                                return Integer
                                                                                                .MAX_VALUE
                                                                                        - 1;
                                                                            }

                                                                            public void
                                                                                    beforeCommit(
                                                                                            boolean
                                                                                                    readOnly) {
                                                                                clock.advance(
                                                                                        remaining);
                                                                            }
                                                                        });
                                                    else clock.advance(remaining);
                                                    return "returned-before-commit";
                                                }))
                        .isInstanceOf(RuntimeException.class);
                assertThat(calls).hasValue(1);
                assertThat(
                                jdbc.sql(
                                                "SELECT count(*) FROM public.sso_protected_callback_fixture WHERE id=:id")
                                        .param("id", marker)
                                        .query(Long.class)
                                        .single())
                        .isZero();
            }
    }

    @Test
    void persistsObservationAndDoesNotLetAnOlderVersionReplaceIt() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        AtomicReference<SsoAccessState> response =
                new AtomicReference<>(allowed(2, clock.instant()));
        var client = (SsoServiceAccessClient) ignored -> response.get();
        var service =
                new SsoAccessObservationService(
                        client,
                        repository,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, clock::nanoTime),
                        null);

        SsoAccessObservation first = service.refresh(subject);
        response.set(denied(1, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant()));
        SsoAccessObservation afterOlder = service.refresh(subject);

        assertThat(first.state().version()).isEqualTo(2);
        assertThat(afterOlder.state()).isEqualTo(first.state());
        assertThat(
                        jdbc.sql(
                                        "SELECT state_version FROM laslog.observed_sso_access WHERE subject = :subject")
                                .param("subject", subject)
                                .query(Long.class)
                                .single())
                .isEqualTo(2L);
    }

    @Test
    void sameVersionConflictingDecisionFailsClosedAndPersistsConflict() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        AtomicReference<SsoAccessState> response =
                new AtomicReference<>(allowed(4, clock.instant()));
        var service =
                new SsoAccessObservationService(
                        (ignored) -> response.get(),
                        repository,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, clock::nanoTime),
                        null);
        service.refresh(subject);
        response.set(denied(4, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant()));

        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(
                        jdbc.sql(
                                        "SELECT conflicted FROM laslog.observed_sso_access WHERE subject = :subject")
                                .param("subject", subject)
                                .query(Boolean.class)
                                .single())
                .isTrue();
    }

    @Test
    void expiredObservationIsNotServedWhenSsoIsUnavailable() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        AtomicInteger calls = new AtomicInteger();
        var service =
                new SsoAccessObservationService(
                        ignored -> {
                            if (calls.incrementAndGet() > 1)
                                throw new SsoStateUnavailableException();
                            return allowed(1, clock.instant());
                        },
                        repository,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, clock::nanoTime),
                        null);
        service.refresh(subject);
        clock.advance(Duration.ofMinutes(1));

        assertThatThrownBy(() -> service.current(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(calls).hasValue(2);
    }

    @Test
    void concurrentRefreshesForOneSubjectShareOneRemoteQuery() throws Exception {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch queryStarted = new CountDownLatch(1);
        CountDownLatch releaseQuery = new CountDownLatch(1);
        var service =
                new SsoAccessObservationService(
                        ignored -> {
                            calls.incrementAndGet();
                            queryStarted.countDown();
                            try {
                                releaseQuery.await();
                            } catch (InterruptedException exception) {
                                Thread.currentThread().interrupt();
                                throw new SsoStateUnavailableException();
                            }
                            return allowed(1, clock.instant());
                        },
                        repository,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, clock::nanoTime),
                        null);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> service.refresh(subject));
            assertThat(queryStarted.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var secondThread = new AtomicReference<Thread>();
            var second =
                    executor.submit(
                            () -> {
                                secondThread.set(Thread.currentThread());
                                return service.refresh(subject);
                            });
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while ((secondThread.get() == null
                            || secondThread.get().getState() != Thread.State.WAITING)
                    && System.nanoTime() < deadline) Thread.sleep(1);
            try {
                assertThat(secondThread.get()).isNotNull();
                assertThat(secondThread.get().getState()).isEqualTo(Thread.State.WAITING);
            } finally {
                releaseQuery.countDown();
            }
            assertThat(first.get(10, java.util.concurrent.TimeUnit.SECONDS).state().version())
                    .isOne();
            assertThat(second.get(10, java.util.concurrent.TimeUnit.SECONDS).state().version())
                    .isOne();
        }
        assertThat(calls).hasValue(1);
    }

    @Test
    void restartRequeriesEvenUnexpiredRowsAndKeepsTheHighWatermark() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        var original =
                service(
                        ignored -> denied(8, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant()),
                        clock);
        original.current(subject);
        var restarted = service(ignored -> allowed(7, clock.instant()), clock);
        assertThatThrownBy(() -> restarted.current(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(repository.find("https://auth.example", subject).orElseThrow().state().version())
                .isEqualTo(8);

        var recovered =
                service(
                        ignored -> denied(8, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant()),
                        clock);
        assertThat(recovered.current(subject).state().decision())
                .isEqualTo(SsoAccessState.Decision.DENIED);
    }

    @Test
    void delayCountsFromQueryStartAndExpiredResultStillKeepsItsVersion() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        var service =
                service(
                        ignored -> {
                            clock.advance(Duration.ofSeconds(60));
                            return allowed(10, clock.instant());
                        },
                        clock);
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        SsoAccessObservation stored =
                repository.find("https://auth.example", subject).orElseThrow();
        assertThat(stored.validUntil()).isEqualTo(clock.instant());
        assertThat(stored.state().version()).isEqualTo(10);
    }

    @Test
    void repeatedObservationDoesNotConflictBecauseOfDatabaseTimestampPrecision() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00.123456789Z"));
        SsoAccessState state = allowed(1, clock.instant());
        var service = service(ignored -> state, clock);
        service.refresh(subject);
        clock.advance(Duration.ofSeconds(1));
        assertThat(service.refresh(subject).conflicted()).isFalse();
        assertThat(service.current(subject).state().changedAt())
                .isEqualTo(Instant.parse("2026-10-02T00:00:00.123456Z"));
    }

    @Test
    void conflictSurvivesRestartAndOnlyANewerConsistentVersionClearsIt() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        AtomicReference<SsoAccessState> response =
                new AtomicReference<>(allowed(5, clock.instant()));
        var service = service(ignored -> response.get(), clock);
        service.refresh(subject);
        response.set(denied(5, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant()));
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        response.set(allowed(5, clock.instant()));
        var restarted = service(ignored -> response.get(), clock);
        assertThatThrownBy(() -> restarted.current(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        response.set(denied(6, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant()));
        assertThat(restarted.refresh(subject).conflicted()).isFalse();
        assertThat(restarted.current(subject).state().decision())
                .isEqualTo(SsoAccessState.Decision.DENIED);
    }

    @Test
    void terminalDeletionCannotBecomeALaterAllowAndUnknownSubjectIsNotDeletion() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        AtomicReference<SsoAccessState> response =
                new AtomicReference<>(
                        denied(1, SsoAccessState.Reason.ACCOUNT_DELETED, clock.instant()));
        var service = service(ignored -> response.get(), clock);
        service.current(subject);
        response.set(allowed(2, clock.instant()));
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(repository.find("https://auth.example", subject).orElseThrow().state().reason())
                .isEqualTo(SsoAccessState.Reason.ACCOUNT_DELETED);
        response.set(
                new SsoAccessState(
                        "epoch-a",
                        SsoAccessState.Decision.DENIED,
                        SsoAccessState.Reason.PRINCIPAL_NOT_FOUND,
                        0,
                        null));
        assertThat(service.current(UUID.randomUUID()).state().reason())
                .isEqualTo(SsoAccessState.Reason.PRINCIPAL_NOT_FOUND);
    }

    @Test
    void clockRollbackWithinUtcWindowDoesNotLatchAccessOrExtendItsElapsedBudget() {
        UUID subject = UUID.randomUUID();
        MutableClock clock = new MutableClock(Instant.parse("2026-10-02T00:00:00Z"));
        AtomicInteger calls = new AtomicInteger();
        var service =
                service(
                        ignored -> {
                            if (calls.incrementAndGet() > 1)
                                throw new SsoStateUnavailableException();
                            return allowed(1, clock.instant());
                        },
                        clock);
        var captured = service.current(subject);
        clock.advance(Duration.ofSeconds(10));
        clock.current = clock.current.minusSeconds(5);
        assertThat(service.current(subject)).isEqualTo(captured);
        clock.nanos = Duration.ofMinutes(1).toNanos();
        assertThatThrownBy(() -> service.current(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(calls).hasValue(2);
    }

    @Test
    void competingRepositoriesKeepNewerDenialWhenOldAllowArrivesLast() throws Exception {
        UUID subject = UUID.randomUUID();
        Instant at = Instant.parse("2026-10-02T00:00:00Z");
        CountDownLatch oldQueryStarted = new CountDownLatch(1);
        CountDownLatch deliverOld = new CountDownLatch(1);
        var oldService =
                service(
                        ignored -> {
                            oldQueryStarted.countDown();
                            try {
                                if (!deliverOld.await(10, java.util.concurrent.TimeUnit.SECONDS))
                                    throw new SsoStateUnavailableException();
                            } catch (InterruptedException exception) {
                                Thread.currentThread().interrupt();
                                throw new SsoStateUnavailableException();
                            }
                            return allowed(1, at);
                        },
                        new MutableClock(at));
        var newService =
                service(
                        ignored -> denied(2, SsoAccessState.Reason.DELETION_PENDING, at),
                        new MutableClock(at));
        try (var executor = Executors.newSingleThreadExecutor()) {
            var oldResult = executor.submit(() -> oldService.refresh(subject));
            try {
                assertThat(oldQueryStarted.await(10, java.util.concurrent.TimeUnit.SECONDS))
                        .isTrue();
                assertThat(newService.refresh(subject).state().decision())
                        .isEqualTo(SsoAccessState.Decision.DENIED);
            } finally {
                deliverOld.countDown();
            }
            // The old service has no local timing proof for the newer row; it fails closed.
            assertThatThrownBy(() -> oldResult.get(10, java.util.concurrent.TimeUnit.SECONDS))
                    .hasCauseInstanceOf(SsoStateUnavailableException.class);
        }
        assertThat(repository.find("https://auth.example", subject).orElseThrow().state().version())
                .isEqualTo(2);
    }

    @Test
    void concurrentDatabaseFirstWritesSerializeAndKeepTheHighestVersion() throws Exception {
        UUID subject = UUID.randomUUID();
        Instant at = Instant.parse("2026-10-02T00:00:00Z");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first =
                    executor.submit(
                            () -> {
                                start.await();
                                return record(observation(subject, allowed(1, at), at));
                            });
            var second =
                    executor.submit(
                            () -> {
                                start.await();
                                return record(
                                        observation(
                                                subject,
                                                denied(2, SsoAccessState.Reason.ACCOUNT_FROZEN, at),
                                                at));
                            });
            start.countDown();
            first.get(10, java.util.concurrent.TimeUnit.SECONDS);
            second.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(repository.find("https://auth.example", subject).orElseThrow().state().version())
                .isEqualTo(2);
    }

    @Test
    void sameVersionOlderQueryCannotExtendTheCurrentDeadline() throws Exception {
        UUID subject = UUID.randomUUID();
        Instant at = Instant.parse("2026-10-02T00:00:00Z");
        var state = allowed(1, at);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var older =
                service(
                        ignored -> {
                            started.countDown();
                            await(release);
                            return state;
                        },
                        new MutableClock(at));
        var newer = service(ignored -> state, new MutableClock(at.minusSeconds(10)));
        try (var executor = Executors.newSingleThreadExecutor()) {
            var late = executor.submit(() -> older.refresh(subject));
            SsoAccessObservation current;
            try {
                await(started);
                current = newer.refresh(subject);
            } finally {
                release.countDown();
            }
            assertThatThrownBy(() -> late.get(10, java.util.concurrent.TimeUnit.SECONDS))
                    .hasCauseInstanceOf(SsoStateUnavailableException.class);
            assertThat(repository.find("https://auth.example", subject)).contains(current);
            assertThat(current.validUntil()).isEqualTo(at.plusSeconds(50));
        }
    }

    @Test
    void issuerAndSubjectKeysAreIsolated() {
        UUID subject = UUID.randomUUID();
        Instant at = Instant.parse("2026-10-02T00:00:00Z");
        record(observation(subject, allowed(1, at), at));
        record(
                new SsoAccessObservation(
                        "https://other.example",
                        subject,
                        denied(8, SsoAccessState.Reason.ACCOUNT_FROZEN, at),
                        UUID.randomUUID(),
                        repository.issueQueryOrder(),
                        at,
                        at.plusSeconds(60),
                        false));
        assertThat(
                        repository
                                .find("https://auth.example", subject)
                                .orElseThrow()
                                .state()
                                .decision())
                .isEqualTo(SsoAccessState.Decision.ALLOWED);
        assertThat(
                        repository
                                .find("https://other.example", subject)
                                .orElseThrow()
                                .state()
                                .decision())
                .isEqualTo(SsoAccessState.Decision.DENIED);
        assertThat(repository.find("https://auth.example", UUID.randomUUID())).isEmpty();
    }

    @Test
    void enabledConfigurationQueriesFixtureAndCachesOnlyTheVerifiedObservation() {
        UUID subject = UUID.randomUUID();
        int before = HTTP_CALLS.get();
        assertThat(configuredService.current(subject).state().version()).isEqualTo(1);
        assertThat(configuredService.current(subject).state().decision())
                .isEqualTo(SsoAccessState.Decision.ALLOWED);
        assertThat(HTTP_CALLS.get()).isEqualTo(before + 1);
        assertThat(repository.find("https://auth.example", subject)).isPresent();
    }

    @Test
    void unexpectedEpochBlocksAllSubjectsAndSurvivesRestartWithoutChoosingIt() {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var response = new AtomicReference<>(allowed(20, clock.instant()));
        AtomicInteger calls = new AtomicInteger();
        var service =
                service(
                        ignored -> {
                            calls.incrementAndGet();
                            return response.get();
                        },
                        clock);
        service.current(first);
        service.current(second);
        var previous = repository.generation("https://auth.example");
        response.set(inEpoch("epoch-b", allowed(1, clock.instant())));

        assertThatThrownBy(() -> service.refresh(first))
                .isInstanceOf(SsoStateUnavailableException.class);
        var blocked = repository.generation("https://auth.example");
        assertThat(blocked.blocked()).isTrue();
        assertThat(blocked.stateEpoch()).isEqualTo("epoch-a");
        assertThat(blocked.generation()).isNotEqualTo(previous.generation());
        assertThat(repository.find("https://auth.example", second)).isEmpty();
        assertThatThrownBy(() -> service.current(second))
                .isInstanceOf(SsoStateUnavailableException.class);
        var restarted = service(ignored -> response.get(), clock);
        assertThatThrownBy(() -> restarted.current(first))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(calls).hasValue(3);
        assertThat(
                        jdbc.sql(
                                        "SELECT state_version FROM laslog.observed_sso_access WHERE subject = :subject")
                                .param("subject", first)
                                .query(Long.class)
                                .single())
                .isEqualTo(20L);
    }

    @Test
    void explicitFreshReconciliationAcceptsLowerRestoredVersionAndRetiresPreviousEpoch() {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID subject = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var response =
                new AtomicReference<>(
                        denied(20, SsoAccessState.Reason.ACCOUNT_FROZEN, clock.instant()));
        var service = service(ignored -> response.get(), clock);
        service.current(subject);
        service.current(other);
        response.set(inEpoch("epoch-b", allowed(1, clock.instant())));
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        var blocked = repository.generation("https://auth.example");

        assertThat(
                        service.reconcileEpoch(subject, blocked.generation(), "epoch-b")
                                .state()
                                .version())
                .isOne();
        var next = repository.generation("https://auth.example");
        assertThat(next.stateEpoch()).isEqualTo("epoch-b");
        assertThat(next.blocked()).isFalse();
        assertThat(next.generation()).isNotEqualTo(blocked.generation());
        assertThat(repository.find("https://auth.example", other)).isEmpty();
        assertThat(service.current(subject).state().decision())
                .isEqualTo(SsoAccessState.Decision.ALLOWED);

        response.set(allowed(100, clock.instant()));
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(repository.generation("https://auth.example")).isEqualTo(next);
        assertThat(service.current(subject).state().stateEpoch()).isEqualTo("epoch-b");
    }

    @Test
    void preBarrierResponseCannotBeRecordedEvenWhenItNamesTheNewEpoch() {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID subject = UUID.randomUUID();
        record(observation(subject, allowed(30, clock.instant()), clock.instant()));
        var oldGeneration = repository.generation("https://auth.example");
        var restored = inEpoch("epoch-b", allowed(1, clock.instant()));
        assertThat(
                        repository
                                .record(
                                        observation(subject, restored, clock.instant()),
                                        oldGeneration)
                                .conflicted())
                .isTrue();
        var blocked = repository.generation("https://auth.example");
        var service = service(ignored -> restored, clock);
        service.reconcileEpoch(subject, blocked.generation(), "epoch-b");
        var next = repository.generation("https://auth.example");

        assertThat(
                        repository
                                .record(
                                        observation(
                                                subject,
                                                inEpoch("epoch-b", allowed(99, clock.instant())),
                                                clock.instant()),
                                        oldGeneration)
                                .conflicted())
                .isTrue();
        assertThat(repository.generation("https://auth.example")).isEqualTo(next);
        assertThat(repository.find("https://auth.example", subject).orElseThrow().state().version())
                .isOne();
    }

    @Test
    void delayedOldHttpQueryCannotPoisonOrFlipTheNewEpoch() throws Exception {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID subject = UUID.randomUUID();
        UUID delayedSubject = UUID.randomUUID();
        record(observation(subject, allowed(10, clock.instant()), clock.instant()));
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var oldService =
                service(
                        ignored -> {
                            started.countDown();
                            await(release);
                            return allowed(100, clock.instant());
                        },
                        clock);
        var restored = inEpoch("epoch-b", allowed(1, clock.instant()));
        var newService = service(ignored -> restored, clock);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var old = executor.submit(() -> oldService.refresh(delayedSubject));
            try {
                assertThat(started.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> newService.refresh(subject))
                        .isInstanceOf(SsoStateUnavailableException.class);
                var blocked = repository.generation("https://auth.example");
                newService.reconcileEpoch(subject, blocked.generation(), "epoch-b");
            } finally {
                release.countDown();
            }
            assertThatThrownBy(() -> old.get(10, java.util.concurrent.TimeUnit.SECONDS))
                    .hasCauseInstanceOf(SsoStateUnavailableException.class);
        }
        assertThat(repository.find("https://auth.example", delayedSubject)).isEmpty();
        assertThat(newService.current(subject).state().stateEpoch()).isEqualTo("epoch-b");
        assertThat(repository.generation("https://auth.example").blocked()).isFalse();
    }

    @Test
    void reconciliationRequiresExpectedEpochAndPostBlockGenerationAndFreshResult()
            throws Exception {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID subject = UUID.randomUUID();
        record(observation(subject, allowed(20, clock.instant()), clock.instant()));
        var old = repository.generation("https://auth.example");
        var restored = inEpoch("epoch-b", allowed(1, clock.instant()));
        var service = service(ignored -> restored, clock);
        assertThatThrownBy(() -> service.reconcileEpoch(subject, old.generation(), "epoch-b"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        var blocked = repository.generation("https://auth.example");
        assertThatThrownBy(() -> service.reconcileEpoch(subject, old.generation(), "epoch-b"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThatThrownBy(() -> service.reconcileEpoch(subject, blocked.generation(), "epoch-c"))
                .isInstanceOf(SsoStateUnavailableException.class);
        var stalled =
                service(
                        ignored -> {
                            clock.advance(Duration.ofSeconds(60));
                            return restored;
                        },
                        clock);
        assertThatThrownBy(() -> stalled.reconcileEpoch(subject, blocked.generation(), "epoch-b"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(repository.generation("https://auth.example")).isEqualTo(blocked);

        var queryStarted = new CountDownLatch(1);
        var deliver = new CountDownLatch(1);
        var lockDelayed =
                service(
                        ignored -> {
                            queryStarted.countDown();
                            await(deliver);
                            return restored;
                        },
                        clock);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var result =
                    executor.submit(
                            () ->
                                    lockDelayed.reconcileEpoch(
                                            subject, blocked.generation(), "epoch-b"));
            assertThat(queryStarted.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            transaction -> {
                                jdbc.sql(
                                                "SELECT issuer FROM laslog.sso_access_epoch_barrier WHERE issuer = 'https://auth.example' FOR UPDATE")
                                        .query(String.class)
                                        .single();
                                // Capture activity before releasing the query so lock-wait sampling
                                // must refresh its snapshot.
                                jdbc.sql("SELECT count(*) FROM pg_stat_activity")
                                        .query(Long.class)
                                        .single();
                                deliver.countDown();
                                long deadline =
                                        System.nanoTime() + Duration.ofSeconds(10).toNanos();
                                boolean waiting = false;
                                while (!waiting && System.nanoTime() < deadline) {
                                    jdbc.sql("SELECT pg_stat_clear_snapshot()")
                                            .query(String.class)
                                            .single();
                                    waiting =
                                            jdbc.sql(
                                                            """
                            SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                              WHERE wait_event_type = 'Lock'
                                AND query LIKE 'SELECT * FROM laslog.sso_access_epoch_barrier%FOR UPDATE')
                            """)
                                                    .query(Boolean.class)
                                                    .single();
                                    if (!waiting)
                                        java.util.concurrent.locks.LockSupport.parkNanos(
                                                Duration.ofMillis(10).toNanos());
                                }
                                assertThat(waiting).isTrue();
                                clock.advance(Duration.ofSeconds(60));
                            });
            assertThatThrownBy(() -> result.get(10, java.util.concurrent.TimeUnit.SECONDS))
                    .hasCauseInstanceOf(SsoStateUnavailableException.class);
        } finally {
            deliver.countDown();
        }
        assertThat(repository.generation("https://auth.example")).isEqualTo(blocked);
    }

    @Test
    void concurrentReconciliationsHaveOnlyOneGenerationWinner() throws Exception {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID subject = UUID.randomUUID();
        record(observation(subject, allowed(20, clock.instant()), clock.instant()));
        record(
                observation(
                        subject, inEpoch("epoch-b", allowed(1, clock.instant())), clock.instant()));
        var blocked = repository.generation("https://auth.example");
        var started = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        AtomicInteger winners = new AtomicInteger();
        var service =
                service(
                        ignored -> {
                            started.countDown();
                            await(release);
                            return inEpoch("epoch-b", allowed(1, clock.instant()));
                        },
                        clock);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Runnable reconcile =
                    () -> {
                        try {
                            service.reconcileEpoch(subject, blocked.generation(), "epoch-b");
                            winners.incrementAndGet();
                        } catch (SsoStateUnavailableException expected) {
                        }
                    };
            var first = executor.submit(reconcile);
            var second = executor.submit(reconcile);
            try {
                assertThat(started.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
            }
            first.get(10, java.util.concurrent.TimeUnit.SECONDS);
            second.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(winners).hasValue(1);
        assertThat(repository.generation("https://auth.example").stateEpoch()).isEqualTo("epoch-b");
    }

    @Test
    void deletionHighWatermarkSurvivesEpochChangeWhileUnknownSubjectDoesNotTerminalize() {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID deleted = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        UUID anchor = UUID.randomUUID();
        record(
                observation(
                        deleted,
                        denied(10, SsoAccessState.Reason.ACCOUNT_DELETED, clock.instant()),
                        clock.instant()));
        record(
                observation(
                        unknown,
                        new SsoAccessState(
                                "epoch-a",
                                SsoAccessState.Decision.DENIED,
                                SsoAccessState.Reason.PRINCIPAL_NOT_FOUND,
                                0,
                                null),
                        clock.instant()));
        var restored = inEpoch("epoch-b", allowed(1, clock.instant()));
        var service = service(ignored -> restored, clock);
        assertThatThrownBy(() -> service.refresh(anchor))
                .isInstanceOf(SsoStateUnavailableException.class);
        var blocked = repository.generation("https://auth.example");
        assertThatThrownBy(() -> service.reconcileEpoch(deleted, blocked.generation(), "epoch-b"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(repository.generation("https://auth.example")).isEqualTo(blocked);
        service.reconcileEpoch(anchor, blocked.generation(), "epoch-b");

        assertThatThrownBy(() -> service.current(deleted))
                .isInstanceOf(SsoStateUnavailableException.class);
        var restarted = service(ignored -> restored, clock);
        assertThatThrownBy(() -> restarted.current(deleted))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(restarted.current(unknown).state().decision())
                .isEqualTo(SsoAccessState.Decision.ALLOWED);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.sso_deleted_principals")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void retiredEpochCannotBeSelectedByLaterReconciliationAndIssuerKeysRemainIndependent() {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID subject = UUID.randomUUID();
        var response = new AtomicReference<>(allowed(10, clock.instant()));
        var service = service(ignored -> response.get(), clock);
        service.current(subject);
        response.set(inEpoch("epoch-b", allowed(1, clock.instant())));
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        service.reconcileEpoch(
                subject, repository.generation("https://auth.example").generation(), "epoch-b");
        response.set(inEpoch("epoch-c", allowed(1, clock.instant())));
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        var blocked = repository.generation("https://auth.example");
        response.set(allowed(100, clock.instant()));
        assertThatThrownBy(() -> service.reconcileEpoch(subject, blocked.generation(), "epoch-a"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(repository.generation("https://auth.example")).isEqualTo(blocked);
        var other =
                new SsoAccessObservation(
                        "https://other.example",
                        subject,
                        allowed(10, clock.instant()),
                        UUID.randomUUID(),
                        repository.issueQueryOrder(),
                        clock.instant(),
                        clock.instant().plusSeconds(60),
                        false);
        assertThat(record(other).conflicted()).isFalse();
        assertThat(repository.find("https://other.example", subject)).isPresent();
    }

    @Test
    void epochTransitionAndFirstObservationRollbackTogetherOnDatabaseFailure() {
        var clock = new MutableClock(Instant.parse("2026-10-07T00:00:00Z"));
        UUID subject = UUID.randomUUID();
        record(observation(subject, allowed(20, clock.instant()), clock.instant()));
        var restored = inEpoch("epoch-b", allowed(1, clock.instant()));
        var service = service(ignored -> restored, clock);
        assertThatThrownBy(() -> service.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        var blocked = repository.generation("https://auth.example");
        jdbc.sql(
                        "ALTER TABLE laslog.observed_sso_access ADD CONSTRAINT fixture_reject_new_epoch "
                                + "CHECK (state_epoch <> 'epoch-b')")
                .update();
        try {
            assertThatThrownBy(
                            () -> service.reconcileEpoch(subject, blocked.generation(), "epoch-b"))
                    .isInstanceOf(SsoStateUnavailableException.class);
            assertThat(repository.generation("https://auth.example")).isEqualTo(blocked);
            assertThat(
                            jdbc.sql(
                                            "SELECT state_version FROM laslog.observed_sso_access WHERE subject = :subject")
                                    .param("subject", subject)
                                    .query(Long.class)
                                    .single())
                    .isEqualTo(20L);
            assertThat(
                            jdbc.sql("SELECT count(*) FROM laslog.sso_retired_access_epochs")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.observed_sso_access DROP CONSTRAINT fixture_reject_new_epoch")
                    .update();
        }
        assertThat(
                        service.reconcileEpoch(subject, blocked.generation(), "epoch-b")
                                .state()
                                .version())
                .isOne();
    }

    @Test
    void configuredHttpConsumerAndPostgresCompleteExpectedEpochBarrierTogether() {
        UUID subject = UUID.randomUUID();
        HTTP_VERSION.set(20);
        assertThat(configuredService.current(subject).state().version()).isEqualTo(20);
        HTTP_EPOCH.set("epoch-b");
        HTTP_VERSION.set(1);
        assertThatThrownBy(() -> configuredService.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        var blocked = repository.generation("https://auth.example");
        assertThat(
                        configuredService
                                .reconcileEpoch(subject, blocked.generation(), "epoch-b")
                                .state()
                                .version())
                .isOne();
        assertThat(configuredService.current(subject).state().stateEpoch()).isEqualTo("epoch-b");
        HTTP_EPOCH.set("epoch-a");
        HTTP_VERSION.set(100);
        assertThatThrownBy(() -> configuredService.refresh(subject))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(configuredService.current(subject).state().stateEpoch()).isEqualTo("epoch-b");
    }

    private static SsoAccessState inEpoch(String epoch, SsoAccessState state) {
        return new SsoAccessState(
                epoch, state.decision(), state.reason(), state.version(), state.changedAt());
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, java.util.concurrent.TimeUnit.SECONDS))
                throw new SsoStateUnavailableException();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new SsoStateUnavailableException();
        }
    }

    private static HttpServer fixture() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext(
                    "/internal/v1/principals/",
                    exchange -> {
                        HTTP_CALLS.incrementAndGet();
                        String subject = exchange.getRequestURI().getPath().split("/")[4];
                        byte[] body =
                                ("{\"issuer\":\"https://auth.example\",\"subject\":\""
                                                + subject
                                                + "\",\"decision\":\"ALLOWED\",\"reason\":\"ACTIVE\",\"stateEpoch\":\""
                                                + HTTP_EPOCH.get()
                                                + "\",\"stateVersion\":"
                                                + HTTP_VERSION.get()
                                                + ","
                                                + "\"changedAt\":\"2026-10-02T00:00:00Z\"}")
                                        .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "application/json");
                        exchange.sendResponseHeaders(200, body.length);
                        try (var output = exchange.getResponseBody()) {
                            output.write(body);
                        }
                    });
            server.start();
            return server;
        } catch (java.io.IOException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    @Test
    void forwardUtcJumpRejectsExpiredProofWithoutLatchingNewQueries() {
        UUID subject = UUID.randomUUID();
        var clock = new MutableClock(Instant.parse("2026-11-05T00:00:00Z"));
        var state = allowed(1, clock.instant());
        var access = service(ignored -> state, clock);
        var captured = access.refresh(subject);
        clock.current = captured.validUntil();
        var refreshed = access.refresh(subject);
        var calls = new AtomicInteger();
        assertThatThrownBy(() -> access.withCurrent(captured, calls::incrementAndGet))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(calls).hasValue(0);
        assertThat(access.withCurrent(refreshed, calls::incrementAndGet)).isOne();
    }

    private SsoAccessObservationService service(SsoServiceAccessClient client, MutableClock clock) {
        return new SsoAccessObservationService(
                client,
                repository,
                "https://auth.example",
                new org.las.log.time.TimeAuthority(clock, clock::nanoTime),
                null);
    }

    private SsoAccessObservation record(SsoAccessObservation observation) {
        return repository.record(observation, repository.generation(observation.issuer()));
    }

    private SsoAccessObservation observation(UUID subject, SsoAccessState state, Instant at) {
        return new SsoAccessObservation(
                "https://auth.example",
                subject,
                state,
                UUID.randomUUID(),
                repository.issueQueryOrder(),
                at,
                at.plusSeconds(60),
                false);
    }

    private static SsoAccessState allowed(long version, Instant changedAt) {
        return new SsoAccessState(
                "epoch-a",
                SsoAccessState.Decision.ALLOWED,
                SsoAccessState.Reason.ACTIVE,
                version,
                changedAt);
    }

    private static SsoAccessState denied(
            long version, SsoAccessState.Reason reason, Instant changedAt) {
        return new SsoAccessState(
                "epoch-a", SsoAccessState.Decision.DENIED, reason, version, changedAt);
    }

    private static final class MutableClock extends Clock {
        private volatile Instant current;
        private volatile long nanos;

        private MutableClock(Instant current) {
            this.current = current;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }

        private long nanoTime() {
            return nanos;
        }

        private void advance(Duration duration) {
            current = current.plus(duration);
            nanos += duration.toNanos();
        }
    }
}
