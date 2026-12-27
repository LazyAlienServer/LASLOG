package org.las.log.identity.access;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.infrastructure.ReconciliationMapper;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class SsoReconciliationIntegrationTest {
    static final String ISSUER = "https://poll.example";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired ReconciliationMapper mapper;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired SessionCustodyMapper sessionsMapper;
    @Autowired PlatformTransactionManager transactions;
    MutableClock clock;
    SessionTokenCustody sessions;
    SsoAccessObservationService access;
    SsoReconciliationService service;
    final ConcurrentMap<UUID, SsoAccessState.Reason> responses = new ConcurrentHashMap<>();
    final AtomicInteger calls = new AtomicInteger();
    volatile boolean failing;
    SsoReconciliationProperties policy = SsoQueryFixtures.policy();

    @BeforeEach
    void reset() {
        jdbc.sql(
                        "TRUNCATE laslog.resource_references,laslog.reference_mention_state,laslog.reference_documents,laslog.project_completion_occurrences,"
                                + "laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.project_task_deadline_notices,laslog.content_like_windows,laslog.content_likes,laslog.project_posts,laslog.project_activity_events,laslog.project_media_images,laslog.project_media_documents,laslog.project_presentations,laslog.work_tag_links,laslog.work_tags,laslog.project_task_assignments,laslog.project_task_checklist,laslog.project_task_dependencies,laslog.project_tasks,laslog.project_progress_stages,laslog.project_progress,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.projects,laslog.project_memberships,laslog.project_owners,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_roles,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_member_invitations,laslog.project_changes,laslog.project_operation_keys,laslog.project_operations,laslog.project_trusted_deleted_subjects,laslog.project_owner_proposals,laslog.project_owner_responses,laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"
                                + "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"
                                + "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.sso_reconciliation_tasks,laslog.sso_reconciliation_workers,laslog.sso_query_cooldowns,laslog.platform_notifications,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.platform_profiles,laslog.platform_administrators,laslog.platform_principals,laslog.onboarding_invitations,laslog.invitation_redemptions,laslog.invitation_issue_receipts,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_access_assignments,laslog.visitor_assignment_changes,laslog.local_password_reauthentication,laslog.session_authorized_clients,laslog.session_token_refresh_intents,laslog.session_refresh_result_receipts,laslog.local_login_sessions,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_session_logout_guards,laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,laslog.sso_login_subject_fences,laslog.sso_login_security_revisions")
                .update();
        clock = new MutableClock();
        responses.clear();
        calls.set(0);
        failing = false;
        sessions =
                new SessionTokenCustody(
                        sessionsMapper,
                        new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32])),
                        transactions,
                        new org.las.log.time.TimeAuthority(
                                clock,
                                () ->
                                        java.time.Duration.between(
                                                        java.time.Instant.EPOCH, clock.instant())
                                                .toNanos()));
        sessions.start();
        access =
                new SsoAccessObservationService(
                        subject -> {
                            calls.incrementAndGet();
                            if (failing) throw new SsoStateUnavailableException();
                            var reason =
                                    responses.getOrDefault(subject, SsoAccessState.Reason.ACTIVE);
                            return state(reason);
                        },
                        observations,
                        ISSUER,
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        service = worker(access);
        service.start();
    }

    SsoReconciliationService worker(SsoAccessObservationService consumer) {
        return new SsoReconciliationService(
                mapper,
                consumer,
                policy,
                ISSUER,
                new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                transactions);
    }

    @Test
    void
            sourcesDeduplicateBrowsersExcludeOtherIssuerAndExpiredOrPreviousProcessAndNeverCreateEntry() {
        UUID subject = UUID.randomUUID();
        login(subject);
        login(subject);
        known(subject);
        UUID inactive = UUID.randomUUID();
        known(inactive);
        var expired = login(UUID.randomUUID());
        jdbc.sql(
                        "UPDATE laslog.local_login_sessions SET idle_expires_at=created_at+interval '1 microsecond' WHERE login_id=:id")
                .param("id", expired.loginId())
                .update();
        clock.advance(Duration.ofSeconds(1));
        jdbc.sql(
                        "INSERT INTO laslog.platform_principals VALUES(:id,'https://other.example',:subject,false)")
                .param("id", UUID.randomUUID())
                .param("subject", UUID.randomUUID())
                .update();
        service.discover();
        assertThat(service.status().active()).isEqualTo("1");
        assertThat(service.status().inactive()).isEqualTo("1");
        assertThat(count("sso_reconciliation_tasks")).isEqualTo(2);
        assertThat(count("platform_profiles")).isZero();
        assertThat(service.runOne(true)).isTrue();
        assertThat(calls).hasValue(1);
        assertThat(count("platform_profiles")).isZero();
    }

    @Test
    void activePromotionIsImmediatelyDueAndEndedUnenteredSourceStopsWithoutLosingKnownPrincipal() {
        UUID known = UUID.randomUUID();
        known(known);
        service.discover();
        var login = login(known);
        clock.advance(Duration.ofSeconds(1));
        service.discover();
        assertThat(service.status().dueActive()).isEqualTo("1");
        assertThat(service.runOne(true)).isTrue();
        sessions.end(login);
        clock.advance(Duration.ofSeconds(1));
        service.discover();
        assertThat(service.status().inactive()).isEqualTo("1");
        UUID unentered = UUID.randomUUID();
        var only = login(unentered);
        service.discover();
        sessions.end(only);
        clock.advance(Duration.ofSeconds(1));
        service.discover();
        assertThat(service.status().stopped()).isEqualTo("1");
    }

    @Test
    void
            inactivePermanentDeletionIsDiscoveredWithoutLoginAndDoesNotInventCompletedDomainDeletion() {
        UUID subject = UUID.randomUUID();
        known(subject);
        service.discover();
        responses.put(subject, SsoAccessState.Reason.ACCOUNT_DELETED);
        clock.advance(Duration.ofHours(20));
        assertThat(service.runOne(false)).isTrue();
        assertThat(service.status().terminal()).isEqualTo("1");
        assertThat(count("sso_deleted_principals")).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT terminal FROM laslog.platform_principals WHERE subject=:subject")
                                .param("subject", subject)
                                .query(Boolean.class)
                                .single())
                .isFalse();
        assertThat(service.runOne(false)).isFalse();
        assertThat(calls).hasValue(1);
    }

    @Test
    void confirmedBackgroundDenialEndsEveryBrowserAndFailureDoesNot() {
        UUID subject = UUID.randomUUID();
        var one = login(subject);
        var two = login(subject);
        known(subject);
        service.discover();
        failing = true;
        assertThat(service.runOne(true)).isTrue();
        assertThat(sessions.isActive(one)).isTrue();
        assertThat(sessions.isActive(two)).isTrue();
        assertThat(count("token_revocation_jobs")).isZero();
        failing = false;
        responses.put(subject, SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(Duration.ofSeconds(1));
        assertThat(service.runOne(true)).isTrue();
        assertThat(sessions.isActive(one)).isFalse();
        assertThat(sessions.isActive(two)).isFalse();
        assertThat(count("token_revocation_jobs")).isEqualTo(2);
    }

    @Test
    void concurrentClaimsAreUniqueAndExactlyExpiredLeaseCannotAcknowledgeReclaimedWork()
            throws Exception {
        UUID subject = UUID.randomUUID();
        login(subject);
        service.discover();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            Callable<Optional<ReconciliationMapper.Task>> work =
                    () -> {
                        start.await();
                        return service.claim(true);
                    };
            var a = executor.submit(work);
            var b = executor.submit(work);
            start.countDown();
            assertThat(
                            List.of(
                                    a.get(5, TimeUnit.SECONDS).isPresent(),
                                    b.get(5, TimeUnit.SECONDS).isPresent()))
                    .containsExactlyInAnyOrder(true, false);
        }
        var old = mapper.lock(ISSUER, subject);
        clock.advance(policy.lease());
        var current = service.claim(true).orElseThrow();
        assertThat(current.leaseId()).isNotEqualTo(old.leaseId());
        var observed = access.refresh(subject);
        assertThat(service.complete(old, observed)).isFalse();
        assertThat(service.complete(current, observed)).isTrue();
    }

    @Test
    void restartReclaimsWorkAndOldProcessCannotWriteReceipt() {
        UUID subject = UUID.randomUUID();
        login(subject);
        service.discover();
        var old = service.claim(true).orElseThrow();
        var restarted = worker(access);
        restarted.start();
        var current = restarted.claim(true).orElseThrow();
        var observed = access.refresh(subject);
        assertThatThrownBy(() -> service.complete(old, observed))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(restarted.complete(current, observed)).isTrue();
    }

    @Test
    void resultRowLockWaitRechecksLeaseDeadlineBeforeAcknowledgement() throws Exception {
        UUID subject = UUID.randomUUID();
        login(subject);
        service.discover();
        var claim = service.claim(true).orElseThrow();
        var observed = access.refresh(subject);
        try (var c = POSTGRES.createConnection("")) {
            c.setAutoCommit(false);
            try (var statement =
                    c.prepareStatement(
                            "SELECT subject FROM laslog.sso_reconciliation_tasks WHERE issuer=? AND subject=? FOR UPDATE")) {
                statement.setString(1, ISSUER);
                statement.setObject(2, subject);
                statement.executeQuery();
            }
            try (var executor = Executors.newSingleThreadExecutor()) {
                var result = executor.submit(() -> service.complete(claim, observed));
                try {
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%sso_reconciliation_tasks%FOR UPDATE%')")
                                                    .query(Boolean.class)
                                                    .single());
                    clock.advance(policy.lease());
                } finally {
                    c.commit();
                }
                assertThat(result.get(5, TimeUnit.SECONDS)).isFalse();
            }
        }
        assertThat(
                        jdbc.sql("SELECT last_succeeded_at FROM laslog.sso_reconciliation_tasks")
                                .query(OffsetDateTime.class)
                                .optional())
                .isEmpty();
    }

    @Test
    void failureBackoffIsCappedAndLocalBudgetFailureDoesNotCountUpstreamFailure() {
        UUID subject = UUID.randomUUID();
        login(subject);
        service.discover();
        failing = true;
        for (int i = 0; i < 8; i++) {
            assertThat(service.runOne(true)).isTrue();
            clock.advance(Duration.ofSeconds(30));
        }
        var claim = service.claim(true).orElseThrow();
        assertThat(claim.failures()).isEqualTo(8);
        service.failed(claim, SsoStateUnavailableException.Kind.QUERY_BUDGET);
        assertThat(mapper.lock(ISSUER, subject).failures()).isEqualTo(8);
        assertThat(mapper.lock(ISSUER, subject).nextAt())
                .isEqualTo(clock.instant().plus(policy.tickInterval()));
    }

    @Test
    void rollbackKeepsCommittedClaimAndRetryDoesNotRepeatEarlierAcceptedDenial() {
        UUID subject = UUID.randomUUID();
        var handle = login(subject);
        service.discover();
        responses.put(subject, SsoAccessState.Reason.ACCOUNT_FROZEN);
        jdbc.sql(
                        "ALTER TABLE laslog.sso_reconciliation_tasks ADD CONSTRAINT fixture_reject_poll_success CHECK(last_succeeded_at IS NULL) NOT VALID")
                .update();
        try {
            assertThat(service.runOne(true)).isTrue();
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.sso_reconciliation_tasks DROP CONSTRAINT fixture_reject_poll_success")
                    .update();
        }
        assertThat(sessions.isActive(handle)).isFalse();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(mapper.lock(ISSUER, subject).state()).isEqualTo("READY");
        clock.advance(Duration.ofSeconds(1));
        service.runOne(true);
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void activityAndSourceOverflowAreReportedWithoutSyntheticDenial() {
        for (int i = 0; i < 101; i++) login(UUID.randomUUID());
        service.discover();
        assertThat(service.status().capacityExceeded()).isTrue();
        assertThat(service.status().active()).isEqualTo("101");
        assertThat(count("token_revocation_jobs")).isZero();
        for (int i = 0; i < 1000; i++) known(UUID.randomUUID());
        clock.advance(Duration.ofSeconds(1));
        service.discover();
        assertThat(service.status().capacityExceeded()).isTrue();
        assertThat(count("sso_reconciliation_tasks")).isEqualTo(101);
    }

    @Test
    void wallCorrectionKeepsDueReconciliationDispatchableWithoutEndingSessions() {
        UUID subject = UUID.randomUUID();
        var handle = login(subject);
        service.discover();
        clock.advance(Duration.ofSeconds(60));
        assertThat(service.status().overdueActive()).isEqualTo("1");
        clock.time = clock.time.plusSeconds(10);
        assertThat(service.claim(true).orElseThrow().subject()).isEqualTo(subject);
        assertThat(sessions.isActive(handle)).isTrue();
    }

    @Test
    void durable429CooldownSurvivesAdmissionRestartAndCannotBeBypassedByForeground() {
        var store = new SsoQueryCooldownStore(jdbc, ISSUER, clock);
        var first = new SsoQueryAdmission(policy, () -> clock.nanos, store);
        first.rateLimited(Duration.ofSeconds(10));
        var next = new SsoQueryAdmission(policy, () -> clock.nanos, store);
        for (var lane : SsoQueryAdmission.Lane.values())
            assertThatThrownBy(() -> next.acquire(lane))
                    .isInstanceOfSatisfying(
                            SsoStateUnavailableException.class,
                            failure ->
                                    assertThat(failure.kind())
                                            .isEqualTo(
                                                    SsoStateUnavailableException.Kind
                                                            .RATE_LIMITED));
        clock.advance(Duration.ofSeconds(10));
        try (var permit = next.acquire(SsoQueryAdmission.Lane.FOREGROUND)) {}
        assertThat(count("observed_sso_access")).isZero();
    }

    @Test
    void freshQueryStartAnchorsNextDueRatherThanResponseOrAcknowledgementTime() {
        UUID subject = UUID.randomUUID();
        login(subject);
        service.discover();
        var claim = service.claim(true).orElseThrow();
        var observed = access.refresh(subject);
        clock.advance(Duration.ofSeconds(2));
        service.complete(claim, observed);
        assertThat(mapper.lock(ISSUER, subject).nextAt())
                .isEqualTo(observed.queryStartedAt().plus(policy.activeInterval()));
    }

    @Test
    void unexpectedEpochKeepsRetryWorkBlockedWithoutAutomaticReconciliation() {
        UUID subject = UUID.randomUUID();
        known(subject);
        var handle = login(subject);
        service.discover();
        service.runOne(true);
        var changed =
                new SsoAccessObservationService(
                        s ->
                                new SsoAccessState(
                                        "new-epoch",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        clock.instant()),
                        observations,
                        ISSUER,
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        var worker = worker(changed);
        worker.start();
        clock.advance(policy.activeInterval());
        assertThat(worker.runOne(true)).isTrue();
        assertThat(worker.status().epochBlocked()).isTrue();
        assertThat(sessions.isActive(handle)).isFalse();
        clock.advance(Duration.ofSeconds(1));
        assertThat(worker.runOne(true)).isTrue();
        assertThat(worker.status().epochBlocked()).isTrue();
        assertThat(worker.status().unavailable()).isEqualTo("1");
    }

    @Test
    void actualV19UpgradeCreatesOnlyEmptyOperationalQueuesAndPreservesIdentityAndObservation()
            throws Exception {
        String database = "poll_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = POSTGRES.createConnection("")) {
            c.createStatement().execute("CREATE DATABASE " + database);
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
                    .target("19")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID subject = UUID.randomUUID();
            fixture.sql("INSERT INTO laslog.platform_principals VALUES(:id,:issuer,:subject,false)")
                    .param("id", UUID.randomUUID())
                    .param("issuer", ISSUER)
                    .param("subject", subject)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.sso_access_epoch_barrier VALUES(:issuer,'poll-epoch',:generation,false)")
                    .param("issuer", ISSUER)
                    .param("generation", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.observed_sso_access(issuer,subject,state_epoch,state_version,decision,reason,changed_at,query_id,query_started_at,valid_until) VALUES(:issuer,:subject,'poll-epoch',1,'ALLOWED','ACTIVE',now(),:id,now(),now()+interval '1 minute')")
                    .param("issuer", ISSUER)
                    .param("subject", subject)
                    .param("id", UUID.randomUUID())
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.sso_reconciliation_tasks")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.sso_reconciliation_workers")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT issuance_order FROM laslog.observed_sso_access")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            // The old writer omits issuance_order; it must not silently publish an unordered
            // observation.
            assertThatThrownBy(
                            () ->
                                    fixture.sql(
                                                    "INSERT INTO laslog.observed_sso_access(issuer,subject,state_epoch,state_version,decision,reason,changed_at,query_id,query_started_at,valid_until) VALUES(:issuer,:subject,'poll-epoch',1,'ALLOWED','ACTIVE',now(),:id,now(),now()+interval '1 minute')")
                                            .param("issuer", ISSUER)
                                            .param("subject", UUID.randomUUID())
                                            .param("id", UUID.randomUUID())
                                            .update())
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                    .hasMessageContaining("issuance_order");
            assertThat(
                            fixture.sql("SELECT subject FROM laslog.platform_principals")
                                    .query(UUID.class)
                                    .single())
                    .isEqualTo(subject);
            assertThat(
                            fixture.sql("SELECT state_version FROM laslog.observed_sso_access")
                                    .query(Long.class)
                                    .single())
                    .isOne();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void hundredActiveThousandKnownFitReservedLanesWithoutStarvingInactiveWork() {
        var activeSubjects = new HashSet<UUID>();
        for (int i = 0; i < 1000; i++) {
            UUID subject = UUID.randomUUID();
            known(subject);
            if (i < 100) {
                login(subject);
                activeSubjects.add(subject);
            }
        }
        service.discover();
        assertThat(service.status().active()).isEqualTo("100");
        assertThat(service.status().inactive()).isEqualTo("900");
        var admission = new SsoQueryAdmission(policy, () -> clock.nanos);
        var query =
                new SsoAccessObservationService(
                        subject -> {
                            calls.incrementAndGet();
                            return state(SsoAccessState.Reason.ACTIVE);
                        },
                        observations,
                        ISSUER,
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        admission);
        var measured = worker(query);
        measured.start();
        Instant start = clock.instant();
        var firstDone = new HashSet<UUID>();
        int inactiveCompleted = 0;
        for (int second = 0; second < 20 && firstDone.size() < 100; second++) {
            for (int i = 0; i < 12; i++) {
                var claim = measured.claim(true);
                if (claim.isEmpty()) break;
                var task = claim.get();
                try {
                    var result = query.refresh(task.subject(), SsoQueryAdmission.Lane.ACTIVE);
                    measured.complete(task, result);
                    firstDone.add(task.subject());
                } catch (SsoStateUnavailableException budget) {
                    measured.failed(task, budget.kind());
                }
            }
            // New inactive tasks are staggered. Make one due to verify reserved progress during
            // active saturation.
            if (second == 0)
                jdbc.sql(
                                "UPDATE laslog.sso_reconciliation_tasks SET next_at=:time WHERE issuer=:issuer AND NOT active AND subject=(SELECT subject FROM laslog.sso_reconciliation_tasks WHERE issuer=:issuer AND NOT active ORDER BY subject LIMIT 1)")
                        .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                        .param("issuer", ISSUER)
                        .update();
            if (measured.runOne(false)) inactiveCompleted++;
            clock.advance(Duration.ofSeconds(1));
        }
        assertThat(firstDone).containsExactlyInAnyOrderElementsOf(activeSubjects);
        assertThat(Duration.between(start, clock.instant())).isLessThan(Duration.ofSeconds(60));
        assertThat(inactiveCompleted).isPositive();
        assertThat(measured.status().capacityExceeded()).isFalse();
        assertThat(measured.status().overdueActive()).isEqualTo("0");
        // Exercise the complete inactive round within the24h bound with active work still present.
        clock.advance(Duration.ofHours(20));
        var inactiveSeen = new HashSet<UUID>();
        for (int i = 0; i < 1800 && inactiveSeen.size() < 900; i++) {
            var claim = measured.claim(false);
            if (claim.isPresent()) {
                var task = claim.get();
                try {
                    measured.complete(
                            task, query.refresh(task.subject(), SsoQueryAdmission.Lane.INACTIVE));
                    inactiveSeen.add(task.subject());
                } catch (SsoStateUnavailableException budget) {
                    measured.failed(task, budget.kind());
                }
            }
            clock.advance(Duration.ofSeconds(1));
        }
        assertThat(inactiveSeen).hasSize(900);
        assertThat(measured.status().overdueInactive()).isEqualTo("0");
    }

    private SsoAccessState state(SsoAccessState.Reason reason) {
        return new SsoAccessState(
                "poll-epoch",
                reason == SsoAccessState.Reason.ACTIVE
                        ? SsoAccessState.Decision.ALLOWED
                        : SsoAccessState.Decision.DENIED,
                reason,
                reason.ordinal() + 1L,
                Instant.parse("2026-10-13T00:00:00Z"));
    }

    private void known(UUID subject) {
        jdbc.sql("INSERT INTO laslog.platform_principals VALUES(:id,:issuer,:subject,false)")
                .param("id", UUID.randomUUID())
                .param("issuer", ISSUER)
                .param("subject", subject)
                .update();
    }

    private LocalLoginHandle login(UUID subject) {
        return sessions.establishInitial(
                UUID.randomUUID().toString(),
                ISSUER,
                subject,
                UUID.randomUUID().toString(),
                clock.instant().plusSeconds(3600),
                clock.instant().plusSeconds(7200),
                "las-sso",
                "fixture",
                new TokenSnapshot(
                        new TokenSnapshot.Token(
                                "fixture-access",
                                clock.instant(),
                                clock.instant().plusSeconds(3600)),
                        null,
                        Set.of()));
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    static class MutableClock extends Clock {
        volatile Instant time = Instant.parse("2026-10-13T00:00:00Z");
        volatile long nanos;

        void advance(Duration value) {
            time = time.plus(value);
            nanos += value.toNanos();
        }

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
