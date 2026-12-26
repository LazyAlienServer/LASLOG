package org.las.log.platform.recovery;

import static org.assertj.core.api.Assertions.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.api.ApiException;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.PasswordEvidenceMapper;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.notification.PlatformNotificationService;
import org.las.log.platform.notification.PlatformNotificationService.Notice;
import org.las.log.platform.notification.infrastructure.NotificationMapper;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper;
import org.las.log.platform.retention.SharedRetentionService;
import org.las.log.platform.retention.infrastructure.RetentionMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class PlatformRecoveryIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired RecoveryMapper mapper;
    @Autowired org.las.log.gateway.execution.GameExecutionQuery executions;
    @Autowired EntryMapper entry;
    @Autowired SessionCustodyMapper sessionsMapper;
    @Autowired PasswordEvidenceMapper passwordMapper;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired org.las.log.platform.governance.infrastructure.GovernanceMapper governanceMapper;
    org.las.log.platform.governance.PlatformAdministratorService governance;

    @Autowired NotificationMapper notificationMapper;
    @Autowired RetentionMapper retentionMapper;
    PlatformNotificationService notifications;
    @Autowired org.las.log.platform.profile.infrastructure.ProfileMapper profileMapper;
    org.las.log.platform.profile.PlatformProfileService profiles;
    MutableClock clock;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody passwords;
    SsoAccessObservationService access;
    String issuerEpoch = "recovery-epoch";
    PlatformRecoveryService service;
    HostPlatformRecoveryService hostService;
    final Map<UUID, SsoAccessState.Reason> reasons = new java.util.concurrent.ConcurrentHashMap<>();
    static final String OPERATOR = "S-1-5-21-1|fixture-operator";
    final HostSecurityAudit os = evidence -> "fixture-os:" + evidence.operationId();

    @org.springframework.beans.factory.annotation.Autowired
    org.las.log.project.ProjectAccountLifecycleMapper projectAccounts;

    @BeforeEach
    void reset() {
        jdbc.sql(
                        "TRUNCATE laslog.resource_references,laslog.reference_mention_state,laslog.reference_documents,laslog.project_completion_occurrences,"
                                + "laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.project_task_deadline_notices,laslog.content_like_windows,laslog.content_likes,laslog.project_posts,laslog.project_activity_events,laslog.project_media_images,laslog.project_media_documents,laslog.project_presentations,laslog.work_tag_links,laslog.work_tags,laslog.project_task_assignments,laslog.project_task_checklist,laslog.project_task_dependencies,laslog.project_tasks,laslog.project_progress_stages,laslog.project_progress,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.projects,laslog.project_memberships,laslog.project_owners,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_roles,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_member_invitations,laslog.project_changes,laslog.project_operation_keys,laslog.project_operations,laslog.project_trusted_deleted_subjects,laslog.project_owner_proposals,laslog.project_owner_responses,laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"
                                + "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_assignment_changes,laslog.visitor_access_assignments,laslog.platform_access_changes,laslog.platform_responsibility_domains,laslog.platform_administrator_change_reasons,laslog.platform_administrator_changes,laslog.platform_host_security_audit,laslog.platform_recovery_operations,laslog.platform_host_claims,"
                                + "laslog.platform_notifications,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.invitation_issue_receipts,laslog.invitation_redemptions,"
                                + "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"
                                + "laslog.onboarding_invitations,laslog.platform_administrators,laslog.platform_profiles,laslog.platform_principals,"
                                + "laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,"
                                + "laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_session_logout_guards,"
                                + "laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        jdbc.sql("INSERT INTO laslog.platform_responsibility_domains VALUES('projects')").update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=false,revision=0").update();
        clock = new MutableClock();
        reasons.clear();
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions =
                new SessionTokenCustody(
                        sessionsMapper,
                        keys.cipher(),
                        transactions,
                        new org.las.log.time.TimeAuthority(
                                clock,
                                () ->
                                        java.time.Duration.between(
                                                        java.time.Instant.EPOCH, clock.instant())
                                                .toNanos()));
        sessions.start();
        passwords =
                new PasswordEvidenceCustody(
                        sessions,
                        passwordMapper,
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos));
        access =
                new SsoAccessObservationService(
                        subject -> {
                            var reason =
                                    reasons.getOrDefault(subject, SsoAccessState.Reason.ACTIVE);
                            if (reason == SsoAccessState.Reason.ACCOUNT_STATE_INVALID)
                                throw new SsoStateUnavailableException();
                            return new SsoAccessState(
                                    issuerEpoch,
                                    reason == SsoAccessState.Reason.ACTIVE
                                            ? SsoAccessState.Decision.ALLOWED
                                            : SsoAccessState.Decision.DENIED,
                                    reason,
                                    reason.ordinal() + 1L,
                                    Instant.parse("2026-10-12T00:00:00Z"));
                        },
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        service =
                new PlatformRecoveryService(
                        mapper,
                        entry,
                        access,
                        sessions,
                        passwords,
                        keys,
                        clock,
                        "https://auth.example");
        hostService =
                new HostPlatformRecoveryService(
                        mapper, entry, access, keys, clock, "https://auth.example", transactions);
        governance =
                new org.las.log.platform.governance.PlatformAdministratorService(
                        governanceMapper,
                        executions,
                        entry,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions,
                        new org.las.log.platform.governance.PlatformResponsibilityRegistry(
                                governanceMapper,
                                java.util.List.of(
                                        new org.las.log.project.ProjectResponsibilityParticipant(
                                                projectAccounts))));
        notifications = notificationWorker();
        var avatars =
                new org.las.log.platform.profile.AvatarBudget(
                        16, 4, 2, 8, 2, 1, 150994944, 134217728, 5000);
        var profileAccess =
                new org.las.log.platform.profile.ProfileAccess(
                        profileMapper, entry, access, sessions, passwords, "https://auth.example");
        profiles =
                new org.las.log.platform.profile.PlatformProfileService(
                        profileMapper,
                        profileActivity,
                        entry,
                        profileAccess,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions,
                        event -> {},
                        avatars);
    }

    @Autowired org.las.log.platform.profile.ProfileActivity profileActivity;

    @Test
    void firstAdministratorRequiresBrowserPasswordHostConfirmationAndDualEvidence() {
        var actor = actor(true);
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        assertThat(count("platform_profiles")).isZero();
        assertThat(count("platform_administrators")).isZero();
        assertThat(service.bind(actor, issued.token()).state()).isEqualTo("BOUND");
        assertThatThrownBy(() -> service.activate(actor, issued.claimId()))
                .isInstanceOf(ApiException.class);
        assertThat(mapper.claim(issued.claimId()).state()).isEqualTo("BOUND");
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        assertThat(count("platform_administrators")).isZero();
        assertThat(service.activate(actor, issued.claimId()).state()).isEqualTo("CLOSED");
        assertThat(count("platform_profiles")).isOne();
        assertThat(count("platform_administrators")).isOne();
        assertThat(
                        jdbc.sql("SELECT initialized FROM laslog.platform_authority_gate")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_host_security_audit WHERE phase='HOST_CONFIRMED' AND host_receipt IS NOT NULL")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(count("platform_notification_outbox")).isPositive();
        service.activate(actor, issued.claimId());
        assertThat(count("platform_administrators")).isOne();
        assertThatThrownBy(() -> hostService.issue("BOOTSTRAP", OPERATOR))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void noPasswordOtherBrowserWrongSubjectAndTamperedSecretNeverBind() {
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        var actor = actor(false);
        assertThatThrownBy(() -> service.bind(actor, issued.token()))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e ->
                                assertThat(e.code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode
                                                        .RECENT_AUTHENTICATION_REQUIRED));
        var owner = actor(true);
        assertThatThrownBy(() -> service.bind(owner, issued.claimId() + "." + "A".repeat(43)))
                .isInstanceOf(ApiException.class);
        service.bind(owner, issued.token());
        assertThatThrownBy(() -> service.bind(actor(true), issued.token()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                hostService.confirmHost(
                                        issued.claimId(),
                                        owner.issuer(),
                                        UUID.randomUUID(),
                                        OPERATOR,
                                        os))
                .isInstanceOf(ApiException.class);
        assertThat(count("platform_administrators")).isZero();
    }

    @Test
    void osLogFailureAndPostLogDatabaseFailureNeverActivateAuthorityAndRetryCorrelates() {
        var actor = actor(true);
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        service.bind(actor, issued.token());
        assertThatThrownBy(
                        () ->
                                hostService.confirmHost(
                                        issued.claimId(),
                                        actor.issuer(),
                                        actor.subject(),
                                        OPERATOR,
                                        evidence -> {
                                            throw new IllegalStateException("fixture OS down");
                                        }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(mapper.claim(issued.claimId()).state()).isEqualTo("BOUND");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_host_claims ADD CONSTRAINT fixture_no_confirm CHECK(state<>'HOST_CONFIRMED')")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    hostService.confirmHost(
                                            issued.claimId(),
                                            actor.issuer(),
                                            actor.subject(),
                                            OPERATOR,
                                            os))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally {
            jdbc.sql("ALTER TABLE laslog.platform_host_claims DROP CONSTRAINT fixture_no_confirm")
                    .update();
        }
        assertThat(count("platform_administrators")).isZero();
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        service.activate(actor, issued.claimId());
        assertThat(count("platform_administrators")).isOne();
    }

    @Test
    void exactClaimDeadlineAfterDatabaseLockWaitAndExpiredEvidenceCannotGrant() throws Exception {
        var actor = actor(true);
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        service.bind(actor, issued.token());
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var activation = executor.submit(() -> service.activate(actor, issued.claimId()));
                org.awaitility.Awaitility.await()
                        .atMost(Duration.ofSeconds(5))
                        .until(
                                () ->
                                        jdbc.sql(
                                                        "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_authority_gate%')")
                                                .query(Boolean.class)
                                                .single());
                clock.advance(600);
                connection.commit();
                assertThatThrownBy(() -> activation.get(10, TimeUnit.SECONDS))
                        .isInstanceOf(java.util.concurrent.ExecutionException.class);
            }
        }
        assertThat(count("platform_administrators")).isZero();
    }

    @Test
    void simultaneousActivationEstablishesOneAdministratorAndPermanentlyClosesBootstrap()
            throws Exception {
        var actor = actor(true);
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        service.bind(actor, issued.token());
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Boolean> activate =
                    () -> {
                        start.await();
                        try {
                            service.activate(actor, issued.claimId());
                            return true;
                        } catch (ApiException rejected) {
                            return false;
                        }
                    };
            var a = executor.submit(activate);
            var b = executor.submit(activate);
            start.countDown();
            a.get(10, TimeUnit.SECONDS);
            b.get(10, TimeUnit.SECONDS);
        }
        assertThat(count("platform_administrators")).isOne();
        assertThat(
                        jdbc.sql("SELECT initialized FROM laslog.platform_authority_gate")
                                .query(Boolean.class)
                                .single())
                .isTrue();
    }

    @Test
    void recoveryRefusesUsableAdministratorOrUncertainQueryAndCreatesNoOrdinaryAuthority() {
        var admin = actor(true);
        var bootstrap = hostService.issue("BOOTSTRAP", OPERATOR);
        service.bind(admin, bootstrap.token());
        hostService.confirmHost(bootstrap.claimId(), admin.issuer(), admin.subject(), OPERATOR, os);
        service.activate(admin, bootstrap.claimId());
        assertThatThrownBy(() -> governance.overview(admin))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e ->
                                assertThat(e.code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode
                                                        .PROFILE_INITIALIZATION_REQUIRED));
        assertThatThrownBy(() -> hostService.issue("RECOVERY", OPERATOR))
                .isInstanceOf(ApiException.class);
        reasons.put(admin.subject(), SsoAccessState.Reason.ACCOUNT_STATE_INVALID);
        clock.advance(61);
        assertThatThrownBy(() -> hostService.issue("RECOVERY", OPERATOR))
                .isInstanceOf(SsoStateUnavailableException.class);
        reasons.put(admin.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        var recovery = actor(true);
        var claim = hostService.issue("RECOVERY", OPERATOR);
        service.bind(recovery, claim.token());
        hostService.confirmHost(
                claim.claimId(), recovery.issuer(), recovery.subject(), OPERATOR, os);
        var active = service.activate(recovery, claim.claimId());
        assertThat(active.recoveryExpiresAt()).isEqualTo(clock.time.plusSeconds(3600));
        assertThat(entry.findPrincipal(recovery.issuer(), recovery.subject())).isNull();
        assertThat(count("platform_administrators")).isOne();
        assertThat(service.administrators(recovery, claim.claimId()).getFirst().usable()).isFalse();
    }

    @Test
    void constrainedRecoveryCanSuspendInaccessibleAdminThenEstablishExactlyOneAndEndsImmediately() {
        var admin = actor(true);
        bootstrap(admin);
        reasons.put(admin.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        var recovery = actor(true);
        var active = recovery(recovery);
        UUID target = mapper.administrators().getFirst().id();
        var suspend =
                service.prepare(
                        recovery, active, "SUSPEND_ADMIN", target, "inaccessible administrator");
        assertThatThrownBy(() -> service.apply(recovery, suspend.id()))
                .isInstanceOf(ApiException.class);
        hostService.confirmOperation(suspend.id(), OPERATOR, os);
        service.apply(recovery, suspend.id());
        assertThat(mapper.administrators().getFirst().active()).isFalse();
        assertThatThrownBy(
                        () ->
                                service.prepare(
                                        recovery, active, "GRANT_BUSINESS", null, "not allowed"))
                .isInstanceOf(ApiException.class);
        var establish =
                service.prepare(
                        recovery, active, "ESTABLISH_SELF", null, "restore usable administration");
        hostService.confirmOperation(establish.id(), OPERATOR, os);
        assertThat(service.apply(recovery, establish.id()).state()).isEqualTo("CLOSED");
        assertThat(mapper.administrators()).hasSize(2);
        assertThat(
                        mapper.administrators().stream()
                                .filter(RecoveryMapper.Administrator::active)
                                .count())
                .isOne();
        assertThatThrownBy(() -> service.administrators(recovery, active))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                service.prepare(
                                        recovery,
                                        active,
                                        "ESTABLISH_SELF",
                                        null,
                                        "second formal admin"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void noSelfExtensionAndOneHourExpiryClosesConstrainedAccessEvenWithNewPasswordEvidence() {
        var admin = actor(true);
        bootstrap(admin);
        reasons.put(admin.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        var recovery = actor(true);
        UUID claim = recovery(recovery);
        clock.advance(3600);
        refreshPassword(recovery);
        assertThatThrownBy(() -> service.administrators(recovery, claim))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.prepare(recovery, claim, "EXTEND", null, "extend"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void logoutCannotActivateHostConfirmedOldLogin() {
        var actor = actor(true);
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        service.bind(actor, issued.token());
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        sessions.end(actor.login());
        assertThatThrownBy(() -> service.activate(actor, issued.claimId()))
                .isInstanceOf(SecurityStateException.class);
        assertThat(count("platform_administrators")).isZero();
    }

    private void reconcileNewEpoch(EntryActor actor) {
        issuerEpoch = "new-epoch";
        assertThatThrownBy(() -> access.refresh(actor.subject()))
                .isInstanceOf(SsoStateUnavailableException.class);
        var blocked = observations.generation(actor.issuer());
        assertThat(blocked.blocked()).isTrue();
        assertThat(sessions.isActive(actor.login())).isFalse();
        access.reconcileEpoch(actor.subject(), blocked.generation(), issuerEpoch);
    }

    @Test
    void restartAndChangedEpochNeverReuseConfirmedClaimBinding() {
        var actor = actor(true);
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        service.bind(actor, issued.token());
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        reconcileNewEpoch(actor);
        assertThatThrownBy(() -> service.activate(actor, issued.claimId()))
                .isInstanceOf(SecurityStateException.class);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        var restarted =
                new SessionTokenCustody(
                        sessionsMapper,
                        keys.cipher(),
                        transactions,
                        new org.las.log.time.TimeAuthority(
                                clock,
                                () ->
                                        java.time.Duration.between(
                                                        java.time.Instant.EPOCH, clock.instant())
                                                .toNanos()));
        restarted.start();
        assertThatThrownBy(() -> service.activate(actor, issued.claimId()))
                .isInstanceOf(SecurityStateException.class);
        assertThat(count("platform_administrators")).isZero();
    }

    @Test
    void restoredUsableAdminPreventsPreparedFormalGrantAndOperationEvidenceFaultsRollback() {
        var admin = actor(true);
        bootstrap(admin);
        reasons.put(admin.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        var actor = actor(true);
        var claim = recovery(actor);
        var operation =
                service.prepare(actor, claim, "ESTABLISH_SELF", null, "restore administrator");
        assertThat(service.pending(actor, claim).id()).isEqualTo(operation.id());
        assertThatThrownBy(
                        () ->
                                service.prepare(
                                        actor, claim, "CLOSE_RECOVERY", null, "second operation"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                hostService.confirmOperation(
                                        operation.id(),
                                        OPERATOR,
                                        evidence -> {
                                            throw new IllegalStateException("OS log down");
                                        }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(mapper.operation(operation.id()).state()).isEqualTo("PREPARED");
        hostService.confirmOperation(operation.id(), OPERATOR, os);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_recovery_notify CHECK(kind<>'RECOVERY_OPERATION')")
                .update();
        try {
            assertThatThrownBy(() -> service.apply(actor, operation.id()))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_recovery_notify")
                    .update();
        }
        assertThat(entry.findPrincipal(actor.issuer(), actor.subject())).isNull();
        assertThat(mapper.operation(operation.id()).state()).isEqualTo("HOST_CONFIRMED");
        // A restored SSO account needs a greater same-epoch version, not a fixture version
        // regression.
        access =
                new SsoAccessObservationService(
                        subject ->
                                new SsoAccessState(
                                        "recovery-epoch",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        100,
                                        clock.instant()),
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        service =
                new PlatformRecoveryService(
                        mapper,
                        entry,
                        access,
                        sessions,
                        passwords,
                        keys,
                        clock,
                        "https://auth.example");
        hostService =
                new HostPlatformRecoveryService(
                        mapper, entry, access, keys, clock, "https://auth.example", transactions);
        assertThatThrownBy(() -> service.apply(actor, operation.id()))
                .isInstanceOf(ApiException.class);
        assertThat(count("platform_administrators")).isOne();
    }

    @Test
    void actualV10UpgradePreservesInitializedAuthorityAndCreatesNoClaimOrRecoveryGrant()
            throws Exception {
        String database = "recovery_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE DATABASE " + database);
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
                    .target("10")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            fixture.sql("UPDATE laslog.platform_authority_gate SET initialized=true,revision=7")
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT revision FROM laslog.platform_authority_gate")
                                    .query(Long.class)
                                    .single())
                    .isEqualTo(7);
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.platform_host_claims")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.platform_administrators")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void activationAuditOrNotificationFailureRollsBackAllAuthorityAndClaimConsumption() {
        var actor = actor(true);
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        service.bind(actor, issued.token());
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_host_notify CHECK(kind<>'HOST_ADMIN_ESTABLISHED')")
                .update();
        try {
            assertThatThrownBy(() -> service.activate(actor, issued.claimId()))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_host_notify")
                    .update();
        }
        assertThat(count("platform_administrators")).isZero();
        assertThat(count("platform_profiles")).isZero();
        assertThat(mapper.claim(issued.claimId()).state()).isEqualTo("HOST_CONFIRMED");
        service.activate(actor, issued.claimId());
        assertThat(count("platform_administrators")).isOne();
    }

    @Test
    void hostCancelPreservesIndependentAuditAndMakesBearerUnusable() {
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        hostService.closeHost(issued.claimId(), OPERATOR, os);
        assertThatThrownBy(() -> service.bind(actor(true), issued.token()))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () -> jdbc.sql("DELETE FROM laslog.platform_host_security_audit").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(mapper.auditFor(issued.claimId()))
                .allSatisfy(row -> assertThat(row.toString()).doesNotContain(issued.token()));
    }

    @Test
    void ordinaryAppointmentRequiresMemberCurrentAuthorityPasswordAndPermanentMinimalEvidence() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        var target = memberProfile(member);
        var preview = governance.target(admin, target);
        var changed =
                governance.change(
                        admin,
                        target,
                        true,
                        "independent administration",
                        true,
                        preview.revision(),
                        "fixture-request");
        assertThat(changed.changed()).isTrue();
        assertThat(governance.overview(admin).administrators()).hasSize(2);
        assertThat(count("platform_administrator_changes")).isOne();
        assertThat(count("platform_administrator_change_reasons")).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT row_to_json(a)::text FROM laslog.platform_administrator_changes a")
                                .query(String.class)
                                .single())
                .doesNotContain("independent administration", "password", "token");
        assertThat(
                        jdbc.sql("SELECT reason FROM laslog.platform_administrator_change_reasons")
                                .query(String.class)
                                .single())
                .isEqualTo("independent administration");
        assertThatThrownBy(
                        () ->
                                jdbc.sql("DELETE FROM laslog.platform_administrator_changes")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind='PLATFORM_ADMINISTRATOR_CHANGED'")
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
        assertThat(
                        governance
                                .change(
                                        admin,
                                        target,
                                        true,
                                        "same state",
                                        true,
                                        changed.revision(),
                                        "no-op")
                                .changed())
                .isFalse();
        assertThat(count("platform_administrator_changes")).isOne();
    }

    @Test
    void ordinaryGovernanceRejectsVisitorsNonAdminsUnknownTargetsAndAbsentPassword() {
        var admin = actor(true);
        bootstrap(admin);
        var visitor = actor(true);
        UUID target = businessProfile(visitor, false);
        assertThatThrownBy(() -> governance.overview(visitor)).isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                governance.change(
                                        admin,
                                        target,
                                        true,
                                        "cannot promote visitor",
                                        true,
                                        governance.overview(admin).revision(),
                                        "visitor"))
                .isInstanceOf(ApiException.class);
        assertThat(entry.profile(target).member()).isFalse();
        assertThatThrownBy(() -> governance.target(admin, UUID.randomUUID()))
                .isInstanceOf(ApiException.class);
        var member = actor(true);
        UUID memberId = memberProfile(member);
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication WHERE login_id=:id")
                .param("id", admin.login().loginId())
                .update();
        assertThatThrownBy(
                        () ->
                                governance.change(
                                        admin,
                                        memberId,
                                        true,
                                        "password required",
                                        true,
                                        governance.overview(admin).revision(),
                                        "password"))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e ->
                                assertThat(e.code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode
                                                        .RECENT_AUTHENTICATION_REQUIRED));
        assertThat(count("platform_administrator_changes")).isZero();
    }

    @Test
    void ordinaryRevocationProtectsLastUsableAndImmediatelyEndsInvitationAuthority() {
        var admin = actor(true);
        bootstrap(admin);
        UUID self = entry.findPrincipal(admin.issuer(), admin.subject()).id();
        assertThatThrownBy(
                        () ->
                                governance.change(
                                        admin,
                                        self,
                                        false,
                                        "last admin",
                                        true,
                                        governance.overview(admin).revision(),
                                        "last"))
                .isInstanceOf(ApiException.class);
        var next = actor(true);
        UUID target = memberProfile(next);
        var appointed =
                governance.change(
                        admin,
                        target,
                        true,
                        "second admin",
                        true,
                        governance.overview(admin).revision(),
                        "appoint");
        var result =
                governance.change(
                        admin, self, false, "handover", true, appointed.revision(), "self-revoke");
        assertThat(result.active()).isFalse();
        assertThat(entry.activeAdministrator(self)).isFalse();
        assertThat(
                        governance.overview(next).administrators().stream()
                                .filter(
                                        org.las.log.platform.governance.PlatformAdministratorService
                                                        .Administrator
                                                ::usable)
                                .count())
                .isOne();
        assertThatThrownBy(() -> governance.overview(admin)).isInstanceOf(ApiException.class);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        var invitationService =
                new org.las.log.platform.entry.PlatformEntryService(
                        entry,
                        access,
                        sessions,
                        new org.las.log.platform.entry.InvitationSecrets(keys),
                        clock,
                        transactions);
        assertThatThrownBy(
                        () ->
                                invitationService.issue(
                                        admin,
                                        new org.las.log.platform.entry.PlatformEntryService
                                                .IssueCommand("BASIC_VISITOR", null, 1, 7),
                                        "lost-role-key",
                                        "afterrevoke"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void staleRevisionAndChangedTargetStateCannotUseOldPreview() {
        var admin = actor(true);
        bootstrap(admin);
        var first = actor(true);
        var second = actor(true);
        UUID a = memberProfile(first);
        UUID b = memberProfile(second);
        var preview = governance.target(admin, b);
        governance.change(admin, a, true, "first", true, preview.revision(), "first");
        assertThatThrownBy(
                        () ->
                                governance.change(
                                        admin, b, true, "stale", true, preview.revision(), "stale"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        failure ->
                                assertThat(((ApiException) failure).code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode.PRECONDITION_FAILED));
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET suspended=true,revision=revision+1 WHERE principal_id=:id")
                .param("id", b)
                .update();
        assertThatThrownBy(
                        () ->
                                governance.change(
                                        admin,
                                        b,
                                        true,
                                        "suspended",
                                        true,
                                        governance.overview(admin).revision(),
                                        "suspended"))
                .isInstanceOf(ApiException.class);
        assertThat(count("platform_administrator_changes")).isOne();
    }

    @Test
    void frozenOtherAdminDoesNotSatisfyLastUsableAndQueryUncertaintyBlocksChange() {
        var admin = actor(true);
        bootstrap(admin);
        var next = actor(true);
        UUID target = memberProfile(next);
        governance.change(
                admin,
                target,
                true,
                "second",
                true,
                governance.overview(admin).revision(),
                "appoint");
        UUID self = entry.findPrincipal(admin.issuer(), admin.subject()).id();
        reasons.put(next.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        assertThatThrownBy(
                        () ->
                                governance.change(
                                        admin,
                                        self,
                                        false,
                                        "other frozen",
                                        true,
                                        governance.overview(admin).revision(),
                                        "frozen"))
                .isInstanceOf(ApiException.class);
        reasons.put(next.subject(), SsoAccessState.Reason.ACCOUNT_STATE_INVALID);
        clock.advance(61);
        assertThatThrownBy(
                        () ->
                                governance.change(
                                        admin, target, false, "unknown", true, "2", "uncertain"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(entry.activeAdministrator(self)).isTrue();
        assertThat(entry.activeAdministrator(target)).isTrue();
    }

    @Test
    void governanceOutboxFailureRollsBackRoleRevisionAndPermanentHistory() {
        var admin = actor(true);
        bootstrap(admin);
        var next = actor(true);
        UUID target = memberProfile(next);
        var revision = governance.overview(admin).revision();
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_governance CHECK(kind<>'PLATFORM_ADMINISTRATOR_CHANGED')")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    governance.change(
                                            admin, target, true, "fault", true, revision, "fault"))
                    .isInstanceOf(ApiException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_governance")
                    .update();
        }
        assertThat(entry.activeAdministrator(target)).isFalse();
        assertThat(count("platform_administrator_changes")).isZero();
        assertThat(governance.overview(admin).revision()).isEqualTo(revision);
        governance.change(admin, target, true, "retry explicitly", true, revision, "retry");
        assertThat(count("platform_administrator_changes")).isOne();
    }

    @Test
    void simultaneousOppositeRemovalsLeaveOneUsableAdministrator() throws Exception {
        var first = actor(true);
        bootstrap(first);
        var second = actor(true);
        UUID b = memberProfile(second);
        governance.change(
                first, b, true, "second", true, governance.overview(first).revision(), "appoint");
        UUID a = entry.findPrincipal(first.issuer(), first.subject()).id();
        String revision = governance.overview(first).revision();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var x =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    governance.change(
                                            first, b, false, "remove peer", true, revision, "a");
                                    return true;
                                } catch (ApiException conflict) {
                                    return false;
                                }
                            });
            var y =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    governance.change(
                                            second, a, false, "remove peer", true, revision, "b");
                                    return true;
                                } catch (ApiException conflict) {
                                    return false;
                                }
                            });
            start.countDown();
            assertThat(java.util.List.of(x.get(10, TimeUnit.SECONDS), y.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(
                        mapper.administrators().stream()
                                .filter(RecoveryMapper.Administrator::active)
                                .count())
                .isOne();
    }

    @Test
    void exactPasswordExpiryAfterGovernanceLockWaitNeverCommitsGrant() throws Exception {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID target = memberProfile(member);
        String revision = governance.overview(admin).revision();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var mutation =
                        executor.submit(
                                () ->
                                        governance.change(
                                                admin,
                                                target,
                                                true,
                                                "late",
                                                true,
                                                revision,
                                                "deadline"));
                org.awaitility.Awaitility.await()
                        .atMost(Duration.ofSeconds(5))
                        .until(
                                () ->
                                        jdbc.sql(
                                                        "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_authority_gate%')")
                                                .query(Boolean.class)
                                                .single());
                clock.advance(900);
                connection.commit();
                assertThatThrownBy(() -> mutation.get(10, TimeUnit.SECONDS))
                        .isInstanceOf(java.util.concurrent.ExecutionException.class);
            }
        }
        assertThat(entry.activeAdministrator(target)).isFalse();
        assertThat(count("platform_administrator_changes")).isZero();
    }

    @Test
    void governanceMinimalAuditFailureCannotCommitRoleOrNotification() {
        var admin = actor(true);
        bootstrap(admin);
        var next = actor(true);
        UUID target = memberProfile(next);
        String revision = governance.overview(admin).revision();
        jdbc.sql(
                        "ALTER TABLE laslog.platform_administrator_changes ADD CONSTRAINT fixture_reject_change CHECK(NOT after_active)")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    governance.change(
                                            admin,
                                            target,
                                            true,
                                            "failed minimal history",
                                            true,
                                            revision,
                                            "audit-fault"))
                    .isInstanceOf(ApiException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_administrator_changes DROP CONSTRAINT fixture_reject_change")
                    .update();
        }
        assertThat(entry.activeAdministrator(target)).isFalse();
        assertThat(count("platform_administrator_changes")).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind='PLATFORM_ADMINISTRATOR_CHANGED'")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(governance.overview(admin).revision()).isEqualTo(revision);
    }

    @Test
    void actualV11UpgradePreservesAdministratorFactsAndAddsEmptyGovernanceEvidence()
            throws Exception {
        String database = "governance_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE DATABASE " + database);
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
                    .target("11")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID id = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals(principal_id,issuer,subject) VALUES(:id,'https://auth.example',:subject)")
                    .param("id", id)
                    .param("subject", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", id)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,now())")
                    .param("id", id)
                    .update();
            fixture.sql("UPDATE laslog.platform_authority_gate SET initialized=true,revision=7")
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT revision FROM laslog.platform_authority_gate")
                                    .query(Long.class)
                                    .single())
                    .isEqualTo(7);
            assertThat(
                            fixture.sql(
                                            "SELECT active FROM laslog.platform_administrators WHERE principal_id=:id")
                                    .param("id", id)
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM laslog.platform_administrator_changes")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM laslog.platform_administrator_change_reasons")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void platformSuspensionPreservesAssignmentsAndRestorationChangesOnlyRestriction() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID id = memberProfile(member);
        governance.change(
                admin,
                id,
                true,
                "second administrator",
                true,
                governance.overview(admin).revision(),
                "appoint");
        var preview = governance.accessImpact(admin, id, "SUSPEND");
        assertThat(preview.impacts())
                .extracting(
                        org.las.log.platform.governance.PlatformResponsibilityParticipant.Impact
                                ::effect)
                .containsExactly("BLOCK_PROTECTED_ACCESS");
        var result = accessChange(admin, id, preview);
        assertThat(result.suspended()).isTrue();
        assertThat(result.member()).isTrue();
        assertThat(
                        jdbc.sql(
                                        "SELECT active FROM laslog.platform_administrators WHERE principal_id=:id")
                                .param("id", id)
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThatThrownBy(() -> notifications.list(member))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode
                                                        .PLATFORM_ACCESS_SUSPENDED));
        assertThatThrownBy(() -> governance.overview(member)).isInstanceOf(ApiException.class);
        var restored =
                accessChange(admin, id, governance.accessImpact(admin, id, "RESTORE_ACCESS"));
        assertThat(restored.suspended()).isFalse();
        assertThat(restored.member()).isTrue();
        assertThat(governance.overview(member).administrators()).hasSize(2);
        var same = accessChange(admin, id, governance.accessImpact(admin, id, "RESTORE_ACCESS"));
        assertThat(same.changed()).isFalse();
        assertThat(count("platform_access_changes")).isEqualTo(2);
    }

    @Test
    void membershipRemovalEndsAdministratorAtomicallyAndNeverReplaysOldInvitationToRestoreMember() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        var invitations =
                new org.las.log.platform.entry.PlatformEntryService(
                        entry,
                        access,
                        sessions,
                        new org.las.log.platform.entry.InvitationSecrets(keys),
                        clock,
                        transactions);
        var invite =
                invitations.issue(
                        admin,
                        new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                                "MEMBER_INVITATION", null, 1, 7),
                        "initial-member-key",
                        "issue");
        invitations.redeem(member, invite.token(), true, List.of(), "redeem");
        UUID id = entry.findPrincipal(member.issuer(), member.subject()).id();
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        governance.change(
                admin, id, true, "second", true, governance.overview(admin).revision(), "appoint");
        var preview = governance.accessImpact(admin, id, "DEMOTE");
        assertThat(preview.impacts())
                .extracting(
                        org.las.log.platform.governance.PlatformResponsibilityParticipant.Impact
                                ::effect)
                .containsExactly("END_MEMBERSHIP", "REVOKE_PLATFORM_ADMINISTRATOR");
        var result = accessChange(admin, id, preview);
        assertThat(result.member()).isFalse();
        assertThat(entry.profile(id)).isNotNull();
        assertThat(entry.activeAdministrator(id)).isFalse();
        assertThat(invitations.redeem(member, invite.token(), true, "repeat").repeated()).isTrue();
        assertThat(entry.profile(id).member()).isFalse();
        assertThat(count("platform_administrator_changes")).isEqualTo(2);
        assertThat(count("platform_access_changes")).isOne();
        assertThat(invitations.entry(member, "entry").relationship()).isEqualTo("VISITOR");
        assertThat(notifications.list(member)).isEmpty();
        var newInvite =
                invitations.issue(
                        admin,
                        new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                                "MEMBER_INVITATION", id, 1, 7),
                        "new-member-key",
                        "reissue");
        invitations.redeem(member, newInvite.token(), true, "newaccept");
        assertThat(entry.profile(id).member()).isTrue();
        assertThat(entry.activeAdministrator(id)).isFalse();
    }

    @Test
    void lastUsableAdministratorCannotBeSuspendedOrDemotedEvenWithFrozenSecondAssignment() {
        var admin = actor(true);
        bootstrap(admin);
        UUID self = entry.findPrincipal(admin.issuer(), admin.subject()).id();
        for (String action : new String[] {"SUSPEND", "DEMOTE"}) {
            var preview = governance.accessImpact(admin, self, action);
            assertThat(preview.remainingUsableAdministrators()).isEqualTo("0");
            assertThatThrownBy(() -> accessChange(admin, self, preview))
                    .isInstanceOf(ApiException.class)
                    .satisfies(
                            f ->
                                    assertThat(((ApiException) f).code())
                                            .isEqualTo(
                                                    org.las.log.api.ApiErrorCode.STATE_CONFLICT));
        }
        var second = actor(true);
        UUID id = memberProfile(second);
        governance.change(
                admin, id, true, "other", true, governance.overview(admin).revision(), "appoint");
        reasons.put(second.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        assertThatThrownBy(
                        () ->
                                accessChange(
                                        admin,
                                        self,
                                        governance.accessImpact(admin, self, "DEMOTE")))
                .isInstanceOf(ApiException.class);
        assertThat(entry.profile(self).member()).isTrue();
        assertThat(entry.profile(self).suspended()).isFalse();
        assertThat(count("platform_access_changes")).isZero();
    }

    @Test
    void accessPreviewRevisionFingerprintActionAndTargetAreBoundAndRequireRecentPassword() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID id = memberProfile(member);
        var preview = governance.accessImpact(admin, id, "DEMOTE");
        assertThatThrownBy(
                        () ->
                                governance.changeAccess(
                                        admin,
                                        id,
                                        "SUSPEND",
                                        "wrong action",
                                        true,
                                        preview.revision(),
                                        preview.impactDigest(),
                                        "action"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode.PRECONDITION_FAILED));
        jdbc.sql("UPDATE laslog.platform_profiles SET revision=revision+1 WHERE principal_id=:id")
                .param("id", id)
                .update();
        assertThatThrownBy(() -> accessChange(admin, id, preview)).isInstanceOf(ApiException.class);
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication WHERE login_id=:id")
                .param("id", admin.login().loginId())
                .update();
        var next = governance.accessImpact(admin, id, "DEMOTE");
        assertThatThrownBy(() -> accessChange(admin, id, next))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e ->
                                assertThat(e.code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode
                                                        .RECENT_AUTHENTICATION_REQUIRED));
        assertThat(entry.profile(id).member()).isTrue();
        assertThat(count("platform_access_changes")).isZero();
    }

    @Test
    void
            ordinaryVisitorOrUnknownIdentityCannotPreviewAccessGovernanceAndInvalidCommandsDoNotChangeState() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID id = memberProfile(member);
        assertThatThrownBy(() -> governance.accessImpact(member, id, "DEMOTE"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> governance.accessImpact(admin, UUID.randomUUID(), "DEMOTE"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode.RESOURCE_NOT_FOUND));
        assertThatThrownBy(() -> governance.accessImpact(admin, id, "PROMOTE"))
                .isInstanceOf(ApiException.class);
        var preview = governance.accessImpact(admin, id, "DEMOTE");
        assertThatThrownBy(
                        () ->
                                governance.changeAccess(
                                        admin,
                                        id,
                                        "DEMOTE",
                                        "control\nreason",
                                        true,
                                        preview.revision(),
                                        preview.impactDigest(),
                                        "badreason"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                governance.changeAccess(
                                        admin,
                                        id,
                                        "DEMOTE",
                                        "unconfirmed",
                                        false,
                                        preview.revision(),
                                        preview.impactDigest(),
                                        "no-confirm"))
                .isInstanceOf(ApiException.class);
        assertThat(entry.profile(id).member()).isTrue();
    }

    @Test
    void missingCleanupParticipantNeverBecomesAnEmptyImpactOrCommitsDemotion() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID id = memberProfile(member);
        jdbc.sql(
                        "INSERT INTO laslog.platform_responsibility_domains(domain_key) VALUES('future-domain')")
                .update();
        assertThatThrownBy(() -> governance.accessImpact(admin, id, "DEMOTE"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode
                                                        .AUTHORIZATION_STATE_UNAVAILABLE));
        assertThatThrownBy(
                        () ->
                                new org.las.log.platform.governance.PlatformResponsibilityRegistry(
                                        governanceMapper, java.util.List.of()))
                .isInstanceOf(ApiException.class);
        assertThat(entry.profile(id).member()).isTrue();
        assertThat(count("platform_access_changes")).isZero();
    }

    @Test
    void
            realTransactionalParticipantImpactChangeAndPartialCleanupFailureRollBackAllResponsibilities() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID id = memberProfile(member);
        UUID resource = UUID.randomUUID();
        jdbc.sql(
                        "CREATE TABLE laslog.fixture_responsibility(resource_id uuid PRIMARY KEY,principal_id uuid NOT NULL,active boolean NOT NULL,revision bigint NOT NULL)")
                .update();
        try {
            jdbc.sql(
                            "INSERT INTO laslog.fixture_responsibility VALUES(:resource,:principal,true,1)")
                    .param("resource", resource)
                    .param("principal", id)
                    .update();
            jdbc.sql("INSERT INTO laslog.platform_responsibility_domains VALUES('fixture-domain')")
                    .update();
            var fail = new java.util.concurrent.atomic.AtomicBoolean();
            var expire = new java.util.concurrent.atomic.AtomicBoolean();
            var omit = new java.util.concurrent.atomic.AtomicBoolean();
            var participant =
                    new org.las.log.platform.governance.PlatformResponsibilityParticipant() {
                        public String domain() {
                            return "fixture-domain";
                        }

                        public java.util.List<Impact> preview(
                                UUID principal,
                                org.las.log.platform.governance.PlatformAccessAction action) {
                            if (action
                                    != org.las.log.platform.governance.PlatformAccessAction.DEMOTE)
                                return java.util.List.of();
                            return jdbc.sql(
                                            "SELECT resource_id,revision FROM laslog.fixture_responsibility WHERE principal_id=:id AND active ORDER BY resource_id")
                                    .param("id", principal)
                                    .query(
                                            (row, index) ->
                                                    new Impact(
                                                            domain(),
                                                            row.getObject(
                                                                    "resource_id", UUID.class),
                                                            "END_FIXTURE_RESPONSIBILITY",
                                                            Long.toString(row.getLong("revision"))))
                                    .list();
                        }

                        public Set<UUID> apply(
                                UUID principal,
                                org.las.log.platform.governance.PlatformAccessAction action,
                                java.util.List<Impact> expected) {
                            assertThat(
                                            org.springframework.transaction.support
                                                    .TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isTrue();
                            if (omit.get()) return Set.of(principal);
                            for (var impact : expected)
                                assertThat(
                                                jdbc.sql(
                                                                "UPDATE laslog.fixture_responsibility SET active=false,revision=revision+1 WHERE resource_id=:id AND active AND revision=:revision")
                                                        .param("id", impact.resourceId())
                                                        .param(
                                                                "revision",
                                                                Long.parseLong(impact.version()))
                                                        .update())
                                        .isOne();
                            if (fail.get())
                                throw new IllegalStateException("fixture partial cleanup failure");
                            if (expire.get()) clock.advance(61);
                            return Set.of(principal);
                        }
                    };
            var registry =
                    new org.las.log.platform.governance.PlatformResponsibilityRegistry(
                            governanceMapper,
                            java.util.List.of(
                                    participant,
                                    new org.las.log.project.ProjectResponsibilityParticipant(
                                            projectAccounts)));
            governance =
                    new org.las.log.platform.governance.PlatformAdministratorService(
                            governanceMapper,
                            executions,
                            entry,
                            access,
                            sessions,
                            passwords,
                            clock,
                            "https://auth.example",
                            transactions,
                            registry);
            var original = governance.accessImpact(admin, id, "DEMOTE");
            assertThat(original.impacts()).hasSize(2);
            jdbc.sql("UPDATE laslog.fixture_responsibility SET revision=2").update();
            assertThatThrownBy(() -> accessChange(admin, id, original))
                    .isInstanceOf(ApiException.class);
            var preview = governance.accessImpact(admin, id, "DEMOTE");
            omit.set(true);
            assertThatThrownBy(() -> accessChange(admin, id, preview))
                    .isInstanceOf(ApiException.class);
            assertThat(entry.profile(id).member()).isTrue();
            assertThat(
                            jdbc.sql("SELECT active FROM laslog.fixture_responsibility")
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            omit.set(false);
            fail.set(true);
            assertThatThrownBy(() -> accessChange(admin, id, preview))
                    .isInstanceOf(ApiException.class);
            assertThat(entry.profile(id).member()).isTrue();
            assertThat(
                            jdbc.sql("SELECT active FROM laslog.fixture_responsibility")
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            assertThat(count("platform_access_changes")).isZero();
            fail.set(false);
            expire.set(true);
            assertThatThrownBy(() -> accessChange(admin, id, preview))
                    .isInstanceOf(SsoStateUnavailableException.class);
            assertThat(entry.profile(id).member()).isTrue();
            assertThat(
                            jdbc.sql("SELECT active FROM laslog.fixture_responsibility")
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            assertThat(count("platform_access_changes")).isZero();
            expire.set(false);
            accessChange(admin, id, governance.accessImpact(admin, id, "DEMOTE"));
            assertThat(entry.profile(id).member()).isFalse();
            assertThat(
                            jdbc.sql("SELECT active FROM laslog.fixture_responsibility")
                                    .query(Boolean.class)
                                    .single())
                    .isFalse();
        } finally {
            jdbc.sql("DROP TABLE laslog.fixture_responsibility").update();
        }
    }

    @Test
    void accessAuditOrRequiredNotificationFailureRollsBackProfileRoleAndRevisions() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID id = memberProfile(member);
        governance.change(
                admin, id, true, "second", true, governance.overview(admin).revision(), "appoint");
        var preview = governance.accessImpact(admin, id, "DEMOTE");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_demotion_notify CHECK(kind<>'PLATFORM_MEMBERSHIP_REMOVED')")
                .update();
        try {
            assertThatThrownBy(() -> accessChange(admin, id, preview))
                    .isInstanceOf(ApiException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_demotion_notify")
                    .update();
        }
        assertThat(entry.profile(id).member()).isTrue();
        assertThat(entry.activeAdministrator(id)).isTrue();
        assertThat(governance.overview(admin).revision()).isEqualTo(preview.revision());
        assertThat(count("platform_administrator_changes")).isOne();
        assertThat(count("platform_access_changes")).isZero();
        jdbc.sql(
                        "ALTER TABLE laslog.platform_access_changes ADD CONSTRAINT fixture_reject_access_audit CHECK(action<>'DEMOTE')")
                .update();
        try {
            assertThatThrownBy(() -> accessChange(admin, id, preview))
                    .isInstanceOf(ApiException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_access_changes DROP CONSTRAINT fixture_reject_access_audit")
                    .update();
        }
        assertThat(entry.profile(id).member()).isTrue();
        assertThat(entry.activeAdministrator(id)).isTrue();
        accessChange(admin, id, preview);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.platform_access_changes").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void simultaneousSelfDemotionsPreserveOneUsableAdministrator() throws Exception {
        var a = actor(true);
        bootstrap(a);
        var b = actor(true);
        UUID bid = memberProfile(b);
        governance.change(
                a, bid, true, "second", true, governance.overview(a).revision(), "appoint");
        UUID aid = entry.findPrincipal(a.issuer(), a.subject()).id();
        var ap = governance.accessImpact(a, aid, "DEMOTE");
        var bp = governance.accessImpact(b, bid, "DEMOTE");
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var x =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    accessChange(a, aid, ap);
                                    return true;
                                } catch (ApiException denied) {
                                    return false;
                                }
                            });
            var y =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    accessChange(b, bid, bp);
                                    return true;
                                } catch (ApiException denied) {
                                    return false;
                                }
                            });
            start.countDown();
            assertThat(java.util.List.of(x.get(10, TimeUnit.SECONDS), y.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(
                        mapper.administrators().stream()
                                .filter(row -> row.active() && row.member() && !row.suspended())
                                .count())
                .isOne();
    }

    @Test
    void accessChangeAfterRealLockWaitCannotUseExpiredPasswordOrObservation() throws Exception {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID id = memberProfile(member);
        var preview = governance.accessImpact(admin, id, "DEMOTE");
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var future = executor.submit(() -> accessChange(admin, id, preview));
                org.awaitility.Awaitility.await()
                        .atMost(Duration.ofSeconds(5))
                        .until(
                                () ->
                                        jdbc.sql(
                                                        "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_authority_gate%')")
                                                .query(Boolean.class)
                                                .single());
                clock.advance(900);
                connection.commit();
                assertThatThrownBy(() -> future.get(10, TimeUnit.SECONDS))
                        .isInstanceOf(java.util.concurrent.ExecutionException.class);
            }
        }
        assertThat(entry.profile(id).member()).isTrue();
        assertThat(count("platform_access_changes")).isZero();
    }

    @Test
    void actualV13UpgradePreservesMembershipAndHasNoAssumedResponsibilityDomains()
            throws Exception {
        String database = "access_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE DATABASE " + database);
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
                    .target("13")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID id = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals(principal_id,issuer,subject) VALUES(:id,'https://auth.example',:subject)")
                    .param("id", id)
                    .param("subject", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member,suspended,revision) VALUES(:id,now(),true,true,7)")
                    .param("id", id)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("14")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT member AND suspended AND revision=7 FROM laslog.platform_profiles")
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM laslog.platform_responsibility_domains")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.platform_access_changes")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private org.las.log.platform.governance.PlatformAdministratorService.AccessResult accessChange(
            EntryActor actor,
            UUID id,
            org.las.log.platform.governance.PlatformAdministratorService.AccessImpact preview) {
        return governance.changeAccess(
                actor,
                id,
                preview.action(),
                "explicit governance reason",
                true,
                preview.revision(),
                preview.impactDigest(),
                "access-fixture");
    }

    @Test
    void visitorWithInconsistentActiveResponsibilityCannotPassAsUnchangedDemotion() {
        var admin = actor(true);
        bootstrap(admin);
        var visitor = actor(true);
        UUID id = businessProfile(visitor, false);
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,now())")
                .param("id", id)
                .update();
        var preview = governance.accessImpact(admin, id, "DEMOTE");
        assertThat(preview.impacts())
                .extracting(
                        org.las.log.platform.governance.PlatformResponsibilityParticipant.Impact
                                ::effect)
                .containsExactly("REVOKE_PLATFORM_ADMINISTRATOR");
        assertThatThrownBy(() -> accessChange(admin, id, preview))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(org.las.log.api.ApiErrorCode.STATE_CONFLICT));
        assertThat(count("platform_access_changes")).isZero();
        assertThat(entry.profile(id).member()).isFalse();
    }

    private UUID memberProfile(EntryActor actor) {
        return businessProfile(actor, true);
    }

    private PlatformNotificationService notificationWorker() {
        return new PlatformNotificationService(
                notificationMapper,
                entry,
                access,
                sessions,
                clock,
                "https://auth.example",
                transactions);
    }

    private UUID enqueueNotice(EntryActor admin, String kind) {
        return enqueueNotice(
                admin, entry.findPrincipal(admin.issuer(), admin.subject()).id(), kind);
    }

    private UUID enqueueNotice(EntryActor admin, UUID recipient, String kind) {
        var event = UUID.randomUUID();
        entry.audit(
                new PlatformJournal.Audit(
                        event,
                        admin.issuer(),
                        admin.subject(),
                        "FIXTURE",
                        null,
                        "SUCCEEDED",
                        "FIXTURE",
                        null,
                        null,
                        "fixture",
                        clock.instant(),
                        clock.instant().plusSeconds(3600)));
        entry.publish(event, recipient, kind, clock.instant());
        return event;
    }

    @Test
    void suspectNoticeIsIsolatedThenDelayedWithoutLosingHealthyPeersOrChangingRetention() {
        var admin = actor(true);
        bootstrap(admin);
        var broken = enqueueNotice(admin, "WORK_REJECTED");
        var healthy = enqueueNotice(admin, "PROJECT_CREATED");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notifications ADD CONSTRAINT reject_work_notice CHECK(kind<>'WORK_REJECTED')")
                .update();
        try {
            assertThat(notifications.deliverBatch(100)).isEqualTo(2);
            assertThat(notifications.list(admin))
                    .extracting(n -> n.eventId())
                    .contains(healthy)
                    .doesNotContain(broken);
            var run = notifications.diagnostics(admin).lastRun();
            assertThat(run.delivered()).isEqualTo(2);
            assertThat(run.failed()).isOne();
            assertThat(run.outcome()).isEqualTo("RETRY_PENDING");
            assertThatThrownBy(() -> notifications.deliverBatch(10))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(notifications.diagnostics(admin).groups())
                    .singleElement()
                    .satisfies(
                            group -> {
                                assertThat(group.source()).isEqualTo("WORK");
                                assertThat(group.failureCode()).isEqualTo("DATA_CONSTRAINT");
                                assertThat(group.pending()).isEqualTo("1");
                                assertThat(group.delayed()).isEqualTo("1");
                                assertThat(group.attempts()).isEqualTo("2");
                                assertThat(group.nextRetryAt())
                                        .isEqualTo(clock.instant().plusSeconds(30));
                            });
        } finally {
            jdbc.sql("ALTER TABLE laslog.platform_notifications DROP CONSTRAINT reject_work_notice")
                    .update();
        }
        clock.advance(29);
        var later = enqueueNotice(admin, "POLL_OPENED");
        assertThat(notifications.deliverBatch(1)).isOne();
        assertThat(notifications.list(admin))
                .extracting(n -> n.eventId())
                .contains(later)
                .doesNotContain(broken);
        clock.advance(1);
        assertThat(notifications.deliverBatch(1)).isOne();
        assertThat(notifications.diagnostics(admin).groups()).isEmpty();
        assertThat(notifications.list(admin))
                .extracting(n -> n.eventId())
                .containsOnlyOnce(broken, healthy, later);
        assertThat(
                        jdbc.sql(
                                        "SELECT retention_anchor_at FROM laslog.platform_notifications WHERE event_id=:id")
                                .param("id", broken)
                                .query(java.time.OffsetDateTime.class)
                                .single()
                                .toInstant())
                .isEqualTo(clock.instant());
    }

    @Test
    void acknowledgementFailureRollsBackIsolatedFailuresAndWrittenPeersAsOneTransaction() {
        var admin = actor(true);
        bootstrap(admin);
        enqueueNotice(admin, "bad input");
        enqueueNotice(admin, "POLL_OPENED");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT reject_batch_ack CHECK (state<>'DELIVERED' OR kind<>'POLL_OPENED')")
                .update();
        try {
            assertThatThrownBy(() -> notifications.deliverBatch(10))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(notifications.list(admin)).isEmpty();
            var stats = notifications.diagnostics(admin);
            assertThat(stats.lastRun().outcome()).isEqualTo("UNAVAILABLE");
            assertThat(stats.groups()).allSatisfy(g -> assertThat(g.attempts()).isEqualTo("0"));
            assertThat(notifications.status(admin).pending()).isEqualTo("3");
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT reject_batch_ack")
                    .update();
        }
        assertThat(notifications.deliverBatch(10)).isEqualTo(2);
        assertThat(notifications.diagnostics(admin).groups())
                .singleElement()
                .satisfies(g -> assertThat(g.failureCode()).isEqualTo("INVALID_KIND"));
    }

    @Test
    void conflictingInboxIsNotOverwrittenOrAcknowledgedByBulkRepair() {
        var admin = actor(true);
        bootstrap(admin);
        notifications.deliverBatch(10);
        var original = notifications.list(admin).getFirst();
        notifications.read(admin, original.id());
        var readAt = notifications.list(admin).getFirst().readAt();
        jdbc.sql(
                        "UPDATE laslog.platform_notification_outbox SET state='PENDING',kind='SERVER_CHANGED'")
                .update();
        var valid = enqueueNotice(admin, "WORK_ARCHIVED");
        assertThat(notifications.deliverBatch(10)).isOne();
        var after = notifications.list(admin);
        assertThat(after)
                .extracting(n -> n.eventId())
                .containsExactlyInAnyOrder(original.eventId(), valid);
        assertThat(after)
                .filteredOn(n -> n.id().equals(original.id()))
                .singleElement()
                .satisfies(
                        n -> {
                            assertThat(n.kind()).isEqualTo(original.kind());
                            assertThat(n.readAt()).isEqualTo(readAt);
                        });
        assertThat(notifications.diagnostics(admin).groups())
                .singleElement()
                .satisfies(g -> assertThat(g.failureCode()).isEqualTo("INBOX_CONFLICT"));
    }

    @Test
    void exactReplayDoesNotReplaceTheInboxEntryOrExtendItsFirstDeliveryRetention() {
        var admin = actor(true);
        bootstrap(admin);
        assertThat(notifications.status(admin).pending()).isEqualTo("1");
        assertThat(notifications.list(admin)).isEmpty();
        clock.advance(7);
        Instant deliveredAt = clock.instant();
        assertThat(notifications.deliverBatch(10)).isOne();
        var notice = notifications.list(admin).getFirst();
        assertThat(notice.kind()).isEqualTo("HOST_ADMIN_ESTABLISHED");
        assertThat(notice.readAt()).isNull();
        assertThat(notifications.deliverBatch(10)).isZero();
        clock.advance(1);
        notifications.read(admin, notice.id());
        var read = notifications.list(admin).getFirst();
        assertThat(read.readAt()).isEqualTo(clock.instant());

        clock.advance(1);
        notifications.read(admin, notice.id());
        jdbc.sql(
                        "UPDATE laslog.platform_notification_outbox SET state='PENDING' WHERE event_id=:event")
                .param("event", notice.eventId())
                .update(); // Repair of an identical, already visible inbox entry.
        assertThat(notifications.deliverBatch(10)).isOne();
        assertThat(notifications.list(admin)).containsExactly(read);
        assertThat(notifications.status(admin).pending()).isEqualTo("0");
        assertThat(notifications.status(admin).delivered()).isEqualTo("1");

        Instant expiresAt = deliveredAt.plus(Duration.ofDays(90));
        clock.advance(Duration.between(clock.instant(), expiresAt.minusSeconds(1)).toSeconds());
        var signedInAgain = actor(false, admin.subject());
        assertThat(notifications.list(signedInAgain)).containsExactly(read);
        clock.advance(1);
        assertThat(notifications.list(signedInAgain)).isEmpty();
    }

    @Test
    void readingAllPagesLeavesOtherRecipientsAndDelayedEventsUnread() {
        var admin = actor(true);
        bootstrap(admin);
        var next = actor(true);
        var member = memberProfile(next);
        notifications.deliverBatch(10);
        var first = notifications.list(admin).getFirst().id();
        notifications.read(admin, first);
        var readAt = notifications.list(admin).getFirst().readAt();
        clock.advance(1);
        governance.change(
                admin,
                member,
                true,
                "second",
                true,
                governance.overview(admin).revision(),
                "grant");
        notifications.deliverBatch(10);
        assertThat(notifications.unreadCount(admin)).isOne();
        assertThat(notifications.inbox(admin, 1, 1, false, null).hasMore()).isTrue();
        assertThat(notifications.inbox(admin, 2, 1, false, null).items().getFirst().id())
                .isEqualTo(first);
        assertThat(notifications.inbox(admin, 1, 1, true, null).hasMore()).isFalse();
        assertThat(
                        notifications
                                .inbox(
                                        admin,
                                        1,
                                        1,
                                        false,
                                        org.las.log.platform.notification
                                                .PlatformNotificationService.Category.SERVER)
                                .items())
                .isEmpty();
        governance.change(
                admin,
                member,
                false,
                "remove",
                true,
                governance.overview(admin).revision(),
                "stop");
        clock.advance(1);
        notifications.readAll(admin);
        notifications.readAll(admin);
        assertThat(notifications.unreadCount(admin)).isZero();
        assertThat(notifications.list(admin))
                .filteredOn(row -> row.id().equals(first))
                .singleElement()
                .satisfies(row -> assertThat(row.readAt()).isEqualTo(readAt));
        assertThat(notifications.unreadCount(next)).isOne();
        notifications.deliverBatch(10);
        assertThat(notifications.unreadCount(admin)).isOne();
        assertThat(notifications.unreadCount(next)).isEqualTo(2);
    }

    @Test
    void notificationFailureRetainsPendingIntentWithoutUndoingCommittedAdministrator() {
        var admin = actor(true);
        bootstrap(admin);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notifications ADD CONSTRAINT fixture_reject_inbox CHECK(kind<>'HOST_ADMIN_ESTABLISHED')")
                .update();
        try {
            assertThatThrownBy(() -> notifications.deliverBatch(10))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notifications DROP CONSTRAINT fixture_reject_inbox")
                    .update();
        }
        assertThat(count("platform_administrators")).isOne();
        assertThat(notifications.status(admin).pending()).isEqualTo("1");
        assertThat(count("platform_notifications")).isZero();
        notifications.deliverBatch(10);
        assertThat(count("platform_notifications")).isOne();
    }

    @Test
    void onlyRecipientCanReadOrAcknowledgeAndNoReasonOrOtherIdentityLeaks() {
        var admin = actor(true);
        bootstrap(admin);
        var member = actor(true);
        UUID target = memberProfile(member);
        governance.change(
                admin,
                target,
                true,
                "private governance reason",
                true,
                governance.overview(admin).revision(),
                "notice");
        notifications.deliverBatch(100);
        var own = notifications.list(member);
        assertThat(own).hasSize(1);
        assertThat(own.toString())
                .doesNotContain("private governance reason", admin.subject().toString());
        UUID other =
                notifications.list(admin).stream()
                        .filter(n -> n.kind().equals("HOST_ADMIN_ESTABLISHED"))
                        .findFirst()
                        .orElseThrow()
                        .id();
        assertThatThrownBy(() -> notifications.read(member, other))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode.RESOURCE_NOT_FOUND));
        assertThat(
                        notifications.list(admin).stream()
                                .filter(n -> n.id().equals(other))
                                .findFirst()
                                .orElseThrow()
                                .readAt())
                .isNull();
    }

    @Test
    void unenteredSuspendedAndEndedSessionCannotAccessNotificationInboxOrAdminStatus() {
        var admin = actor(true);
        bootstrap(admin);
        notifications.deliverBatch(10);
        var member = actor(true);
        UUID id = memberProfile(member);
        assertThatThrownBy(() -> notifications.list(actor(true))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> notifications.status(member)).isInstanceOf(ApiException.class);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", id)
                .update();
        assertThatThrownBy(() -> notifications.list(member)).isInstanceOf(ApiException.class);
        sessions.end(admin.login());
        assertThatThrownBy(() -> notifications.list(admin))
                .isInstanceOf(SecurityStateException.class);
    }

    @Test
    void concurrentWorkersDeliverBoundedWindowsOncePerRecipientWhileTheOldestIsLocked()
            throws Exception {
        var admin = actor(true);
        bootstrap(admin);
        assertThat(notifications.deliverBatch(1)).isOne();
        var bootstrapEvent = notifications.list(admin).getFirst().eventId();
        var member = actor(false);
        var memberId = memberProfile(member);
        clock.advance(1);
        var oldestEvent = enqueueNotice(admin, "PROJECT_CREATED");
        clock.advance(1);
        var shared = enqueueNotice(admin, "WORK_ARCHIVED");
        entry.publish(shared, memberId, "WORK_ARCHIVED", clock.instant());
        clock.advance(1);
        var memberEvent = enqueueNotice(admin, memberId, "POLL_OPENED");
        clock.advance(1);
        var tail = enqueueNotice(admin, "SERVER_CHANGED");

        jdbc.sql(
                        """
                        CREATE FUNCTION laslog.fixture_hold_oldest_notice() RETURNS trigger
                        LANGUAGE plpgsql AS $$
                        BEGIN
                            PERFORM pg_advisory_xact_lock(190089);
                            RETURN NEW;
                        END;
                        $$
                        """)
                .update();
        try (var executor = Executors.newFixedThreadPool(2);
                var gate = POSTGRES.createConnection("")) {
            jdbc.sql(
                            """
                            CREATE TRIGGER fixture_hold_oldest_notice AFTER INSERT ON laslog.platform_notifications
                            FOR EACH ROW WHEN (NEW.kind = 'PROJECT_CREATED')
                            EXECUTE FUNCTION laslog.fixture_hold_oldest_notice()
                            """)
                    .update();
            gate.setAutoCommit(false);
            int gatePid;
            try (var statement = gate.createStatement();
                    var row =
                            statement.executeQuery(
                                    "SELECT pg_backend_pid(), pg_advisory_xact_lock(190089)")) {
                row.next();
                gatePid = row.getInt(1);
            }

            var start = new CyclicBarrier(2);
            var completed = new ExecutorCompletionService<Integer>(executor);
            try {
                for (var worker : List.of(notifications, notificationWorker())) {
                    completed.submit(
                            () -> {
                                start.await(5, TimeUnit.SECONDS);
                                return worker.deliverBatch(2);
                            });
                }
                org.awaitility.Awaitility.await()
                        .atMost(Duration.ofSeconds(5))
                        .until(
                                () ->
                                        jdbc.sql(
                                                        """
                                                        SELECT EXISTS (
                                                            SELECT FROM pg_locks
                                                            WHERE locktype='advisory' AND NOT granted
                                                              AND :gate = ANY(pg_blocking_pids(pid))
                                                        )
                                                        """)
                                                .param("gate", gatePid)
                                                .query(Boolean.class)
                                                .single());
                var unlocked = completed.poll(10, TimeUnit.SECONDS);
                assertThat(unlocked)
                        .as("a worker can finish while the oldest intent is locked")
                        .isNotNull();
                assertThat(unlocked.get(10, TimeUnit.SECONDS)).isEqualTo(2);
                assertThat(notifications.status(admin).delivered()).isEqualTo("3");
                assertThat(notifications.list(admin))
                        .extracting(Notice::eventId)
                        .contains(bootstrapEvent)
                        .doesNotContain(oldestEvent, tail);
            } finally {
                gate.rollback();
            }
            var oldest = completed.poll(10, TimeUnit.SECONDS);
            assertThat(oldest)
                    .as("the held window finishes after the gate is released")
                    .isNotNull();
            assertThat(oldest.get(10, TimeUnit.SECONDS)).isEqualTo(2);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER IF EXISTS fixture_hold_oldest_notice ON laslog.platform_notifications")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_hold_oldest_notice()").update();
        }

        assertThat(notifications.deliverBatch(2)).isOne();
        assertThat(notifications.deliverBatch(2)).isZero();
        assertThat(notifications.list(admin))
                .extracting(Notice::eventId)
                .containsExactlyInAnyOrder(bootstrapEvent, oldestEvent, shared, tail);
        assertThat(notifications.list(member))
                .extracting(Notice::eventId)
                .containsExactlyInAnyOrder(shared, memberEvent);
    }

    @Test
    void boundedInboxDoesNotMarkReadOrExposeAuditReasonAndRejectsInvalidBatch() {
        var admin = actor(true);
        bootstrap(admin);
        assertThatThrownBy(() -> notifications.deliverBatch(101))
                .isInstanceOf(IllegalArgumentException.class);
        notifications.deliverBatch(1);
        for (int i = 0; i < 105; i++) {
            UUID event = UUID.randomUUID();
            entry.audit(
                    new PlatformJournal.Audit(
                            event,
                            admin.issuer(),
                            admin.subject(),
                            "FIXTURE",
                            null,
                            "SUCCEEDED",
                            "FIXTURE",
                            null,
                            null,
                            "fixture",
                            clock.instant(),
                            clock.instant().plusSeconds(3600)));
            entry.publish(
                    event,
                    entry.findPrincipal(admin.issuer(), admin.subject()).id(),
                    "FIXTURE_NOTICE",
                    clock.instant());
        }
        notifications.deliverBatch(100);
        notifications.deliverBatch(100);
        assertThat(notifications.list(admin))
                .hasSize(100)
                .allSatisfy(notice -> assertThat(notice.readAt()).isNull());
    }

    @Test
    void restartedWorkerRecoversTheRolledBackBacklogAfterAuditCleanup() {
        var admin = actor(true);
        bootstrap(admin);
        assertThat(notifications.deliverBatch(1)).isOne();
        var bootstrapEvent = notifications.list(admin).getFirst().eventId();
        var prior = enqueueNotice(admin, "PROJECT_CREATED");
        assertThat(notifications.deliverBatch(1)).isOne();
        var committed = notifications.list(admin);
        clock.advance(1);
        var first = enqueueNotice(admin, "WORK_ARCHIVED");
        clock.advance(1);
        var rejected = enqueueNotice(admin, "POLL_OPENED");
        clock.advance(1);
        var later = enqueueNotice(admin, "SERVER_CHANGED");

        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_delivery CHECK(state<>'DELIVERED' OR kind<>'POLL_OPENED')")
                .update();
        try {
            assertThatThrownBy(() -> notifications.deliverBatch(2))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_delivery")
                    .update();
        }
        assertThat(notifications.list(admin)).isEqualTo(committed);
        assertThat(notifications.status(admin).pending()).isEqualTo("3");

        // The fixture audit deadlines have all passed. Only the pending intents still pin theirs.
        clock.advance(3600);
        new SharedRetentionService(retentionMapper, clock, transactions).runBatch(100);
        assertThat(
                        jdbc.sql(
                                        "SELECT event_id FROM laslog.platform_audit_events WHERE action='FIXTURE'")
                                .query(UUID.class)
                                .list())
                .containsExactlyInAnyOrder(first, rejected, later);

        var restarted = notificationWorker();
        assertThat(restarted.deliverBatch(2)).isEqualTo(2);
        assertThat(restarted.list(admin))
                .extracting(Notice::eventId)
                .containsExactlyInAnyOrder(bootstrapEvent, prior, first, rejected);
        assertThat(restarted.deliverBatch(2)).isOne();
        assertThat(restarted.deliverBatch(2)).isZero();
        assertThat(restarted.list(admin))
                .extracting(Notice::eventId)
                .containsExactlyInAnyOrder(bootstrapEvent, prior, first, rejected, later);
    }

    @Test
    void actualV12UpgradePreservesPendingOutboxWithoutInventingDeliveredNotice() throws Exception {
        String database = "notification_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE DATABASE " + database);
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
                    .target("12")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID id = UUID.randomUUID();
            UUID event = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals(principal_id,issuer,subject) VALUES(:id,'https://auth.example',:subject)")
                    .param("id", id)
                    .param("subject", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),false)")
                    .param("id", id)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_audit_events(event_id,actor_issuer,actor_subject,action,outcome,reason,request_id,occurred_at,retain_until) VALUES(:event,'https://auth.example',:subject,'FIXTURE','SUCCEEDED','FIXTURE','fixture',now(),now()+interval '2 years')")
                    .param("event", event)
                    .param("subject", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_notification_outbox(event_id,recipient_id,kind,created_at) VALUES(:event,:id,'INVITATION_REDEEMED',now())")
                    .param("event", event)
                    .param("id", id)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT state FROM laslog.platform_notification_outbox")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("PENDING");
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM laslog.platform_notification_outbox WHERE failure_count=0 AND last_failure_at IS NULL AND failure_code IS NULL AND retry_at IS NULL")
                                    .query(Long.class)
                                    .single())
                    .isOne();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.platform_notifications")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void ownProfileReadNeverCreatesEntryAndVisitorEditsNeedNoPasswordOrRole() {
        var unentered = actor(false);
        assertThatThrownBy(() -> profiles.read(unentered)).isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                profiles.update(
                                        unentered, "name", "bio", true, "\"v0\"", "unentered"))
                .isInstanceOf(ApiException.class);
        assertThat(count("platform_profiles")).isZero();
        assertThat(count("platform_principals")).isZero();
        var visitor = actor(false);
        UUID id = businessProfile(visitor, false);
        var initial = profiles.read(visitor);
        assertThat(initial.principalId()).isEqualTo(id);
        assertThat(initial.displayName()).isNull();
        assertThat(initial.bio()).isNull();
        assertThat(initial.updatedAt()).isNull();
        var changed = profiles.update(visitor, "我的名字", "普通简介", true, "\"v0\"", "edit");
        assertThat(changed.revision()).isEqualTo("1");
        assertThat(changed.updatedAt()).isEqualTo(clock.instant());
        assertThat(changed.toString()).doesNotContain("我的名字", "普通简介");
        assertThat(profileMapper.own(visitor.issuer(), visitor.subject()).toString())
                .doesNotContain("我的名字", "普通简介");
        assertThat(entry.profile(id).member()).isFalse();
        assertThat(entry.activeAdministrator(id)).isFalse();
        assertThat(count("platform_administrators")).isZero();
    }

    @Test
    void profileNormalizationNoOpClearingAndAuditDoNotRetainPersonalTextSnapshots() {
        var person = actor(false);
        businessProfile(person, true);
        var created =
                profiles.update(
                        person, "\u2003名字\u00a0", " first\r\nsecond ", true, "\"v0\"", "first");
        assertThat(created.displayName()).isEqualTo("名字");
        assertThat(created.bio()).isEqualTo("first\nsecond");
        clock.advance(1);
        var same = profiles.update(person, "名字", "first\nsecond", true, "\"v1\"", "no-op");
        assertThat(same).isEqualTo(created);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='PROFILE_SELF_UPDATE' AND outcome='SUCCEEDED'")
                                .query(Long.class)
                                .single())
                .isOne();
        var cleared = profiles.update(person, " \u00a0", null, true, "\"v1\"", "clear");
        assertThat(cleared.displayName()).isNull();
        assertThat(cleared.bio()).isNull();
        assertThat(cleared.revision()).isEqualTo("2");
        assertThat(
                        jdbc.sql(
                                        "SELECT row_to_json(a)::text FROM laslog.platform_audit_events a WHERE action='PROFILE_SELF_UPDATE'")
                                .query(String.class)
                                .list())
                .allSatisfy(
                        row ->
                                assertThat(row)
                                        .doesNotContain(
                                                "名字", "first\\nsecond", "displayName", "bio"));
        assertThat(
                        jdbc.sql(
                                        "SELECT bool_and(retain_until=occurred_at+interval '90 days') FROM laslog.platform_audit_events WHERE action='PROFILE_SELF_UPDATE'")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(count("platform_notification_outbox")).isZero();
    }

    @Test
    void profileStrongVersionIsRequiredAndCannotBeBypassedByUnconfirmedOrWeakWrites() {
        var person = actor(false);
        businessProfile(person, true);
        for (String expected : new String[] {null, "\"v1\"", "W/\"v0\"", "*"}) {
            assertThatThrownBy(
                            () ->
                                    profiles.update(
                                            person, "new", null, true, expected, "bad-version"))
                    .isInstanceOf(ApiException.class);
        }
        assertThatThrownBy(
                        () -> profiles.update(person, "new", null, false, "\"v0\"", "unconfirmed"))
                .isInstanceOf(ApiException.class);
        var updated = profiles.update(person, "name", null, true, "\"v0\"", "first");
        assertThatThrownBy(
                        () -> profiles.update(person, "name", null, true, "\"v0\"", "stale-no-op"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode.PRECONDITION_FAILED));
        assertThat(profiles.read(person)).isEqualTo(updated);
    }

    @Test
    void profileUnicodeAndPlainTextLimitsReachActualPostgresAndInvalidInputRollsNothingForward() {
        var person = actor(false);
        businessProfile(person, true);
        String name = "😀".repeat(64);
        String bio = "界".repeat(500);
        var stored = profiles.update(person, name, bio, true, "\"v0\"", "unicode");
        assertThat(profiles.read(person)).isEqualTo(stored);
        for (String invalid :
                new String[] {"😀".repeat(65), "line\nname", "null\u0000name", "lone\uD800"})
            assertThatThrownBy(
                            () ->
                                    profiles.update(
                                            person,
                                            invalid,
                                            "unchanged",
                                            true,
                                            "\"v1\"",
                                            "invalid"))
                    .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                profiles.update(
                                        person,
                                        "valid",
                                        "x".repeat(501),
                                        true,
                                        "\"v1\"",
                                        "bio-length"))
                .isInstanceOf(ApiException.class);
        assertThat(profiles.read(person)).isEqualTo(stored);
        var literal =
                profiles.update(
                        person,
                        "<b>not markup</b>",
                        "<script>plain text</script>",
                        true,
                        "\"v1\"",
                        "literal");
        assertThat(literal.bio()).isEqualTo("<script>plain text</script>");
    }

    @Test
    void separateProfilesAndVerifiedLoginIdentityPreventCrossAccountEdits() {
        var first = actor(false);
        var second = actor(false);
        businessProfile(first, true);
        businessProfile(second, false);
        profiles.update(first, "first", "first private bio", true, "\"v0\"", "first");
        profiles.update(second, "second", "second private bio", true, "\"v0\"", "second");
        assertThat(profiles.read(first).bio()).isEqualTo("first private bio");
        assertThat(profiles.read(second).bio()).isEqualTo("second private bio");
        var forged = new EntryActor(second.issuer(), second.subject(), first.login());
        assertThatThrownBy(() -> profiles.update(forged, "forged", null, true, "\"v1\"", "forged"))
                .isInstanceOf(ApiException.class);
        assertThat(profiles.read(second).displayName()).isEqualTo("second");
    }

    @Test
    void profileSuspensionTerminalDenialAndLogoutRefuseProtectedPersonalData() {
        var person = actor(false);
        UUID id = businessProfile(person, true);
        profiles.update(person, "saved", null, true, "\"v0\"", "saved");
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", id)
                .update();
        assertThatThrownBy(() -> profiles.read(person))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(
                                                org.las.log.api.ApiErrorCode
                                                        .PLATFORM_ACCESS_SUSPENDED));
        assertThatThrownBy(
                        () -> profiles.update(person, "blocked", null, true, "\"v1\"", "blocked"))
                .isInstanceOf(ApiException.class);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=false WHERE principal_id=:id")
                .param("id", id)
                .update();
        reasons.put(person.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        assertThatThrownBy(() -> profiles.read(person))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(org.las.log.api.ApiErrorCode.SSO_ACCESS_DENIED));
        var another = actor(false);
        UUID other = businessProfile(another, true);
        jdbc.sql("UPDATE laslog.platform_principals SET terminal=true WHERE principal_id=:id")
                .param("id", other)
                .update();
        assertThatThrownBy(() -> profiles.read(another)).isInstanceOf(ApiException.class);
        var ended = actor(false);
        businessProfile(ended, false);
        sessions.end(ended.login());
        assertThatThrownBy(() -> profiles.read(ended)).isInstanceOf(SecurityStateException.class);
    }

    @Test
    void concurrentSameProfileVersionCommitsExactlyOneEditAndAudit() throws Exception {
        var person = actor(false);
        businessProfile(person, true);
        var secondHandle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        person.issuer(),
                        person.subject(),
                        "second-sid-" + person.subject(),
                        clock.time.plusSeconds(7200),
                        clock.time.plusSeconds(14400),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "fixture-second-access",
                                        clock.time,
                                        clock.time.plusSeconds(7200)),
                                null,
                                Set.of()));
        var secondBrowser = new EntryActor(person.issuer(), person.subject(), secondHandle);
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    profiles.update(person, "A", null, true, "\"v0\"", "A");
                                    return true;
                                } catch (ApiException conflict) {
                                    return false;
                                }
                            });
            var b =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    profiles.update(secondBrowser, "B", null, true, "\"v0\"", "B");
                                    return true;
                                } catch (ApiException conflict) {
                                    return false;
                                }
                            });
            start.countDown();
            assertThat(java.util.List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(profiles.read(person).revision()).isEqualTo("1");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='PROFILE_SELF_UPDATE' AND outcome='SUCCEEDED'")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void profileGovernanceRevisionConflictsAndMemberDemotionPreservesOwnText() {
        var admin = actor(true);
        bootstrap(admin);
        var person = actor(false);
        UUID id = businessProfile(person, true);
        profiles.update(person, "personal name", "retained biography", true, "\"v0\"", "edit");
        var preview = governance.accessImpact(admin, id, "DEMOTE");
        accessChange(admin, id, preview);
        assertThatThrownBy(() -> profiles.update(person, "stale", null, true, "\"v1\"", "stale"))
                .isInstanceOf(ApiException.class);
        var kept = profiles.read(person);
        assertThat(kept.displayName()).isEqualTo("personal name");
        assertThat(kept.bio()).isEqualTo("retained biography");
        assertThat(kept.revision()).isEqualTo("2");
        assertThat(
                        profiles.update(
                                        person,
                                        "visitor name",
                                        null,
                                        true,
                                        "\"v2\"",
                                        "visitor-edit")
                                .revision())
                .isEqualTo("3");
        assertThat(entry.profile(id).member()).isFalse();
    }

    @Test
    void profileAuditFailureRollsBackValuesRevisionAndUpdatedAt() {
        var person = actor(false);
        businessProfile(person, true);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT fixture_reject_profile_audit CHECK(action<>'PROFILE_SELF_UPDATE' OR outcome<>'SUCCEEDED')")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    profiles.update(
                                            person,
                                            "private",
                                            "private biography",
                                            true,
                                            "\"v0\"",
                                            "auditfault"))
                    .isInstanceOf(ApiException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_audit_events DROP CONSTRAINT fixture_reject_profile_audit")
                    .update();
        }
        var unchanged = profiles.read(person);
        assertThat(unchanged.displayName()).isNull();
        assertThat(unchanged.bio()).isNull();
        assertThat(unchanged.updatedAt()).isNull();
        assertThat(unchanged.revision()).isEqualTo("0");
        assertThat(
                        jdbc.sql(
                                        "SELECT row_to_json(a)::text FROM laslog.platform_audit_events a WHERE action='PROFILE_SELF_UPDATE'")
                                .query(String.class)
                                .list())
                .allSatisfy(row -> assertThat(row).doesNotContain("private biography"));
    }

    @Test
    void queryOutageAndChangedEpochCannotServeOrEditOldPersonalData() {
        var person = actor(false);
        businessProfile(person, true);
        profiles.update(person, "saved", null, true, "\"v0\"", "saved");
        reasons.put(person.subject(), SsoAccessState.Reason.ACCOUNT_STATE_INVALID);
        clock.advance(61);
        assertThatThrownBy(() -> profiles.read(person))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThatThrownBy(
                        () ->
                                profiles.update(
                                        person, "unavailable", null, true, "\"v1\"", "outage"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(profileMapper.own(person.issuer(), person.subject()).displayName())
                .isEqualTo("saved");
        reasons.remove(person.subject());
        profiles.read(person);
        reconcileNewEpoch(person);
        assertThatThrownBy(() -> profiles.read(person)).isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(
                        () -> profiles.update(person, "old-epoch", null, true, "\"v1\"", "epoch"))
                .isInstanceOf(SecurityStateException.class);
        assertThat(sessions.isActive(person.login())).isFalse();
        assertThat(profileMapper.own(person.issuer(), person.subject()).displayName())
                .isEqualTo("saved");
    }

    @Test
    void realProfileRowLockWaitCannotAcceptExpiredSsoObservationAfterWrite() throws Exception {
        var person = actor(false);
        UUID id = businessProfile(person, true);
        profiles.read(person);
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            try (var statement =
                    connection.prepareStatement(
                            "SELECT principal_id FROM laslog.platform_profiles WHERE principal_id=? FOR UPDATE")) {
                statement.setObject(1, id);
                statement.executeQuery();
            }
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var future =
                        executor.submit(
                                () ->
                                        profiles.update(
                                                person, "late", null, true, "\"v0\"", "lockwait"));
                org.awaitility.Awaitility.await()
                        .atMost(Duration.ofSeconds(5))
                        .until(
                                () ->
                                        jdbc.sql(
                                                        "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_profiles%')")
                                                .query(Boolean.class)
                                                .single());
                clock.advance(61);
                connection.commit();
                assertThatThrownBy(() -> future.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SsoStateUnavailableException.class);
            }
        }
        assertThat(profiles.read(person).displayName()).isNull();
        assertThat(profiles.read(person).revision()).isEqualTo("0");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='PROFILE_SELF_UPDATE' AND outcome='SUCCEEDED'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void actualV14UpgradePreservesProfileFactsAndDoesNotCopyOrInventIdentityPresentation()
            throws Exception {
        String database = "profile_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE DATABASE " + database);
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
                    .target("14")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID id = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals(principal_id,issuer,subject) VALUES(:id,'https://auth.example',:subject)")
                    .param("id", id)
                    .param("subject", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member,suspended,revision) VALUES(:id,now(),false,true,7)")
                    .param("id", id)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT NOT member AND suspended AND revision=7 AND display_name IS NULL AND bio IS NULL AND profile_updated_at IS NULL FROM laslog.platform_profiles")
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.platform_profiles")
                                    .query(Long.class)
                                    .single())
                    .isOne();
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private UUID businessProfile(EntryActor actor, boolean member) {
        UUID id = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(id, actor.issuer(), actor.subject(), false));
        entry.insertProfile(id, clock.instant(), member);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        return id;
    }

    private UUID recovery(EntryActor actor) {
        var issued = hostService.issue("RECOVERY", OPERATOR);
        service.bind(actor, issued.token());
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        service.activate(actor, issued.claimId());
        return issued.claimId();
    }

    private void bootstrap(EntryActor actor) {
        var issued = hostService.issue("BOOTSTRAP", OPERATOR);
        service.bind(actor, issued.token());
        hostService.confirmHost(issued.claimId(), actor.issuer(), actor.subject(), OPERATOR, os);
        service.activate(actor, issued.claimId());
        org.las.log.test.PeopleFixtures.ready(
                jdbc, entry.findPrincipal(actor.issuer(), actor.subject()).id());
    }

    private EntryActor actor(boolean recent) {
        return actor(recent, UUID.randomUUID());
    }

    private EntryActor actor(boolean recent, UUID subject) {
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        subject,
                        "sid-" + subject,
                        clock.time.plusSeconds(7200),
                        clock.time.plusSeconds(14400),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "fixture-access", clock.time, clock.time.plusSeconds(7200)),
                                null,
                                Set.of()));
        var actor = new EntryActor("https://auth.example", subject, handle);
        if (recent) refreshPassword(actor);
        return actor;
    }

    private void refreshPassword(EntryActor actor) {
        var pending = passwords.begin(actor.login(), "/workspace");
        String state = UUID.randomUUID().toString();
        passwords.bind(actor.login(), pending.id(), state);
        passwords.complete(
                actor.login(),
                pending.id(),
                state,
                actor.issuer(),
                actor.subject(),
                "sid-" + actor.subject(),
                clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private static final class MutableClock extends Clock {
        volatile Instant time = Instant.parse("2026-10-12T00:00:00.123456Z");
        volatile long nanos;

        void advance(long seconds) {
            time = time.plusSeconds(seconds);
            nanos += seconds * 1_000_000_000L;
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
