package org.las.log.platform.visitor;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.platform.visitor.infrastructure.VisitorMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class VisitorAssignmentIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired VisitorMapper mapper;
    @Autowired org.las.log.gateway.execution.GameExecutionQuery executions;
    @Autowired EntryMapper entry;
    @Autowired GovernanceMapper governance;
    @Autowired SessionCustodyMapper sessionMapper;
    @Autowired PasswordEvidenceMapper passwordMapper;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired org.las.log.authorization.AuthorizationSubjects authorizationFacts;
    org.las.log.authorization.AuthorizationExplanationService explanations;

    @Autowired
    org.las.log.platform.entry.infrastructure.InvitationGrantMapper invitationGrantMapper;

    org.las.log.platform.entry.PlatformEntryService invitations;
    MutableClock clock;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody passwords;
    SsoAccessObservationService access;
    VisitorAssignmentService service;
    EntryActor admin, visitor;
    UUID principal, server, poll, announcement;
    boolean failHook;
    long advanceHook;
    final Map<UUID, SsoAccessState.Reason> reasons = new HashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    org.las.log.project.ProjectAccountLifecycleMapper projectAccounts;

    @org.springframework.beans.factory.annotation.Autowired
    org.las.log.project.ProjectMembershipMapper projectMemberships;

    @BeforeEach
    void setup() {
        jdbc.sql(
                        "TRUNCATE laslog.resource_references,laslog.reference_mention_state,laslog.reference_documents,laslog.project_completion_occurrences,laslog.formal_stream_receipts,laslog.formal_stream_facts,laslog.formal_streams,laslog.independent_bcl_sid_guards,"
                                + "laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.project_task_deadline_notices,laslog.content_like_windows,laslog.content_likes,laslog.project_posts,laslog.project_activity_events,laslog.project_media_images,laslog.project_media_documents,laslog.project_presentations,laslog.work_tag_links,laslog.work_tags,laslog.project_task_assignments,laslog.project_task_checklist,laslog.project_task_dependencies,laslog.project_tasks,laslog.project_progress_stages,laslog.project_progress,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.projects,laslog.project_memberships,laslog.project_owners,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_roles,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_member_invitations,laslog.project_changes,laslog.project_operation_keys,laslog.project_operations,laslog.project_trusted_deleted_subjects,laslog.project_owner_proposals,laslog.project_owner_responses,laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"
                                + "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"
                                + "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_assignment_changes,laslog.visitor_access_assignments,laslog.visitor_resource_domains,laslog.platform_access_changes,laslog.platform_responsibility_domains,laslog.platform_administrator_change_reasons,laslog.platform_administrator_changes,laslog.platform_host_security_audit,laslog.platform_recovery_operations,laslog.platform_host_claims,laslog.platform_notifications,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.invitation_issue_receipts,laslog.invitation_redemptions,laslog.onboarding_invitations,laslog.platform_administrators,laslog.platform_profiles,laslog.platform_principals,laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_session_logout_guards,laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        jdbc.sql("INSERT INTO laslog.platform_responsibility_domains VALUES('projects')").update();
        jdbc.sql("INSERT INTO laslog.visitor_resource_domains VALUES('PROJECT')").update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true,revision=1").update();
        clock = new MutableClock();
        reasons.clear();
        failHook = false;
        advanceHook = 0;
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions =
                new SessionTokenCustody(
                        sessionMapper,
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
                                    "visitor-epoch",
                                    reason == SsoAccessState.Reason.ACTIVE
                                            ? SsoAccessState.Decision.ALLOWED
                                            : SsoAccessState.Decision.DENIED,
                                    reason,
                                    reason.ordinal() + 1,
                                    Instant.parse("2026-10-13T00:00:00Z"));
                        },
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        admin = actor(true, true);
        visitor = actor(false, false);
        principal = entry.findPrincipal(visitor.issuer(), visitor.subject()).id();
        jdbc.sql("INSERT INTO laslog.platform_administrators VALUES(:id,true,now())")
                .param("id", entry.findPrincipal(admin.issuer(), admin.subject()).id())
                .update();
        jdbc.sql(
                        "CREATE TABLE laslog.fixture_visitor_resources(id uuid PRIMARY KEY,type varchar(16),scope_id uuid,revision bigint NOT NULL,active boolean NOT NULL,admitted boolean NOT NULL,entitlement boolean NOT NULL)")
                .update();
        server = resource(ScopeType.SERVER, null);
        poll = resource(ScopeType.POLL, null);
        announcement = resource(ScopeType.ANNOUNCEMENT, server);
        for (ScopeType type : List.of(ScopeType.SERVER, ScopeType.POLL, ScopeType.ANNOUNCEMENT))
            jdbc.sql("INSERT INTO laslog.visitor_resource_domains VALUES(:type)")
                    .param("type", type.name())
                    .update();
        service = build();
        var resourceRegistry =
                new VisitorResourceRegistry(
                        mapper,
                        List.of(
                                owner(ScopeType.SERVER),
                                owner(ScopeType.POLL),
                                owner(ScopeType.ANNOUNCEMENT),
                                new org.las.log.project.ProjectVisitorResourceOwner(
                                        projectMemberships,
                                        new org.las.log.time.TimeAuthority(
                                                clock, () -> clock.nanos))));
        var grantService =
                new org.las.log.platform.entry.InvitationGrantService(
                        invitationGrantMapper, resourceRegistry, service, clock);
        invitations =
                new org.las.log.platform.entry.PlatformEntryService(
                        entry,
                        access,
                        sessions,
                        new org.las.log.platform.entry.InvitationSecrets(keys),
                        clock,
                        transactions,
                        grantService,
                        passwords);
        explanations =
                new org.las.log.authorization.AuthorizationExplanationService(
                        authorizationFacts,
                        entry,
                        resourceRegistry,
                        service,
                        access,
                        sessions,
                        "https://auth.example",
                        clock,
                        transactions);
    }

    @AfterEach
    void drop() {
        jdbc.sql("DROP TABLE IF EXISTS laslog.fixture_visitor_resources").update();
    }

    @Test
    void catalogAndRealScopeAreMandatoryAndNoArbitraryPermissionOrUuidIsGranted() {
        assertThat(service.catalog(admin)).hasSize(7);
        assertThat(
                        service.catalog(admin).stream()
                                .filter(c -> c.scopeType().equals("WORK"))
                                .findFirst()
                                .orElseThrow()
                                .ownerAvailable())
                .isFalse();
        assertCode(
                () -> grant("work.read", UUID.randomUUID(), null),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assertCode(
                () -> grant("platform.administrator.manage", server, null),
                ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () -> grant("server.content.read", UUID.randomUUID(), null),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(mapper.list(principal)).isEmpty();
        assertCode(() -> service.catalog(visitor), ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void assignmentAndOwnerAdmissionAreIndependentAndReductionIsImmediate() {
        grant("server.content.read", server, null);
        assertThat(entry.profile(principal).member()).isFalse();
        assertThat(entry.activeAdministrator(principal)).isFalse();
        assertCode(
                () -> use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"),
                ApiErrorCode.ACCESS_DENIED);
        admit(announcement, true);
        assertThat(use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"))
                .isEqualTo("used");
        admit(announcement, false);
        assertCode(
                () -> use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"),
                ApiErrorCode.ACCESS_DENIED);
        assertThat(service.own(visitor)).hasSize(1);
    }

    @Test
    void admissionWrongScopeAndContentQualificationNeverImplyEachOther() {
        admit(announcement, true);
        assertCode(
                () -> use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"),
                ApiErrorCode.ACCESS_DENIED);
        UUID other = resource(ScopeType.SERVER, null);
        grant("server.content.read", other, null);
        assertCode(
                () -> use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"),
                ApiErrorCode.ACCESS_DENIED);
        grant("server.access.qualify", server, null);
        assertThat(use(ScopeType.SERVER, server, "server.access.qualify")).isEqualTo("used");
        assertCode(
                () -> use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"),
                ApiErrorCode.ACCESS_DENIED);
        assertThat(entitled()).isFalse();
    }

    @Test
    void pollVoteRequiresSeparateReadAndBothOwnerGates() {
        admit(poll, true);
        grant("poll.vote", poll, null);
        assertCode(() -> use(ScopeType.POLL, poll, "poll.vote"), ApiErrorCode.ACCESS_DENIED);
        var readable = grant("poll.read", poll, null);
        assertThat(use(ScopeType.POLL, poll, "poll.vote")).isEqualTo("used");
        service.revoke(admin, readable.id(), "remove read", true, revision(), "revoke");
        assertCode(() -> use(ScopeType.POLL, poll, "poll.vote"), ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void pendingProofReevaluatesPreviouslyDeniedReadAndExpiresAtItsExactBoundary() {
        admit(poll, true);
        var initial = clock.instant();
        var until = initial.plusSeconds(2);
        grant("poll.vote", poll, null);
        clock.advance(1);
        grant("poll.read", poll, until);
        clock.time = initial;

        new org.springframework.transaction.support.TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            assertThat(entry.shareGate()).isTrue();
                            try (var read =
                                    service.pollRead(
                                            principal,
                                            List.of(
                                                    new VisitorAssignmentService.PollScope(
                                                            poll, null, null)))) {
                                assertThat(
                                                read.prove(poll, VisitorCapability.POLL_VOTE)
                                                        .candidate())
                                        .isFalse();
                                clock.advance(1);
                                var proof = read.prove(poll, VisitorCapability.POLL_VOTE);
                                assertThat(proof.candidate()).isTrue();
                                assertThat(proof.supportUntil()).isEqualTo(until);
                                read.recheck(poll, VisitorCapability.POLL_VOTE, proof);

                                clock.advance(1);
                                assertCode(
                                        () ->
                                                read.recheck(
                                                        poll, VisitorCapability.POLL_VOTE, proof),
                                        ApiErrorCode.STATE_CONFLICT);
                            }
                        });
    }

    @Test
    void pendingProofRejectsAChangedOwnerEvenWhenTheGrantStillApplies() {
        admit(poll, true);
        grant("poll.read", poll, null);
        new org.springframework.transaction.support.TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            assertThat(entry.shareGate()).isTrue();
                            try (var read =
                                    service.pollRead(
                                            principal,
                                            List.of(
                                                    new VisitorAssignmentService.PollScope(
                                                            poll, null, null)))) {
                                var proof = read.prove(poll, VisitorCapability.POLL_READ);
                                assertThat(proof.candidate()).isTrue();
                                // Still admitted, but the owning presentation changed.
                                admit(poll, true);
                                assertCode(
                                        () ->
                                                read.recheck(
                                                        poll, VisitorCapability.POLL_READ, proof),
                                        ApiErrorCode.STATE_CONFLICT);
                                status.setRollbackOnly();
                            }
                        });
    }

    @Test
    void extendShortenRevokeAndTerminalNonrevivalUseCurrentRevision() {
        var row = grant("server.access.qualify", server, clock.instant().plusSeconds(200));
        // Promotion preserves the handle but leaves the visitor pending until member QQ is
        // supplied.
        entry.promote(principal);
        assertCode(
                () ->
                        service.changeExpiry(
                                admin,
                                row.id(),
                                null,
                                "indefinite",
                                true,
                                revision(),
                                "pending-extend"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(
                        service.changeExpiry(
                                        admin,
                                        row.id(),
                                        clock.instant().plusSeconds(100),
                                        "shorter",
                                        true,
                                        revision(),
                                        "pending-shorten")
                                .expiresAt())
                .isEqualTo(clock.instant().plusSeconds(100));
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        assertThat(
                        service.changeExpiry(
                                        admin,
                                        row.id(),
                                        null,
                                        "indefinite",
                                        true,
                                        revision(),
                                        "extend")
                                .expiresAt())
                .isNull();
        service.changeExpiry(
                admin,
                row.id(),
                clock.instant().plusSeconds(10),
                "shorter",
                true,
                revision(),
                "shorten");
        clock.advance(10);
        assertCode(
                () -> use(ScopeType.SERVER, server, "server.access.qualify"),
                ApiErrorCode.ACCESS_DENIED);
        assertCode(
                () ->
                        service.changeExpiry(
                                admin, row.id(), null, "expired", true, revision(), "expired"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(service.reconcileExpiredBatch(1)).isOne();
        assertThat(mapper.find(row.id()).state()).isEqualTo("EXPIRED");
        var fresh = grant("server.access.qualify", server, null);
        var ended = service.revoke(admin, fresh.id(), "end", true, revision(), "end");
        assertThat(
                        service.revoke(admin, fresh.id(), "repeat", true, revision(), "repeat")
                                .revision())
                .isEqualTo(ended.revision());
        assertCode(
                () ->
                        service.changeExpiry(
                                admin, fresh.id(), null, "revive", true, revision(), "revive"),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void overlappingSupportEndsOnlyLastAndNewGrantFirstReconcilesExpiredEntitlement() {
        grant("server.access.qualify", server, clock.instant().plusSeconds(10));
        var second = grant("server.access.qualify", server, null);
        entitlement(true);
        clock.advance(10);
        service.reconcileExpiredBatch(1);
        assertThat(entitled()).isTrue();
        service.revoke(admin, second.id(), "last support", true, revision(), "revoke");
        assertThat(entitled()).isFalse();
        var expiring = grant("server.access.qualify", server, clock.instant().plusSeconds(10));
        entitlement(true);
        clock.advance(10);
        grant("server.access.qualify", server, null);
        assertThat(mapper.find(expiring.id()).state()).isEqualTo("EXPIRED");
        assertThat(entitled()).isFalse();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE actor_kind='SYSTEM' AND actor_subject IS NULL AND action='VISITOR_ASSIGNMENT_EXPIRED'")
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
    }

    @Test
    void ownerHookOrRequiredNotificationFailureRollsBackAssignmentGateAndAudit() {
        var row = grant("server.access.qualify", server, null);
        String previous = revision();
        failHook = true;
        assertThatThrownBy(
                        () -> service.revoke(admin, row.id(), "hook fail", true, previous, "hook"))
                .isInstanceOf(ApiException.class);
        assertThat(mapper.find(row.id()).state()).isEqualTo("ACTIVE");
        assertThat(revision()).isEqualTo(previous);
        failHook = false;
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_visitor_notice CHECK(kind<>'VISITOR_ASSIGNMENT_CHANGED') NOT VALID")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    service.changeExpiry(
                                            admin,
                                            row.id(),
                                            clock.instant().plusSeconds(100),
                                            "notice fail",
                                            true,
                                            previous,
                                            "notice"))
                    .isInstanceOf(ApiException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_visitor_notice")
                    .update();
        }
        assertThat(mapper.find(row.id()).expiresAt()).isNull();
        assertThat(revision()).isEqualTo(previous);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.visitor_assignment_changes").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void authorityPasswordTargetAccountAndSuspensionGateEveryOperation() {
        assertCode(
                () ->
                        service.create(
                                visitor,
                                principal,
                                "server.content.read",
                                server,
                                null,
                                "forged",
                                true,
                                revision(),
                                "forged"),
                ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication WHERE login_id=:id")
                .param("id", admin.login().loginId())
                .update();
        assertCode(
                () -> grant("server.content.read", server, null),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        reasons.put(visitor.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        assertCode(() -> grant("server.content.read", server, null), ApiErrorCode.STATE_CONFLICT);
        access =
                new SsoAccessObservationService(
                        s ->
                                new SsoAccessState(
                                        "visitor-epoch",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        100,
                                        clock.instant()),
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        service = build();
        assertThat(sessions.isActive(visitor.login())).isFalse();
        var newLogin =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        visitor.issuer(),
                        visitor.subject(),
                        "restored-sid",
                        clock.instant().plusSeconds(7200),
                        clock.instant().plusSeconds(14400),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "new-access",
                                        clock.instant(),
                                        clock.instant().plusSeconds(7200)),
                                null,
                                Set.of()));
        visitor = new EntryActor(visitor.issuer(), visitor.subject(), newLogin);
        grant("server.content.read", server, null);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", principal)
                .update();
        assertCode(() -> service.own(visitor), ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        assertCode(
                () -> use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"),
                ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    @Test
    void expiryAfterDomainWorkAndOwnerStateChangeRollBackTheOwningOperation() {
        grant("server.access.qualify", server, clock.instant().plusSeconds(1));
        assertCode(
                () ->
                        service.withVisitorAccess(
                                visitor,
                                ScopeType.SERVER,
                                server,
                                "server.access.qualify",
                                () -> {
                                    entitlement(true);
                                    clock.advance(1);
                                    return "late";
                                }),
                ApiErrorCode.ACCESS_DENIED);
        assertThat(entitled()).isFalse();
        admit(announcement, true);
        grant("server.content.read", server, null);
        assertCode(
                () ->
                        service.withVisitorAccess(
                                visitor,
                                ScopeType.ANNOUNCEMENT,
                                announcement,
                                "server.content.read",
                                () -> {
                                    admit(announcement, false);
                                    return "changed";
                                }),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"))
                .isEqualTo("used");
    }

    @Test
    void concurrentAndStaleManagementCommitOnlyOneRevision() throws Exception {
        String expected = revision();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Boolean> create =
                    () -> {
                        start.await();
                        try {
                            service.create(
                                    admin,
                                    principal,
                                    "server.content.read",
                                    server,
                                    null,
                                    "concurrent",
                                    true,
                                    expected,
                                    "race");
                            return true;
                        } catch (ApiException conflict) {
                            return false;
                        }
                    };
            var a = executor.submit(create);
            var b = executor.submit(create);
            start.countDown();
            assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(mapper.list(principal)).hasSize(1);
        assertCode(
                () ->
                        service.create(
                                admin,
                                principal,
                                "server.content.read",
                                server,
                                null,
                                "stale",
                                true,
                                expected,
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
    }

    @Test
    void unenteredUnknownAndMissingOwnerNeverReturnSyntheticGrants() {
        assertCode(() -> service.target(admin, UUID.randomUUID()), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(() -> service.own(loginOnly()), ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("INSERT INTO laslog.visitor_resource_domains VALUES('WORK')").update();
        assertThatThrownBy(() -> service.catalog(admin)).isInstanceOf(ApiException.class);
        assertThat(mapper.list(principal)).isEmpty();
    }

    @Test
    void exactExpiryAfterRealGateWaitCannotCreateGrant() throws Exception {
        Instant expires = clock.instant().plusSeconds(1);
        String expected = revision();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var future =
                        executor.submit(
                                () ->
                                        service.create(
                                                admin,
                                                principal,
                                                "server.content.read",
                                                server,
                                                expires,
                                                "lock wait",
                                                true,
                                                expected,
                                                "lock"));
                org.awaitility.Awaitility.await()
                        .atMost(Duration.ofSeconds(5))
                        .until(
                                () ->
                                        jdbc.sql(
                                                        "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_authority_gate%')")
                                                .query(Boolean.class)
                                                .single());
                clock.advance(1);
                connection.commit();
                assertThatThrownBy(() -> future.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        }
        assertThat(mapper.list(principal)).isEmpty();
    }

    @Test
    void actualV15UpgradeAddsNoGrantOrDomainAndPreservesHumanAudit() throws Exception {
        String database = "visitor_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("15")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID subject = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_audit_events(event_id,actor_issuer,actor_subject,action,outcome,reason,request_id,occurred_at,retain_until) VALUES(:event,'https://auth.example',:subject,'FIXTURE','SUCCEEDED','FIXTURE','fixture',now(),now()+interval '2 years')")
                    .param("event", UUID.randomUUID())
                    .param("subject", subject)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("16")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.visitor_resource_domains")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.visitor_access_assignments")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT actor_subject FROM laslog.platform_audit_events WHERE actor_kind='HUMAN'")
                                    .query(UUID.class)
                                    .single())
                    .isEqualTo(subject);
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private VisitorAssignmentService build() {
        return new VisitorAssignmentService(
                mapper,
                executions,
                entry,
                governance,
                new VisitorResourceRegistry(
                        mapper,
                        List.of(
                                owner(ScopeType.SERVER),
                                owner(ScopeType.POLL),
                                owner(ScopeType.ANNOUNCEMENT),
                                new org.las.log.project.ProjectVisitorResourceOwner(
                                        projectMemberships,
                                        new org.las.log.time.TimeAuthority(
                                                clock, () -> clock.nanos)))),
                access,
                sessions,
                passwords,
                clock,
                "https://auth.example",
                transactions);
    }

    @Test
    void independentAssignmentSurvivesMemberDemotionButNeverCreatesMembershipOrAdmin() {
        entry.promote(principal);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        var row = grant("server.content.read", server, null);
        var adminService =
                new org.las.log.platform.governance.PlatformAdministratorService(
                        governance,
                        executions,
                        entry,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions,
                        new org.las.log.platform.governance.PlatformResponsibilityRegistry(
                                governance,
                                List.of(
                                        new org.las.log.project.ProjectResponsibilityParticipant(
                                                projectAccounts))));
        var preview = adminService.accessImpact(admin, principal, "DEMOTE");
        adminService.changeAccess(
                admin,
                principal,
                "DEMOTE",
                "member removal",
                true,
                preview.revision(),
                preview.impactDigest(),
                "demote");
        assertThat(entry.profile(principal).member()).isFalse();
        assertThat(mapper.find(row.id()).state()).isEqualTo("ACTIVE");
        admit(announcement, true);
        assertThat(use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"))
                .isEqualTo("used");
        assertThat(entry.activeAdministrator(principal)).isFalse();
    }

    @Test
    void expiryBatchIsFiniteAndOwnerFailureCannotReportExpiryOrAllowARevival() {
        for (int i = 0; i < 3; i++)
            grant("server.access.qualify", server, clock.instant().plusSeconds(10));
        entitlement(true);
        clock.advance(10);
        failHook = true;
        assertThatThrownBy(() -> service.reconcileExpiredBatch(1))
                .isInstanceOf(IllegalStateException.class);
        assertThat(mapper.list(principal))
                .allSatisfy(row -> assertThat(row.state()).isEqualTo("ACTIVE"));
        assertThat(entitled()).isTrue();
        assertThatThrownBy(() -> grant("server.access.qualify", server, null))
                .isInstanceOf(ApiException.class);
        assertThat(mapper.list(principal)).hasSize(3);
        failHook = false;
        assertThat(service.reconcileExpiredBatch(1)).isOne();
        assertThat(
                        mapper.list(principal).stream()
                                .filter(row -> row.state().equals("EXPIRED"))
                                .count())
                .isOne();
        assertThat(service.reconcileExpiredBatch(1)).isOne();
        assertThat(service.reconcileExpiredBatch(1)).isOne();
        assertThat(service.reconcileExpiredBatch(1)).isZero();
        assertThat(entitled()).isFalse();
    }

    private VisitorAssignment grant(String key, UUID scope, Instant expires) {
        return service.create(
                admin,
                principal,
                key,
                scope,
                expires,
                "fixture grant reason",
                true,
                revision(),
                "grant");
    }

    @Test
    void scopedInvitationInspectDoesNotEnterAndFirstRedemptionCreatesVisitorBeforeAnyLinkedGrant() {
        var issued =
                scoped(
                        2,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read", server, null),
                                new org.las.log.platform.entry.InvitationGrant(
                                        "poll.read", poll, clock.instant().plusSeconds(3600))));
        var person = loginOnly();
        long before =
                jdbc.sql("SELECT count(*) FROM laslog.platform_profiles")
                        .query(Long.class)
                        .single();
        var view = invitations.inspect(person, issued.token(), "inspect");
        assertThat(view.grants()).hasSize(2);
        assertThat(view.kind()).isEqualTo("SCOPED_VISITOR");
        assertThat(entry.findPrincipal(person.issuer(), person.subject())).isNull();
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isZero();
        var receipt = invitations.redeem(person, issued.token(), true, "redeem");
        assertThat(receipt.relationship()).isEqualTo("VISITOR");
        assertThat(receipt.repeated()).isFalse();
        assertThat(receipt.deferredState()).isEqualTo("PENDING");
        UUID id = entry.findPrincipal(person.issuer(), person.subject()).id();
        assertThat(mapper.list(id)).isEmpty();
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        invitations.activateDeferred(person, id, "ready-wake");
        assertThat(invitations.ownBundle(person, issued.invitationId(), "own").state())
                .isEqualTo("APPLIED");
        assertThat(mapper.list(id)).hasSize(2);
        assertThat(entry.activeAdministrator(id)).isFalse();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.platform_profiles")
                                .query(Long.class)
                                .single())
                .isEqualTo(before + 1);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.invitation_assignment_sources WHERE invitation_id=:id AND principal_id=:person")
                                .param("id", issued.invitationId())
                                .param("person", id)
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
        assertThatThrownBy(
                        () ->
                                service.withVisitorAccess(
                                        person, ScopeType.POLL, poll, "poll.read", () -> "read"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void
            sharedSnapshotCreatesIndependentRecipientsAndRepeatNeverRenewsRevokedOrExpiredAssignments() {
        var issued =
                scoped(
                        2,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read",
                                        server,
                                        clock.instant().plusSeconds(10))));
        var one = invitations.redeem(visitor, issued.token(), true, "first");
        UUID first = mapper.list(principal).getFirst().id();
        var other = actor(false, false);
        UUID otherId = entry.findPrincipal(other.issuer(), other.subject()).id();
        org.las.log.test.PeopleFixtures.ready(jdbc, otherId);
        invitations.redeem(other, issued.token(), true, "other");
        assertThat(mapper.list(otherId).getFirst().id()).isNotEqualTo(first);
        service.revoke(admin, first, "after acceptance", true, revision(), "revoke");
        clock.advance(10);
        assertThat(invitations.redeem(visitor, issued.token(), true, "repeat").redeemedAt())
                .isEqualTo(one.redeemedAt());
        assertThat(mapper.find(first).state()).isEqualTo("REVOKED");
        assertThat(invitations.redeem(other, issued.token(), true, "repeat-other").repeated())
                .isTrue();
        assertThat(service.own(other).getFirst().state()).isEqualTo("EXPIRED");
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isEqualTo(2);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.invitation_assignment_sources")
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
    }

    @Test
    void snapshotAddsOnlyIndependentSupportAndPreservesExistingMemberRelationshipAndLongerGrant() {
        entry.promote(principal);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        var original = grant("server.content.read", server, null);
        var issued =
                scoped(
                        1,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read",
                                        server,
                                        clock.instant().plusSeconds(10))));
        var accepted = invitations.redeem(visitor, issued.token(), true, "member-accept");
        assertThat(accepted.relationship()).isEqualTo("MEMBER");
        assertThat(mapper.list(principal)).hasSize(2);
        assertThat(mapper.find(original.id()).expiresAt()).isNull();
        assertThat(entry.profile(principal).member()).isTrue();
        clock.advance(10);
        admit(announcement, true);
        assertThat(use(ScopeType.ANNOUNCEMENT, announcement, "server.content.read"))
                .isEqualTo("used");
    }

    @Test
    void linkRevocationDoesNotRemoveCommittedSourceGrantsOrPreventHistoricalReceipt() {
        var issued =
                scoped(
                        2,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read", server, null)));
        invitations.redeem(visitor, issued.token(), true, "accept");
        invitations.revoke(admin, issued.invitationId(), "revoke-link");
        assertThat(mapper.list(principal).getFirst().state()).isEqualTo("ACTIVE");
        assertThat(invitations.redeem(visitor, issued.token(), true, "receipt").repeated())
                .isTrue();
        var newcomer = loginOnly();
        assertCode(
                () -> invitations.redeem(newcomer, issued.token(), true, "blocked"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        assertThat(entry.findPrincipal(newcomer.issuer(), newcomer.subject())).isNull();
    }

    @Test
    void expiredGrantOrChangedResourceMakesWholeFirstRedemptionFailWithoutCapacityOrEntry() {
        var issued =
                scoped(
                        2,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read",
                                        server,
                                        clock.instant().plusSeconds(10))));
        clock.advance(10);
        var person = loginOnly();
        assertCode(
                () -> invitations.redeem(person, issued.token(), true, "expired-grant"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        assertThat(entry.findPrincipal(person.issuer(), person.subject())).isNull();
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isZero();
        var current =
                scoped(
                        2,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "poll.read", poll, null)));
        jdbc.sql("UPDATE laslog.fixture_visitor_resources SET active=false WHERE id=:id")
                .param("id", poll)
                .update();
        assertCode(
                () -> invitations.redeem(person, current.token(), true, "closed-resource"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        assertThat(entry.findPrincipal(person.issuer(), person.subject())).isNull();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.invitation_assignment_sources")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void
            ownerFailureSourceFailureAndAuditOutboxFailureRollBackReadyRecipientGrantsReceiptAndCapacity() {
        var issued =
                scoped(
                        2,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read", server, null)));
        var person = actor(false, false);
        UUID owner = entry.findPrincipal(person.issuer(), person.subject()).id();
        org.las.log.test.PeopleFixtures.ready(jdbc, owner);
        failHook = true;
        assertThatThrownBy(() -> invitations.redeem(person, issued.token(), true, "hook-fail"))
                .isInstanceOf(ApiException.class);
        failHook = false;
        assertThat(entry.findPrincipal(person.issuer(), person.subject()).id()).isEqualTo(owner);
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isZero();
        jdbc.sql(
                        "ALTER TABLE laslog.invitation_assignment_sources ADD CONSTRAINT fixture_reject_source CHECK(position<0) NOT VALID")
                .update();
        try {
            assertThatThrownBy(
                            () -> invitations.redeem(person, issued.token(), true, "source-fail"))
                    .isInstanceOf(ApiException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.invitation_assignment_sources DROP CONSTRAINT fixture_reject_source")
                    .update();
        }
        assertThat(entry.findPrincipal(person.issuer(), person.subject()).id()).isEqualTo(owner);
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isZero();
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_scoped_redeem CHECK(kind<>'INVITATION_REDEEMED') NOT VALID")
                .update();
        try {
            assertThatThrownBy(
                            () -> invitations.redeem(person, issued.token(), true, "outbox-fail"))
                    .isInstanceOf(ApiException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_scoped_redeem")
                    .update();
        }
        assertThat(entry.findPrincipal(person.issuer(), person.subject()).id()).isEqualTo(owner);
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isZero();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.visitor_access_assignments")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.invitation_redemptions")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(invitations.redeem(person, issued.token(), true, "explicit-retry").repeated())
                .isFalse();
    }

    @Test
    void issuerAcceptingOwnScopedLinkReceivesOneRedemptionNotificationAndNoDuplicateGrant() {
        var issued =
                scoped(
                        2,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "poll.read", poll, null)));
        UUID issuer = entry.findPrincipal(admin.issuer(), admin.subject()).id();
        assertThat(invitations.redeem(admin, issued.token(), true, "self-accept").relationship())
                .isEqualTo("MEMBER");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind='INVITATION_REDEEMED' AND recipient_id=:id")
                                .param("id", issuer)
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(mapper.list(issuer)).hasSize(1);
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isOne();
        assertThat(invitations.redeem(admin, issued.token(), true, "self-repeat").repeated())
                .isTrue();
        assertThat(mapper.list(issuer)).hasSize(1);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind='INVITATION_REDEEMED'")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void silentlySkippedRequiredNotificationRollsBackEveryScopedRedemptionFact() {
        var issued =
                scoped(
                        1,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "poll.read", poll, null)));
        var person = loginOnly();
        String before = revision();
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_invitation_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_invitation_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='INVITATION_REDEEMED') EXECUTE FUNCTION laslog.fixture_skip_invitation_notice()")
                .update();
        try {
            assertCode(
                    () -> invitations.redeem(person, issued.token(), true, "skipped-notice"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_invitation_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_invitation_notice()").update();
        }
        assertThat(entry.findPrincipal(person.issuer(), person.subject())).isNull();
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isZero();
        assertThat(revision()).isEqualTo(before);
        for (String table :
                List.of(
                        "invitation_redemptions",
                        "visitor_access_assignments",
                        "invitation_assignment_sources",
                        "visitor_assignment_changes",
                        "platform_notification_outbox"))
            assertThat(jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single())
                    .isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='INVITATION_REDEEM' AND outcome='SUCCEEDED'")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(invitations.redeem(person, issued.token(), true, "explicit-retry").repeated())
                .isFalse();
    }

    @Test
    void grantDeadlineCrossedDuringFinalNotificationWorkRollsBackWholeRedemption()
            throws Exception {
        var issued =
                scoped(
                        1,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "poll.read", poll, clock.instant().plusSeconds(1))));
        var person = loginOnly();
        String before = revision();
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_invitation_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170013); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_invitation_notice AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='INVITATION_REDEEMED') EXECUTE FUNCTION laslog.fixture_wait_invitation_notice()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170013)");
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var command =
                        executor.submit(
                                () ->
                                        invitations.redeem(
                                                person,
                                                issued.token(),
                                                true,
                                                "final-notice-deadline"));
                try {
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND wait_event='advisory' AND query LIKE '%INSERT INTO laslog.platform_notification_outbox%')")
                                                    .query(Boolean.class)
                                                    .single());
                    clock.advance(1);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class)
                        .satisfies(
                                failure ->
                                        assertThat(((ApiException) failure.getCause()).code())
                                                .isEqualTo(ApiErrorCode.INVITATION_UNAVAILABLE));
            }
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_wait_invitation_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_invitation_notice()").update();
        }
        assertThat(entry.findPrincipal(person.issuer(), person.subject())).isNull();
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isZero();
        assertThat(revision()).isEqualTo(before);
        for (String table :
                List.of(
                        "invitation_redemptions",
                        "visitor_access_assignments",
                        "invitation_assignment_sources",
                        "visitor_assignment_changes",
                        "platform_notification_outbox"))
            assertThat(jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single())
                    .isZero();
    }

    @Test
    void concurrentFinalPlaceCommitsOnePrincipalAndOneCompleteGrantSource() throws Exception {
        var issued =
                scoped(
                        1,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read", server, null)));
        var first = loginOnly();
        var second = loginOnly();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    invitations.redeem(first, issued.token(), true, "first");
                                    return true;
                                } catch (ApiException denied) {
                                    return false;
                                }
                            });
            var b =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    invitations.redeem(second, issued.token(), true, "second");
                                    return true;
                                } catch (ApiException denied) {
                                    return false;
                                }
                            });
            start.countDown();
            assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(entry.invitation(issued.invitationId()).redeemed()).isOne();
        var winners =
                List.of(first, second).stream()
                        .filter(
                                actor ->
                                        entry.findPrincipal(actor.issuer(), actor.subject())
                                                != null)
                        .toList();
        assertThat(winners).hasSize(1);
        var winner = winners.getFirst();
        UUID id = entry.findPrincipal(winner.issuer(), winner.subject()).id();
        assertThat(invitations.ownBundle(winner, issued.invitationId(), "before-ready").state())
                .isEqualTo("PENDING");
        assertThat(mapper.list(id)).isEmpty();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.invitation_assignment_sources")
                                .query(Long.class)
                                .single())
                .isZero();
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        invitations.activateDeferred(winner, id, "ready-wake");
        invitations.activateDeferred(winner, id, "repeat-wake");
        assertThat(invitations.ownBundle(winner, issued.invitationId(), "after-ready").state())
                .isEqualTo("APPLIED");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.invitation_assignment_sources WHERE invitation_id=:invitation AND principal_id=:id")
                                .param("invitation", issued.invitationId())
                                .param("id", id)
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.visitor_access_assignments")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void scopedFingerprintIsCanonicalAndReplaysNeverReturnSecretOrAcceptConflictingSnapshot() {
        var a = new org.las.log.platform.entry.InvitationGrant("server.content.read", server, null);
        var b = new org.las.log.platform.entry.InvitationGrant("poll.read", poll, null);
        var first =
                invitations.issue(
                        admin,
                        new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                                "SCOPED_VISITOR", null, 2, 7, List.of(a, b)),
                        "canonical-scoped-key",
                        "first");
        var repeat =
                invitations.issue(
                        admin,
                        new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                                "SCOPED_VISITOR", null, 2, 7, List.of(b, a)),
                        "canonical-scoped-key",
                        "repeat");
        assertThat(repeat.invitationId()).isEqualTo(first.invitationId());
        assertThat(repeat.token()).isNull();
        assertThat(repeat.repeated()).isTrue();
        assertCode(
                () ->
                        invitations.issue(
                                admin,
                                new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                                        "SCOPED_VISITOR", null, 2, 7, List.of(a)),
                                "canonical-scoped-key",
                                "conflict"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(invitationGrantMapper.snapshots(first.invitationId())).hasSize(2);
        assertThat(first.toString()).doesNotContain(first.token());
    }

    @Test
    void invalidSnapshotNoRecentPasswordAndMemberAttachmentDoNotCreateInvitation() {
        var grant =
                new org.las.log.platform.entry.InvitationGrant("server.content.read", server, null);
        assertCode(() -> scoped(1, List.of(grant, grant)), ApiErrorCode.INVALID_REQUEST);
        assertCode(() -> scoped(1, List.of()), ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () ->
                        invitations.issue(
                                admin,
                                new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                                        "MEMBER_INVITATION", null, 1, 7, List.of(grant)),
                                UUID.randomUUID().toString(),
                                "member-attach"),
                ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () ->
                        scoped(
                                1,
                                List.of(
                                        new org.las.log.platform.entry.InvitationGrant(
                                                "platform.administrator.manage", server, null))),
                ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () ->
                        scoped(
                                1,
                                List.of(
                                        new org.las.log.platform.entry.InvitationGrant(
                                                "work.read", UUID.randomUUID(), null))),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication WHERE login_id=:id")
                .param("id", admin.login().loginId())
                .update();
        assertCode(() -> scoped(1, List.of(grant)), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.onboarding_invitations")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void sealedSnapshotsCannotBeReopenedAppendedEditedOrChangeInvitationConfiguration() {
        var issued =
                scoped(
                        2,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read", server, null)));
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.onboarding_invitations SET grant_snapshot_sealed=false WHERE invitation_id=:id")
                                        .param("id", issued.invitationId())
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.onboarding_invitations SET max_redemptions=3 WHERE invitation_id=:id")
                                        .param("id", issued.invitationId())
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.invitation_grant_snapshots SET expires_at=now()+interval '1 day' WHERE invitation_id=:id")
                                        .param("id", issued.invitationId())
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                invitationGrantMapper.snapshot(
                                        new org.las.log.platform.entry.infrastructure
                                                .InvitationGrantMapper.Snapshot(
                                                issued.invitationId(),
                                                1,
                                                "poll.read",
                                                "POLL",
                                                poll,
                                                null)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        invitations.redeem(visitor, issued.token(), true, "accept");
        assertThatThrownBy(
                        () -> jdbc.sql("DELETE FROM laslog.invitation_assignment_sources").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void deadlineOrSsoEvidenceCrossedDuringScopedGrantWorkRollsBackWholeRedemption() {
        var finite =
                scoped(
                        1,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read",
                                        server,
                                        clock.instant().plusSeconds(1))));
        var first = actor(false, false);
        UUID firstId = entry.findPrincipal(first.issuer(), first.subject()).id();
        org.las.log.test.PeopleFixtures.ready(jdbc, firstId);
        advanceHook = 1;
        assertThatThrownBy(() -> invitations.redeem(first, finite.token(), true, "deadline-work"))
                .isInstanceOf(ApiException.class);
        assertThat(entry.findPrincipal(first.issuer(), first.subject()).id()).isEqualTo(firstId);
        assertThat(entry.invitation(finite.invitationId()).redeemed()).isZero();
        advanceHook = 0;
        var unlimited =
                scoped(
                        1,
                        List.of(
                                new org.las.log.platform.entry.InvitationGrant(
                                        "server.content.read", server, null)));
        var second = actor(false, false);
        UUID secondId = entry.findPrincipal(second.issuer(), second.subject()).id();
        org.las.log.test.PeopleFixtures.ready(jdbc, secondId);
        advanceHook = 61;
        assertThatThrownBy(() -> invitations.redeem(second, unlimited.token(), true, "sso-work"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(entry.findPrincipal(second.issuer(), second.subject()).id()).isEqualTo(secondId);
        assertThat(entry.invitation(unlimited.invitationId()).redeemed()).isZero();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.invitation_assignment_sources")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void actualV16UpgradeAddsNoSnapshotOrAssignmentSourceAndPreservesBasicInvitation() {
        String database = "scoped_invite_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try {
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
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("16")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID id = UUID.randomUUID();
            UUID link = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:subject,false)")
                    .param("id", id)
                    .param("subject", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", id)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.onboarding_invitations(invitation_id,issuer_principal_id,kind,max_redemptions,created_at,expires_at,key_id,token_digest) VALUES(:link,:id,'BASIC_VISITOR',2,now(),now()+interval '7 days','fixture',repeat('a',64))")
                    .param("link", link)
                    .param("id", id)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT kind FROM laslog.onboarding_invitations")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("BASIC_VISITOR");
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.invitation_grant_snapshots")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.invitation_assignment_sources")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement()
                        .execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
            } catch (Exception cleanup) {
                throw new AssertionError(cleanup);
            }
        }
    }

    private org.las.log.platform.entry.PlatformEntryService.Issued scoped(
            int capacity, List<org.las.log.platform.entry.InvitationGrant> grants) {
        return invitations.issue(
                admin,
                new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                        "SCOPED_VISITOR", null, capacity, 7, grants),
                UUID.randomUUID().toString(),
                "scoped-issue");
    }

    @Test
    void sharedCatalogAndSelfExplanationCreateNoAuthorityAndExposeNoPrivateProfileText() {
        var catalog = explanations.catalog(visitor);
        assertThat(
                        catalog.capabilities().stream()
                                .filter(c -> c.path().equals("MEMBERSHIP_PENDING")))
                .allSatisfy(c -> assertThat(c.ownerAvailable()).isFalse());
        jdbc.sql(
                        "UPDATE laslog.platform_profiles SET display_name='private-name',bio='private-biography',profile_updated_at=now() WHERE principal_id=:id")
                .param("id", principal)
                .update();
        var result = explanations.own(visitor, request("profile.self.read", "SELF", null), "own");
        assertThat(result.decision()).isEqualTo("CANDIDATE");
        assertThat(result.sources()).containsExactly("BASELINE");
        assertThat(result.scopeId()).isEqualTo(principal);
        assertThat(result.toString())
                .doesNotContain("private-name", "private-biography", visitor.subject().toString());
        assertThat(entry.activeAdministrator(principal)).isFalse();
        assertThat(mapper.list(principal)).isEmpty();
        assertCode(() -> explanations.catalog(loginOnly()), ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void sharedPlatformExplanationRequiresRealMemberAdministratorAndScopeOwnership() {
        assertThat(
                        explanations
                                .own(
                                        visitor,
                                        request("platform.invitation.manage", "PLATFORM", null),
                                        "visitor")
                                .decision())
                .isEqualTo("DENIED");
        var result =
                explanations.own(
                        admin, request("platform.invitation.manage", "PLATFORM", null), "admin");
        assertThat(result.sources()).containsExactly("SYSTEM_ROLE");
        assertThat(result.remainingChecks())
                .contains("OPERATION_SPECIFIC_PASSWORD", "CONFIRMATION_VERSION_AUDIT");
        assertThat(
                        explanations
                                .own(
                                        visitor,
                                        request("profile.self.update", "SELF", UUID.randomUUID()),
                                        "foreign")
                                .reason())
                .isEqualTo("OWNER_MISMATCH");
        assertThat(
                        explanations
                                .own(admin, request("project.create", "PLATFORM", null), "planned")
                                .decision())
                .isEqualTo("UNAVAILABLE");
        assertCode(
                () ->
                        explanations.own(
                                visitor, request("role.superuser", "PLATFORM", null), "unknown"),
                ApiErrorCode.INVALID_REQUEST);
    }

    @Test
    void otherPrincipalExplanationReauthorizesCallerAndNeverUsesTargetsBrowser() {
        assertCode(
                () ->
                        explanations.other(
                                visitor,
                                principal,
                                request("profile.self.read", "SELF", null),
                                "forged"),
                ApiErrorCode.ACCESS_DENIED);
        var result =
                explanations.other(
                        admin, principal, request("profile.self.read", "SELF", null), "other");
        assertThat(result.sources()).containsExactly("BASELINE");
        assertThat(result.scopeId()).isEqualTo(principal);
        assertThat(
                        jdbc.sql(
                                        "SELECT retain_until-occurred_at=interval '90 days' FROM laslog.platform_audit_events WHERE action='AUTHORIZATION_EXPLAIN_OTHER' AND outcome='SUCCEEDED'")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertCode(
                () ->
                        explanations.other(
                                admin,
                                UUID.randomUUID(),
                                request("profile.self.read", "SELF", null),
                                "missing"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void targetRestrictionProducesNoCandidateAndDoesNotEndInspectorsLogin() {
        reasons.put(visitor.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        var result =
                explanations.other(
                        admin,
                        principal,
                        request("profile.self.read", "SELF", null),
                        "frozen-target");
        assertThat(result.decision()).isEqualTo("DENIED");
        assertThat(result.reason()).isEqualTo("SUBJECT_RESTRICTED");
        assertThat(result.sources()).isEmpty();
        assertThat(sessions.isActive(admin.login())).isTrue();
    }

    @Test
    void missingClosedAndUnmatchedResourcesHaveIdenticalSafeRefusal() {
        var one = explanations.own(visitor, request("poll.read", "POLL", poll), "closed");
        var unknown =
                explanations.own(
                        visitor, request("poll.read", "POLL", UUID.randomUUID()), "unknown");
        assertThat(one).isEqualTo(unknown);
        assertThat(one.reason()).isEqualTo("RESOURCE_ACCESS_NOT_ESTABLISHED");
        assertThat(one.scopeId()).isNull();
        assertThat(one.dependencies())
                .allSatisfy(dep -> assertThat(dep.kind()).isIn("PLATFORM", "PROFILE"));
        grant("poll.read", poll, null);
        var withGrant =
                explanations.own(visitor, request("poll.read", "POLL", poll), "not-admitted");
        assertThat(withGrant.reason()).isEqualTo(one.reason());
        assertThat(withGrant.sources()).isEmpty();
        assertThat(withGrant.scopeId()).isNull();
    }

    @Test
    void realChildDerivesScopeAndNoClientScopeOrArbitraryUuidCanOverrideIt() {
        var row = grant("server.content.read", server, null);
        admit(announcement, true);
        var result =
                explanations.own(
                        visitor,
                        request("server.content.read", "ANNOUNCEMENT", announcement),
                        "child");
        assertThat(result.scopeType()).isEqualTo("SERVER");
        assertThat(result.scopeId()).isEqualTo(server);
        assertThat(result.sources()).containsExactly("VISITOR_ASSIGNMENT");
        var other = resource(ScopeType.SERVER, null);
        var child = resource(ScopeType.ANNOUNCEMENT, other);
        admit(child, true);
        assertThat(
                        explanations
                                .own(
                                        visitor,
                                        request("server.content.read", "ANNOUNCEMENT", child),
                                        "wrong-parent")
                                .decision())
                .isEqualTo("DENIED");
        assertThat(mapper.find(row.id()).scopeId()).isEqualTo(server);
    }

    @Test
    void pollVoteExplanationRequiresReadAndIncludesBothResourceProofDependencies() {
        admit(poll, true);
        grant("poll.vote", poll, null);
        assertThat(
                        explanations
                                .own(visitor, request("poll.vote", "POLL", poll), "without-read")
                                .decision())
                .isEqualTo("DENIED");
        var readable = grant("poll.read", poll, null);
        var result = explanations.own(visitor, request("poll.vote", "POLL", poll), "both");
        assertThat(result.decision()).isEqualTo("CANDIDATE");
        assertThat(
                        result.dependencies().stream()
                                .map(org.las.log.authorization.AuthorizationDependency::kind))
                .contains("RESOURCE", "SCOPE", "SUPPORT_RESOURCE", "SUPPORT_SCOPE");
        service.revoke(admin, readable.id(), "read removed", true, revision(), "remove-read");
        assertThat(
                        explanations
                                .own(visitor, request("poll.vote", "POLL", poll), "after")
                                .decision())
                .isEqualTo("DENIED");
    }

    @Test
    void overlappingSupportUsesUnionDeadlineAndExpiryOrRevocationCannotReviveAuthority() {
        admit(poll, true);
        var first = grant("poll.read", poll, clock.instant().plusSeconds(10));
        var second = grant("poll.read", poll, clock.instant().plusSeconds(20));
        assertThat(
                        explanations
                                .own(visitor, request("poll.read", "POLL", poll), "overlap")
                                .recheckAt())
                .isEqualTo(clock.instant().plusSeconds(20));
        clock.advance(10);
        assertThat(
                        explanations
                                .own(visitor, request("poll.read", "POLL", poll), "remaining")
                                .decision())
                .isEqualTo("CANDIDATE");
        service.revoke(admin, second.id(), "last", true, revision(), "last");
        assertThat(
                        explanations
                                .own(visitor, request("poll.read", "POLL", poll), "ended")
                                .decision())
                .isEqualTo("DENIED");
        assertThat(mapper.find(first.id()).state()).isEqualTo("EXPIRED");
    }

    @Test
    void absentOwnerIsUnavailableAndQualificationNeverExplainsGameAdmission() {
        var missing =
                explanations.own(
                        visitor, request("work.read", "WORK", UUID.randomUUID()), "absent");
        assertThat(missing.decision()).isEqualTo("UNAVAILABLE");
        assertThat(missing.reason()).isEqualTo("RESOURCE_DOMAIN_UNAVAILABLE");
        grant("server.access.qualify", server, null);
        var result =
                explanations.own(
                        visitor, request("server.access.qualify", "SERVER", server), "qualify");
        assertThat(result.decision()).isEqualTo("CANDIDATE");
        assertThat(result.remainingChecks()).contains("WHITELIST_CONNECTION_CHECKS");
        assertThat(entitled()).isFalse();
    }

    @Test
    void platformReductionCompletesBeforeSubsequentExplanationCanSeeRemovedAuthority()
            throws Exception {
        access.current(admin.subject());
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var result =
                        executor.submit(
                                () ->
                                        explanations.own(
                                                admin,
                                                request(
                                                        "platform.invitation.manage",
                                                        "PLATFORM",
                                                        null),
                                                "after-reduction"));
                try {
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_authority_gate%')")
                                                    .query(Boolean.class)
                                                    .single());
                    try (var statement =
                            connection.prepareStatement(
                                    "UPDATE laslog.platform_administrators SET active=false WHERE principal_id=?")) {
                        statement.setObject(
                                1, entry.findPrincipal(admin.issuer(), admin.subject()).id());
                        statement.executeUpdate();
                    }
                } finally {
                    connection.commit();
                }
                assertThat(result.get(10, TimeUnit.SECONDS).decision()).isEqualTo("DENIED");
            }
        }
    }

    @Test
    void realProfileLockWaitCannotTurnExpiredSsoProofIntoCandidate() throws Exception {
        access.current(visitor.subject());
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            try (var statement =
                    connection.prepareStatement(
                            "SELECT principal_id FROM laslog.platform_profiles WHERE principal_id=? FOR UPDATE")) {
                statement.setObject(1, principal);
                statement.executeQuery();
            }
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var result =
                        executor.submit(
                                () ->
                                        explanations.own(
                                                visitor,
                                                request("profile.self.read", "SELF", null),
                                                "late-profile"));
                try {
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_profiles%FOR SHARE%')")
                                                    .query(Boolean.class)
                                                    .single());
                    clock.advance(61);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> result.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SsoStateUnavailableException.class);
            }
        }
    }

    @Test
    void otherExplanationAuditFailureRollsBackSuccessAndCannotReturnUnrecordedInspection() {
        jdbc.sql(
                        "ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT fixture_reject_explanation CHECK(action<>'AUTHORIZATION_EXPLAIN_OTHER' OR outcome<>'SUCCEEDED') NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            explanations.other(
                                    admin,
                                    principal,
                                    request("profile.self.read", "SELF", null),
                                    "audit-fail"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_audit_events DROP CONSTRAINT fixture_reject_explanation")
                    .update();
        }
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='AUTHORIZATION_EXPLAIN_OTHER' AND outcome='SUCCEEDED'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    private org.las.log.authorization.AuthorizationRequest request(
            String key, String type, UUID id) {
        return new org.las.log.authorization.AuthorizationRequest(key, type, id);
    }

    private String revision() {
        return jdbc.sql("SELECT revision FROM laslog.platform_authority_gate")
                .query(Long.class)
                .single()
                .toString();
    }

    private String use(ScopeType type, UUID resource, String key) {
        return service.withVisitorAccess(visitor, type, resource, key, () -> "used");
    }

    private boolean entitled() {
        return jdbc.sql("SELECT entitlement FROM laslog.fixture_visitor_resources WHERE id=:id")
                .param("id", server)
                .query(Boolean.class)
                .single();
    }

    private void entitlement(boolean value) {
        jdbc.sql("UPDATE laslog.fixture_visitor_resources SET entitlement=:value WHERE id=:id")
                .param("value", value)
                .param("id", server)
                .update();
    }

    private UUID resource(ScopeType type, UUID parent) {
        UUID id = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.fixture_visitor_resources VALUES(:id,:type,:scope,0,true,false,false)")
                .param("id", id)
                .param("type", type.name())
                .param("scope", parent == null ? id : parent)
                .update();
        return id;
    }

    private void admit(UUID id, boolean value) {
        jdbc.sql(
                        "UPDATE laslog.fixture_visitor_resources SET admitted=:value,revision=revision+1 WHERE id=:id")
                .param("value", value)
                .param("id", id)
                .update();
    }

    private VisitorResourceOwner owner(ScopeType type) {
        return new VisitorResourceOwner() {
            public ScopeType type() {
                return type;
            }

            public Scope assignmentScope(UUID id, VisitorCapability capability) {
                return jdbc.sql(
                                "SELECT id,revision,active FROM laslog.fixture_visitor_resources WHERE id=:id AND type=:type FOR SHARE")
                        .param("id", id)
                        .param("type", type.name())
                        .query(
                                (r, i) ->
                                        new Scope(
                                                type,
                                                r.getObject("id", UUID.class),
                                                Long.toString(r.getLong("revision")),
                                                r.getBoolean("active")))
                        .optional()
                        .orElse(null);
            }

            public Resource resolve(UUID id, VisitorCapability capability) {
                return jdbc.sql(
                                "SELECT * FROM laslog.fixture_visitor_resources WHERE id=:id AND type=:type FOR SHARE")
                        .param("id", id)
                        .param("type", type.name())
                        .query(
                                (r, i) -> {
                                    UUID scope =
                                            capability == VisitorCapability.SERVER_CONTENT_READ
                                                    ? r.getObject("scope_id", UUID.class)
                                                    : id;
                                    return new Resource(
                                            id,
                                            new Scope(capability.scopeType(), scope, "0", true),
                                            Long.toString(r.getLong("revision")),
                                            r.getBoolean("active"),
                                            r.getBoolean("admitted"));
                                })
                        .optional()
                        .orElse(null);
            }

            public void assignmentsChanged(
                    UUID target,
                    VisitorCapability capability,
                    Scope scope,
                    List<VisitorAssignment> effective) {
                assertThat(
                                org.springframework.transaction.support
                                        .TransactionSynchronizationManager
                                        .isActualTransactionActive())
                        .isTrue();
                if (capability == VisitorCapability.SERVER_ACCESS_QUALIFY && effective.isEmpty())
                    entitlement(false);
                if (failHook) throw new IllegalStateException("fixture owner failure");
                if (advanceHook > 0) clock.advance(advanceHook);
            }
        };
    }

    private EntryActor actor(boolean recent, boolean member) {
        var a = loginOnly();
        UUID id = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(id, a.issuer(), a.subject(), false));
        entry.insertProfile(id, clock.instant(), member);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        if (recent) recent(a);
        return a;
    }

    private EntryActor loginOnly() {
        UUID subject = UUID.randomUUID();
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        subject,
                        "sid-" + subject,
                        clock.instant().plusSeconds(7200),
                        clock.instant().plusSeconds(14400),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "fixture-access",
                                        clock.instant(),
                                        clock.instant().plusSeconds(7200)),
                                null,
                                Set.of()));
        return new EntryActor("https://auth.example", subject, handle);
    }

    private void recent(EntryActor a) {
        var pending = passwords.begin(a.login(), "/workspace");
        String state = UUID.randomUUID().toString();
        passwords.bind(a.login(), pending.id(), state);
        passwords.complete(
                a.login(),
                pending.id(),
                state,
                a.issuer(),
                a.subject(),
                "sid-" + a.subject(),
                clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    private static void assertCode(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode code) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(f -> assertThat(((ApiException) f).code()).isEqualTo(code));
    }

    private static final class MutableClock extends Clock {
        volatile Instant time = Instant.parse("2026-10-13T00:00:00.123456Z");
        volatile long nanos;

        void advance(long seconds) {
            time = time.plusSeconds(seconds);
            nanos += seconds * 1_000_000_000L;
        }

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return time;
        }
    }
}
