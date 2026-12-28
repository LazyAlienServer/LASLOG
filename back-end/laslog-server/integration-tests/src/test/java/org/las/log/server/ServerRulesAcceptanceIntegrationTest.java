package org.las.log.server;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.visitor.*;
import org.las.log.platform.visitor.infrastructure.VisitorMapper;
import org.las.log.server.infrastructure.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class ServerRulesAcceptanceIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired ServerMapper servers;
    @Autowired RuleAcceptanceMapper mapper;
    @Autowired org.las.log.gateway.execution.GameExecutionQuery executions;
    @Autowired EntryMapper entry;
    @Autowired GovernanceMapper governance;
    @Autowired AuthorizationSubjects facts;
    @Autowired VisitorMapper visitorMapper;
    @Autowired WhitelistApplicationMapper applicationMapper;
    @Autowired WhitelistSupportMapper supportMapper;
    @Autowired org.las.log.server.infrastructure.ServerQueueMapper queueMapper;
    @Autowired org.apache.ibatis.session.SqlSessionFactory queueSessions;
    @Autowired javax.sql.DataSource queueData;
    WhitelistSupportService supports;
    @Autowired WhitelistReminderMapper reminderMapper;
    @Autowired ServerDeletionMapper deletionMapper;

    @Autowired
    org.las.log.platform.deletion.infrastructure.SuppressionReplayMapper suppressionReplayMapper;

    @Autowired org.las.log.platform.retention.infrastructure.RetentionMapper retentionMapper;
    final List<String> deletionDatabases = new ArrayList<>(), deletionRoles = new ArrayList<>();

    @Autowired
    org.las.log.platform.notification.infrastructure.NotificationMapper notificationMapper;

    @Autowired MemberInvitationMapper memberInvitationMapper;
    org.las.log.platform.entry.PlatformEntryService invitations;
    @Autowired ServerLifecycleMapper lifecycleMapper;
    ServerLifecycleService serverLifecycle;
    @Autowired WhitelistReviewMapper reviewMapper;
    @Autowired EntitlementGovernanceMapper entitlementGovernanceMapper;
    @Autowired BanMapper banMapper;
    @Autowired org.las.log.platform.retention.BusinessTextMetadata metadata;
    BanPolicy banPolicy;
    BanLifecycle banLifecycle;
    BanService banService;
    @Autowired SessionCustodyMapper sessionMapper;
    @Autowired PasswordEvidenceMapper passwordMapper;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    MutableClock clock;
    SessionTokenCustody sessions;
    SsoAccessObservationService access;
    ServerManagementService management;
    ServerRulesAcceptanceService service;
    ServerParticipationPolicy policy;
    VisitorAssignmentService assignments;
    WhitelistApplicationService applications;
    org.las.log.platform.governance.PlatformAdministratorService accessGovernance;
    WhitelistReviewService reviews;
    WhitelistEntitlementLifecycle entitlementLifecycle;
    EntitlementGovernanceService entitlementGovernance;
    WhitelistCooldown cooldowns;
    PasswordEvidenceCustody passwords;
    EntryActor admin, member, other, visitor;
    final Map<UUID, SsoAccessState.Reason> reasons = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    org.las.log.project.ProjectAccountLifecycleMapper projectAccounts;

    @org.springframework.beans.factory.annotation.Autowired
    org.las.log.project.ProjectMembershipMapper projectMemberships;

    @BeforeEach
    void setup() {
        jdbc.sql("TRUNCATE laslog.business_text_context").update();
        jdbc.sql(
                        "UPDATE laslog.retention_progress SET completed_at=NULL,last_failed_at=NULL,deleted_count=0,anchored_count=0")
                .update();
        jdbc.sql(
                        "TRUNCATE laslog.server_deletion_requests,laslog.server_deletion_changes,laslog.server_deletion_recipients,laslog.server_deletion_tombstones,laslog.server_suppression_roots,laslog.suppression_checkpoint,laslog.server_purge_context")
                .update();
        jdbc.sql("TRUNCATE laslog.server_lifecycle_changes").update();
        jdbc.sql(
                        "TRUNCATE laslog.resource_references,laslog.reference_mention_state,laslog.reference_documents,laslog.project_completion_occurrences,"
                                + "laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.project_task_deadline_notices,laslog.content_like_windows,laslog.content_likes,laslog.project_posts,laslog.project_activity_events,laslog.project_media_images,laslog.project_media_documents,laslog.project_presentations,laslog.work_tag_links,laslog.work_tags,laslog.project_task_assignments,laslog.project_task_checklist,laslog.project_task_dependencies,laslog.project_tasks,laslog.project_progress_stages,laslog.project_progress,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.projects,laslog.project_memberships,laslog.project_owners,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_roles,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_member_invitations,laslog.project_changes,laslog.project_operation_keys,laslog.project_operations,laslog.project_trusted_deleted_subjects,laslog.project_owner_proposals,laslog.project_owner_responses,laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"
                                + "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"
                                + "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_assignment_changes,laslog.visitor_access_assignments,laslog.visitor_resource_domains,laslog.platform_access_changes,laslog.platform_responsibility_domains,laslog.platform_administrator_change_reasons,laslog.platform_administrator_changes,laslog.platform_host_security_audit,laslog.platform_recovery_operations,laslog.platform_host_claims,laslog.platform_notifications,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.invitation_issue_receipts,laslog.invitation_redemptions,laslog.onboarding_invitations,laslog.platform_administrators,laslog.platform_profiles,laslog.platform_principals,laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_session_logout_guards,laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_responsibility_domains VALUES('servers'),('server-applications'),('server-entitlements'),('projects')")
                .update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true,revision=1").update();
        clock = new MutableClock();
        reasons.clear();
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
                                    "rules-epoch",
                                    reason == SsoAccessState.Reason.ACTIVE
                                            ? SsoAccessState.Decision.ALLOWED
                                            : SsoAccessState.Decision.DENIED,
                                    reason,
                                    reason.ordinal() + 1,
                                    Instant.parse("2026-10-14T00:00:00Z"));
                        },
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        admin = actor(true, true);
        member = actor(true, true);
        other = actor(true, true);
        visitor = actor(false, true);
        jdbc.sql("INSERT INTO laslog.platform_administrators VALUES(:id,true,:time)")
                .param("id", id(admin))
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        var attempt = passwords.begin(admin.login(), "/servers");
        passwords.bind(admin.login(), attempt.id(), "fixture-state");
        passwords.complete(
                admin.login(),
                attempt.id(),
                "fixture-state",
                admin.issuer(),
                admin.subject(),
                "sid-" + admin.subject(),
                clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        var lifecycle =
                new ServerAssignmentLifecycle(
                        servers, entry, governance, facts, clock, transactions);
        management =
                new ServerManagementService(
                        servers,
                        entry,
                        facts,
                        new ServerAuthority(servers, clock),
                        lifecycle,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        var appLifecycle =
                new WhitelistApplicationLifecycle(
                        applicationMapper, servers, entry, governance, facts, clock);
        serverLifecycle =
                new ServerLifecycleService(
                        lifecycleMapper,
                        executions,
                        metadata,
                        servers,
                        applicationMapper,
                        appLifecycle,
                        new ServerAuthority(servers, clock),
                        entry,
                        facts,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        entitlementLifecycle =
                new WhitelistEntitlementLifecycle(
                        reviewMapper,
                        servers,
                        entry,
                        governance,
                        facts,
                        clock,
                        transactions,
                        appLifecycle,
                        entitlementGovernanceMapper);
        jdbc.sql("INSERT INTO laslog.visitor_resource_domains VALUES('SERVER'),('PROJECT')")
                .update();
        var registry =
                new VisitorResourceRegistry(
                        visitorMapper,
                        List.of(
                                new ServerVisitorResourceOwner(
                                        servers,
                                        reviewMapper,
                                        applicationMapper,
                                        entitlementLifecycle,
                                        appLifecycle,
                                        clock),
                                new org.las.log.project.ProjectVisitorResourceOwner(
                                        projectMemberships,
                                        new org.las.log.time.TimeAuthority(
                                                clock, () -> clock.nanos))));
        assignments =
                new VisitorAssignmentService(
                        visitorMapper,
                        executions,
                        entry,
                        governance,
                        registry,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        policy = new ServerParticipationPolicy(servers, registry, assignments);
        service = build(policy);
        banPolicy = new BanPolicy(banMapper, clock);
        banLifecycle =
                new BanLifecycle(banMapper, servers, entry, facts, governance, clock, transactions);
        banService =
                new BanService(
                        banMapper,
                        executions,
                        metadata,
                        banLifecycle,
                        banPolicy,
                        applicationMapper,
                        reviewMapper,
                        servers,
                        new ServerAuthority(servers, clock),
                        entry,
                        facts,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        supports = new WhitelistSupportService(supportMapper, clock);
        applications =
                new WhitelistApplicationService(
                        applicationMapper,
                        metadata,
                        servers,
                        mapper,
                        appLifecycle,
                        entry,
                        facts,
                        access,
                        sessions,
                        "https://auth.example",
                        clock,
                        transactions,
                        reviewMapper,
                        banPolicy,
                        policy,
                        supports);
        reviews =
                new WhitelistReviewService(
                        reviewMapper,
                        metadata,
                        applicationMapper,
                        servers,
                        entitlementLifecycle,
                        new ServerAuthority(servers, clock),
                        entry,
                        facts,
                        access,
                        sessions,
                        "https://auth.example",
                        clock,
                        transactions,
                        banPolicy,
                        policy);
        var entitlementAccess =
                new EntitlementAccess(
                        new ServerAuthority(servers, clock),
                        entry,
                        facts,
                        sessions,
                        access,
                        "https://auth.example",
                        clock,
                        transactions,
                        metadata);
        cooldowns =
                new WhitelistCooldown(
                        entitlementGovernanceMapper,
                        reviewMapper,
                        servers,
                        entry,
                        entitlementAccess,
                        passwords);
        entitlementGovernance =
                new EntitlementGovernanceService(
                        entitlementGovernanceMapper,
                        reviewMapper,
                        applicationMapper,
                        servers,
                        entitlementLifecycle,
                        entitlementAccess,
                        facts,
                        access,
                        passwords,
                        banPolicy,
                        policy,
                        supports,
                        memberInvitationMapper);
        invitations =
                new org.las.log.platform.entry.PlatformEntryService(
                        entry,
                        access,
                        sessions,
                        new org.las.log.platform.entry.InvitationSecrets(keys),
                        clock,
                        transactions,
                        null,
                        passwords,
                        new MemberInvitationEntitlementOwner(
                                memberInvitationMapper,
                                entry,
                                servers,
                                mapper,
                                applicationMapper,
                                reviewMapper,
                                entitlementLifecycle,
                                banPolicy,
                                clock));
        var responsibilities =
                new org.las.log.platform.governance.PlatformResponsibilityRegistry(
                        governance,
                        List.of(
                                new ServerResponsibilityParticipant(servers, lifecycle, clock),
                                new WhitelistApplicationResponsibilities(
                                        applicationMapper, servers, appLifecycle),
                                new WhitelistEntitlementResponsibilities(
                                        reviewMapper, servers, entitlementLifecycle, clock),
                                new org.las.log.project.ProjectResponsibilityParticipant(
                                        projectAccounts)));
        accessGovernance =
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
                        responsibilities);
    }

    @AfterEach
    void deletionFixtureCleanup() {
        for (String database : deletionDatabases)
            jdbc.sql("DROP DATABASE " + database + " WITH (FORCE)").update();
        for (String role : deletionRoles) jdbc.sql("DROP ROLE " + role).update();
    }

    @Test
    void businessTextApplicationTwoCalendarYearBoundaryHidesBeforeErasureAndKeepsRevision() {
        UUID server = open();
        var app = submit(member, server, "private historical statement", "text-boundary-app");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        Instant ended = clock.instant();
        textTime(ended.atOffset(ZoneOffset.UTC).plusYears(2).toInstant().minusSeconds(1));
        assertThat(applications.detail(member, server, app.applicationId()).statement())
                .isEqualTo("private historical statement");
        clock.advance(1);
        var detail = applications.detail(member, server, app.applicationId());
        assertThat(detail.statement()).isNull();
        assertThat(detail.expiredTextFields()).containsExactly("statement");
        assertThat(detail.revision()).isEqualTo("1");
        assertThat(
                        TextRepresentation.etag(
                                detail.revision(),
                                detail.expiredTextFields(),
                                TextRepresentation.APPLICATION))
                .isEqualTo("\"v1-text1\"");
        assertThat(applicationMapper.get(app.applicationId()).statement()).isNotNull();
        assertCode(
                () ->
                        applications.withdraw(
                                member, server, app.applicationId(), true, "\"v1\"", "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(
                        applications.withdraw(
                                member,
                                server,
                                app.applicationId(),
                                true,
                                "\"v1-text1\"",
                                "repeat"))
                .isEqualTo(detail);
        businessRetention().reconcileStartup();
        assertThat(applicationMapper.get(app.applicationId()).statement()).isNull();
        assertThat(applications.detail(member, server, app.applicationId())).isEqualTo(detail);
        assertThat(servers.rules(applicationMapper.get(app.applicationId()).rulesId()).body())
                .isEqualTo("First rules");
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.business_text_context")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void businessTextApprovedApplicationPinsToItsExactSourceAndNotAnUnrelatedLiveGrant() {
        UUID server = open();
        var app = submit(member, server, "private approved text", "text-approved-app");
        UUID source =
                reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                "private human review",
                                null,
                                true,
                                "\"v0\"",
                                "approve")
                        .application()
                        .review()
                        .entitlementId();
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(3).toInstant());
        businessRetention().reconcileStartup();
        assertThat(applications.detail(member, server, app.applicationId()).statement())
                .isNotNull();
        entitlementGovernance.surrender(member, server, source, true, "\"v0\"", "surrender");
        direct(admin, server, member, null, "independent active reason", "text-independent");
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        var detail = reviews.preview(admin, server, app.applicationId()).application();
        assertThat(detail.expiredTextFields()).containsExactly("review.note", "statement");
        businessRetention().reconcileStartup();
        assertThat(reviewMapper.review(app.applicationId()).note()).isNull();
        assertThat(entitlementGovernance.target(admin, server, id(member)).support().sourceIds())
                .hasSize(1);
    }

    @Test
    void businessTextPendingRenewalPinsOnlyItsOriginalSourceUntilResolutionPlusTwoYears() {
        UUID server = open();
        var source =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "private renewal source",
                        "text-renew-source");
        var renewal =
                renew(
                        member,
                        server,
                        source.entitlementId(),
                        "pending renewal statement",
                        "text-renew-app");
        clock.advance(100);
        entitlementLifecycle.expireBatch(100);
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(3).toInstant());
        businessRetention().reconcileStartup();
        assertThat(
                        entitlementGovernance
                                .own(member, server, source.entitlementId())
                                .grant()
                                .reason())
                .isNotNull();
        reviewRenewal(
                admin, server, renewal.applicationId(), "REJECT", "review resolved now", null);
        businessRetention().reconcileStartup();
        assertThat(
                        entitlementGovernance
                                .own(member, server, source.entitlementId())
                                .grant()
                                .reason())
                .isNotNull();
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        businessRetention().reconcileStartup();
        assertThat(
                        entitlementGovernance
                                .own(member, server, source.entitlementId())
                                .expiredTextFields())
                .containsExactly("grant.reason");
        assertThat(applicationMapper.get(renewal.applicationId()).statement()).isNull();
    }

    @Test
    void businessTextBanAndAppealEraseFreeTextButPreserveFixedSystemDecisionCodes() {
        UUID server = open();
        var app = submit(member, server, "private rejected statement", "text-system-app");
        UUID ban = ban(admin, server, member, null, "active restriction reason", "text-system-ban");
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(3).toInstant());
        businessRetention().reconcileStartup();
        assertThat(applications.detail(member, server, app.applicationId()).statement()).isNull();
        assertThat(applications.detail(member, server, app.applicationId()).review().note())
                .isEqualTo("SERVER_BANNED");
        assertThat(banService.detail(admin, server, ban).reason()).isNotNull();
        var appeal =
                banService.submitAppeal(
                        member,
                        server,
                        ban,
                        "private appeal statement",
                        true,
                        "\"v0\"",
                        "text-system-appeal");
        banService.review(admin, server, appeal.id(), "ACCEPT", null, "0", true, "\"v0\"");
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        var before = banService.detail(admin, server, ban);
        assertThat(before.reason()).isNull();
        assertThat(before.endingReason()).isEqualTo("APPEAL_ACCEPTED");
        var detail = banService.appealDetail(member, server, appeal.id(), true);
        assertThat(detail.expiredTextFields()).containsExactly("statement");
        assertThat(detail.note()).isNull();
        businessRetention().reconcileStartup();
        assertThat(banService.detail(admin, server, ban)).isEqualTo(before);
        assertThat(banMapper.appeal(appeal.id()).statement()).isNull();
        assertThat(banMapper.ban(ban).state()).isEqualTo("APPEAL_ACCEPTED");
    }

    @Test
    void businessTextSharedInvitationReasonSurvivesAnotherServersActiveIndependentSource() {
        prepareReadyPromotion(visitor);
        UUID server = create(true), second = create(true);
        var invite =
                attached(
                        List.of(memberGrant(server, null), memberGrant(second, null)),
                        id(visitor),
                        "text-shared-invite");
        var result =
                invitations.redeem(
                        visitor,
                        invite.token(),
                        true,
                        memberConsents(invitations.inspect(visitor, invite.token(), "inspect")),
                        "redeem");
        UUID first = reviewMapper.own(id(visitor), server).getFirst().id();
        entitlementGovernance.surrender(visitor, server, first, true, "\"v0\"", "surrender");
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(3).toInstant());
        businessRetention().reconcileStartup();
        assertThat(entitlementGovernance.own(visitor, server, first).invitation().reason())
                .isEqualTo("member invitation reason");
        UUID last = reviewMapper.own(id(visitor), second).getFirst().id();
        entitlementGovernance.surrender(visitor, second, last, true, "\"v0\"", "surrender");
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        businessRetention().reconcileStartup();
        assertThat(entitlementGovernance.own(visitor, server, first).expiredTextFields())
                .contains("invitation.reason");
        assertThat(result.entitlementIds()).hasSize(2);
        assertThat(entry.invitation(invite.invitationId()).state()).isEqualTo("EXHAUSTED");
    }

    @Test
    void businessTextExpiredReceiptLosesDigestButItsKeyStillConflictsWhilePendingTextRemains() {
        UUID server = open();
        var app = submit(member, server, "still pending private statement", "text-receipt-key");
        textTime(clock.instant().plusSeconds(86400));
        businessRetention().reconcileStartup();
        assertThat(applicationMapper.receipt(id(member), server, "text-receipt-key").fingerprint())
                .isNull();
        assertCode(
                () -> submit(member, server, "still pending private statement", "text-receipt-key"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(applications.detail(member, server, app.applicationId()).statement())
                .isEqualTo("still pending private statement");
        assertThat(applications.own(member, server).items()).hasSize(1);
    }

    @Test
    void businessTextCannotInsertMissingRequiredTextOrPresetFlagsAndErasedTextNeverRevives() {
        UUID server = open();
        var app = submit(member, server, "irreversible statement", "text-guard-app");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        var row = applicationMapper.get(app.applicationId());
        assertThatThrownBy(
                        () ->
                                applicationMapper.insert(
                                        new WhitelistApplicationMapper.Row(
                                                UUID.randomUUID(),
                                                row.principalId(),
                                                server,
                                                row.acceptanceId(),
                                                row.rulesId(),
                                                row.rulesVersion(),
                                                null,
                                                row.source(),
                                                clock.instant(),
                                                "SUBMITTED",
                                                0,
                                                null,
                                                null)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "INSERT INTO laslog.whitelist_applications(application_id,principal_id,server_id,acceptance_id,rules_id,rules_version,statement,source,submitted_at,state,revision,statement_erased) SELECT gen_random_uuid(),principal_id,server_id,acceptance_id,rules_id,rules_version,NULL,source,submitted_at,'SUBMITTED',0,true FROM laslog.whitelist_applications")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        businessRetention().reconcileStartup();
        for (String sql :
                List.of(
                        "UPDATE laslog.whitelist_applications SET statement='revive'",
                        "UPDATE laslog.whitelist_applications SET statement_erased=false",
                        "UPDATE laslog.whitelist_applications SET revision=revision+1",
                        "DELETE FROM laslog.whitelist_applications"))
            assertThatThrownBy(() -> jdbc.sql(sql).update())
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void businessTextRequiredZeroRowUpdateRollsBackAllFieldsAndProgress() {
        UUID server = open();
        var app = submit(member, server, "required erasure", "text-zero-app");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_text() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_text BEFORE UPDATE ON laslog.whitelist_applications FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_text()")
                .update();
        try {
            assertThatThrownBy(() -> businessRetention().runBatch(1))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_text ON laslog.whitelist_applications").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_text()").update();
        }
        assertThat(applicationMapper.get(app.applicationId()).statement()).isNotNull();
        assertThat(retentionMapper.businessStatus(clock.instant()).completedAt()).isNull();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.business_text_context")
                                .query(Long.class)
                                .single())
                .isZero();
        businessRetention().reconcileStartup();
        assertThat(applicationMapper.get(app.applicationId()).statement()).isNull();
    }

    private org.las.log.platform.retention.SharedRetentionService businessRetention() {
        return new org.las.log.platform.retention.SharedRetentionService(
                retentionMapper, clock, transactions);
    }

    @Test
    void businessTextSystemOperationCodesRemainFactsInsteadOfExpiredHumanReasons() {
        UUID server = create(true);
        management.assign(
                admin,
                server,
                id(member),
                clock.instant().plusSeconds(1),
                "human role reason",
                true,
                etag(server),
                "role");
        qualify(visitor, server, clock.instant().plusSeconds(1));
        clock.advance(1);
        assertThat(
                        new ServerAssignmentLifecycle(
                                        servers, entry, governance, facts, clock, transactions)
                                .expireBatch(100))
                .isOne();
        assertThat(assignments.reconcileExpiredBatch(100)).isOne();
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(3).toInstant());
        businessRetention().reconcileStartup();
        assertThat(
                        jdbc.sql(
                                        "SELECT reason FROM laslog.server_administrator_changes WHERE actor_kind='SYSTEM'")
                                .query(String.class)
                                .single())
                .isEqualTo("EXPIRATION");
        assertThat(
                        jdbc.sql(
                                        "SELECT reason FROM laslog.visitor_assignment_changes WHERE actor_subject IS NULL")
                                .query(String.class)
                                .single())
                .isEqualTo("EXPIRATION");
        assertThat(
                        jdbc.sql(
                                        "SELECT reason_erased FROM laslog.server_administrator_changes WHERE actor_kind='HUMAN'")
                                .query(Boolean.class)
                                .single())
                .isTrue();
    }

    @Test
    void businessTextExtensionEndingAndOperationHistoriesEraseReasonsWithoutChangingFacts() {
        UUID server = open();
        var source =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1000),
                        "grant body",
                        "text-all-grant");
        entitlementGovernance.extend(
                admin,
                server,
                source.entitlementId(),
                null,
                "extension body",
                true,
                "\"v0\"",
                "extend");
        entitlementGovernance.remove(
                admin, server, source.entitlementId(), "ending body", true, "\"v1\"", "remove");
        management.assign(admin, server, id(member), null, "role body", true, etag(server), "role");
        qualify(visitor, server, null);
        accept(other, server);
        var app = submit(other, server, "statement body", "text-all-app");
        applications.withdraw(other, server, app.applicationId(), true, "\"v0\"", "withdraw");
        endCooldown(admin, cooldowns.inspect(admin, server, id(other)));
        var impact = accessGovernance.accessImpact(admin, id(other), "SUSPEND");
        accessGovernance.changeAccess(
                admin,
                id(other),
                "SUSPEND",
                "access body",
                true,
                impact.revision(),
                impact.impactDigest(),
                "suspend");
        archive(server);
        deletionChange(server, "REQUEST");
        deletionChange(server, "HOLD");
        var before = reviewMapper.entitlement(source.entitlementId());
        var factsBefore = new HashMap<String, String>();
        var tables =
                List.of(
                        "server_administrator_changes",
                        "visitor_assignment_changes",
                        "platform_access_changes",
                        "server_lifecycle_changes",
                        "server_deletion_changes",
                        "whitelist_cooldown_overrides");
        for (String table : tables)
            factsBefore.put(
                    table,
                    jdbc.sql(
                                    "SELECT jsonb_agg(to_jsonb(t)-'reason'-'reason_erased')::text FROM laslog."
                                            + table
                                            + " t")
                            .query(String.class)
                            .single());
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        businessRetention().reconcileStartup();
        assertThat(reviewMapper.entitlement(source.entitlementId())).isEqualTo(before);
        assertThat(entitlementGovernanceMapper.grant(source.entitlementId()).reason()).isNull();
        assertThat(entitlementGovernanceMapper.ending(source.entitlementId()).reason()).isNull();
        assertThat(
                        entitlementGovernanceMapper
                                .extensions(source.entitlementId())
                                .getFirst()
                                .reason())
                .isNull();
        for (String table : tables) {
            assertThat(
                            jdbc.sql(
                                            "SELECT count(*) FROM laslog."
                                                    + table
                                                    + " WHERE reason IS NOT NULL OR NOT reason_erased")
                                    .query(Long.class)
                                    .single())
                    .as(table)
                    .isZero();
            assertThat(
                            jdbc.sql(
                                            "SELECT jsonb_agg(to_jsonb(t)-'reason'-'reason_erased')::text FROM laslog."
                                                    + table
                                                    + " t")
                                    .query(String.class)
                                    .single())
                    .as(table)
                    .isEqualTo(factsBefore.get(table));
        }
        assertThat(serverLifecycle.history(admin, server).getFirst().reasonExpired()).isTrue();
        assertThat(deletion().history(admin, server))
                .allSatisfy(change -> assertThat(change.reasonExpired()).isTrue());
    }

    @Test
    void businessTextExpiryDuringFinalAuthoritySqlCannotPublishOldText() {
        UUID server = create(true);
        UUID source =
                direct(
                                admin,
                                server,
                                member,
                                null,
                                "expires during final read",
                                "text-final-source")
                        .entitlementId();
        entitlementGovernance.surrender(member, server, source, true, "\"v0\"", "surrender");
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant().minusSeconds(1));
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var delayed =
                (ServerMapper)
                        java.lang.reflect.Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {ServerMapper.class},
                                (proxy, method, args) -> {
                                    Object result;
                                    try {
                                        result = method.invoke(servers, args);
                                    } catch (java.lang.reflect.InvocationTargetException failure) {
                                        throw failure.getCause();
                                    }
                                    if (method.getName().equals("share")
                                            && calls.incrementAndGet() == 2) clock.advance(2);
                                    return result;
                                });
        var delayedService =
                new EntitlementGovernanceService(
                        entitlementGovernanceMapper,
                        reviewMapper,
                        applicationMapper,
                        delayed,
                        entitlementLifecycle,
                        new EntitlementAccess(
                                new ServerAuthority(delayed, clock),
                                entry,
                                facts,
                                sessions,
                                access,
                                "https://auth.example",
                                clock,
                                transactions,
                                metadata),
                        facts,
                        access,
                        passwords,
                        banPolicy,
                        policy,
                        supports,
                        memberInvitationMapper);
        assertCode(() -> delayedService.detail(admin, server, source), ApiErrorCode.STATE_CONFLICT);
        assertThat(entitlementGovernance.detail(admin, server, source).grant().reason()).isNull();
    }

    @Test
    void businessTextClockReversalDuringRequiredUpdateRollsBackErasure() throws Exception {
        UUID server = open();
        var app = submit(member, server, "clock-sensitive historical text", "text-clock-app");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_text() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170037); RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_text AFTER UPDATE ON laslog.whitelist_applications FOR EACH ROW WHEN(NEW.statement_erased) EXECUTE FUNCTION laslog.fixture_wait_text()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170037)");
            try (var worker = Executors.newSingleThreadExecutor()) {
                var cleanup = worker.submit(() -> businessRetention().runBatch(1));
                try {
                    waitFor("%purge_business_text%");
                    clock.advance(-1);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> cleanup.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(IllegalStateException.class);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_wait_text ON laslog.whitelist_applications").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_text()").update();
        }
        assertThat(applicationMapper.get(app.applicationId()).statement()).isNotNull();
        assertThat(retentionMapper.businessStatus(clock.instant()).completedAt()).isNull();
    }

    @Test
    void businessTextOldBusinessDumpIsErasedAgainBeforeActivationWithoutLosingDecisions()
            throws Exception {
        UUID server = open();
        var app = submit(member, server, "old backup private statement", "text-backup-app");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        var dump =
                POSTGRES.execInContainer(
                        "pg_dump",
                        "-U",
                        POSTGRES.getUsername(),
                        "-d",
                        POSTGRES.getDatabaseName(),
                        "--schema=laslog",
                        "--no-owner",
                        "--no-privileges",
                        "--inserts");
        assertThat(dump.getExitCode()).isZero();
        String sql =
                dump.getStdout()
                        .lines()
                        .filter(line -> !line.startsWith("\\"))
                        .collect(java.util.stream.Collectors.joining("\n"));
        textTime(clock.instant().atOffset(ZoneOffset.UTC).plusYears(3).toInstant());
        businessRetention().reconcileStartup();
        String database = "text_restore_" + UUID.randomUUID().toString().replace("-", "");
        deletionDatabases.add(database);
        jdbc.sql("CREATE DATABASE " + database).update();
        var restored =
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                        deletionDatabaseUrl(database),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword());
        try (var connection = restored.getConnection()) {
            connection.createStatement().execute(sql);
        }
        var read = JdbcClient.create(restored);
        assertThat(
                        read.sql("SELECT statement FROM laslog.whitelist_applications")
                                .query(String.class)
                                .single())
                .isNotNull();
        var factory = new org.mybatis.spring.SqlSessionFactoryBean();
        factory.setDataSource(restored);
        var configuration = new org.apache.ibatis.session.Configuration();
        configuration
                .getTypeHandlerRegistry()
                .register(UUID.class, org.las.log.persistence.mybatis.UuidTypeHandler.class);
        configuration
                .getTypeHandlerRegistry()
                .register(
                        Instant.class, org.las.log.persistence.mybatis.UtcInstantTypeHandler.class);
        configuration.setLocalCacheScope(org.apache.ibatis.session.LocalCacheScope.STATEMENT);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(
                new org.springframework.core.io.support.PathMatchingResourcePatternResolver()
                        .getResources("classpath*:mybatis/**/*.xml"));
        var template = new org.mybatis.spring.SqlSessionTemplate(factory.getObject());
        var reconciliation =
                new org.las.log.platform.retention.SharedRetentionService(
                        template.getMapper(
                                org.las.log.platform.retention.infrastructure.RetentionMapper
                                        .class),
                        clock,
                        new org.springframework.jdbc.support.JdbcTransactionManager(restored));
        reconciliation.reconcileStartup();
        reconciliation.reconcileStartup();
        assertThat(
                        read.sql(
                                        "SELECT statement_erased AND statement IS NULL AND state='WITHDRAWN' AND revision=1 FROM laslog.whitelist_applications")
                                .query(Boolean.class)
                                .single())
                .isTrue();
        assertThat(
                        read.sql("SELECT count(*) FROM laslog.platform_profiles")
                                .query(Long.class)
                                .single())
                .isEqualTo(4);
        assertThat(
                        read.sql("SELECT body FROM laslog.server_rule_revisions")
                                .query(String.class)
                                .single())
                .isEqualTo("First rules");
    }

    private void textTime(Instant time) {
        clock.advance(Duration.between(clock.instant(), time).getSeconds());
        admin = relogin(admin);
        member = relogin(member);
        other = relogin(other);
        visitor = relogin(visitor);
        recent(admin);
    }

    @Test
    void deletionRequiresArchiveAndRecentPasswordButProtectiveHoldAndCancelDoNot()
            throws Exception {
        UUID server = create(true);
        assertCode(() -> deletionChange(server, "REQUEST"), ApiErrorCode.STATE_CONFLICT);
        archive(server);
        clearPassword(admin);
        assertCode(
                () -> deletionChange(server, "REQUEST"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        var requested = deletionChange(server, "REQUEST");
        assertThat(requested.dueAt()).isEqualTo(requested.requestedAt().plusSeconds(30 * 86400L));
        clearPassword(admin);
        assertThat(deletionChange(server, "HOLD").state()).isEqualTo("HELD");
        assertCode(
                () -> deletionChange(server, "UNHOLD"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        assertThat(deletionChange(server, "CANCEL").state()).isEqualTo("CANCELLED");
        recent(admin);
        assertThat(deletionChange(server, "REQUEST").requestId())
                .isNotEqualTo(requested.requestId());
    }

    @Test
    void deletionHoldKeepsOriginalDeadlineAndOverdueUnholdRestoresSystemExecution()
            throws Exception {
        UUID server = create(true);
        archive(server);
        var requested = deletionChange(server, "REQUEST");
        deletionChange(server, "HOLD");
        var ledger = deletionLedger();
        clock.advance(31 * 86400L);
        assertThat(deletionExecutor(ledger.client(), ledger.id()).runBatch(1)).isZero();
        admin = relogin(admin);
        clearPassword(admin);
        assertCode(
                () -> deletionChange(server, "UNHOLD"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        assertThat(deletionChange(server, "UNHOLD").dueAt()).isEqualTo(requested.dueAt());
        assertThat(deletionExecutor(ledger.client(), ledger.id()).runBatch(1)).isOne();
        assertThat(deletionMapper.latest(server).state()).isEqualTo("DELETED");
    }

    @Test
    void deletionVersionChecksAndPendingRestoreCannotCancelImplicitly() {
        UUID server = create(true);
        archive(server);
        var prior = deletion().view(admin, server);
        deletionChange(server, "REQUEST");
        assertCode(
                () ->
                        deletion()
                                .change(
                                        admin,
                                        server,
                                        "CANCEL",
                                        prior.requestId(),
                                        prior.revision(),
                                        "reason",
                                        true,
                                        "\"v" + prior.serverRevision() + "\"",
                                        "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertCode(() -> restore(server), ApiErrorCode.STATE_CONFLICT);
        deletionChange(server, "CANCEL");
        restore(server);
        assertThat(servers.get(server).state()).isEqualTo("ACTIVE");
        assertCode(() -> deletion().view(member, server), ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void independentLedgerRuntimeCanOnlyReadAndAppendIdempotentExactRoots() throws Exception {
        var fixture = deletionLedger();
        var client = fixture.client();
        UUID server = UUID.randomUUID(), audit = UUID.randomUUID(), execution = UUID.randomUUID();
        var root =
                client.append(
                        org.las.log.platform.deletion.SuppressionLedger.Kind.SERVER,
                        server,
                        clock.instant(),
                        1,
                        audit,
                        execution,
                        null);
        assertThat(client.append(root.kind(), server, clock.instant(), 1, audit, execution, null))
                .isEqualTo(root);
        var project =
                client.append(
                        org.las.log.platform.deletion.SuppressionLedger.Kind.PROJECT,
                        server,
                        clock.instant(),
                        1,
                        audit,
                        execution,
                        null);
        assertThat(project.sequence()).isEqualTo(2);
        assertThat(client.after(0, 2, 100)).containsExactly(root, project);
        assertThat(
                        client.append(
                                project.kind(), server, clock.instant(), 1, audit, execution, null))
                .isEqualTo(project);
        var runtime = JdbcClient.create(fixture.source());
        for (String sql :
                List.of(
                        "DELETE FROM deletion_ledger.roots",
                        "UPDATE deletion_ledger.identity SET head=0",
                        "INSERT INTO deletion_ledger.roots VALUES('SERVER',gen_random_uuid(),3,now(),1,gen_random_uuid(),gen_random_uuid(),NULL)"))
            assertThatThrownBy(() -> runtime.sql(sql).update())
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                client.append(
                                        root.kind(),
                                        server,
                                        clock.instant(),
                                        1,
                                        audit,
                                        UUID.randomUUID(),
                                        null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(
                        () ->
                                new org.las.log.platform.deletion.PostgresSuppressionLedger(
                                                fixture.source(), UUID.randomUUID(), 2)
                                        .head())
                .isInstanceOf(IllegalStateException.class);
        UUID existing = create(true);
        var foreign =
                client.append(
                        org.las.log.platform.deletion.SuppressionLedger.Kind.PROJECT,
                        existing,
                        clock.instant(),
                        1,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        null);
        var executor = deletionExecutor(client, fixture.id());
        assertThatThrownBy(() -> executor.replayRoot(foreign))
                .isInstanceOf(IllegalStateException.class);
        assertThat(servers.get(existing)).isNotNull();
        assertThatThrownBy(() -> suppressionReplay(client, fixture.id(), executor).reconcile())
                .isInstanceOf(IllegalStateException.class);
        assertThat(servers.get(existing)).isNotNull();
    }

    @Test
    void explicitTypedUpgradePreservesOldSuppressionAndContinuesOneGlobalSequence()
            throws Exception {
        var fixture =
                deletionLedger(
                        java.nio.file.Files.readString(
                                java.nio.file.Path.of(
                                        "integration-tests/src/test/resources/deletion-ledger/server-only.sql")));
        UUID server = create(true), audit = UUID.randomUUID(), execution = UUID.randomUUID();
        var old = JdbcClient.create(fixture.source());
        old.sql("SELECT * FROM deletion_ledger.append_server(:root,:time,1,:audit,:execution)")
                .param("root", server)
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .param("audit", audit)
                .param("execution", execution)
                .query()
                .singleRow();
        assertThatThrownBy(fixture.client()::head).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(
                        () ->
                                suppressionReplay(
                                                fixture.client(),
                                                fixture.id(),
                                                deletionExecutor(fixture.client(), fixture.id()))
                                        .reconcile())
                .isInstanceOf(IllegalStateException.class);
        assertThat(servers.get(server)).isNotNull();
        ledgerUpgrade(fixture, fixture.id());
        var expected =
                new org.las.log.platform.deletion.SuppressionLedger.Root(
                        org.las.log.platform.deletion.SuppressionLedger.Kind.SERVER,
                        server,
                        1,
                        clock.instant(),
                        1,
                        audit,
                        execution,
                        null);
        assertThat(fixture.client().head())
                .isEqualTo(
                        new org.las.log.platform.deletion.SuppressionLedger.Head(fixture.id(), 1));
        assertThat(fixture.client().after(0, 1, 100)).containsExactly(expected);
        assertThat(
                        fixture.client()
                                .append(
                                        expected.kind(),
                                        server,
                                        clock.instant(),
                                        1,
                                        audit,
                                        execution,
                                        null))
                .isEqualTo(expected);
        var owner = deletionExecutor(fixture.client(), fixture.id());
        assertThat(suppressionReplay(fixture.client(), fixture.id(), owner).reconcile()).isOne();
        assertThat(servers.get(server)).isNull();
        assertThat(suppressionReplay(fixture.client(), fixture.id(), owner).reconcile()).isOne();
        var project =
                fixture.client()
                        .append(
                                org.las.log.platform.deletion.SuppressionLedger.Kind.PROJECT,
                                server,
                                clock.instant(),
                                1,
                                audit,
                                execution,
                                null);
        assertThat(project.sequence()).isEqualTo(2);
        assertThat(fixture.client().after(0, 2, 100)).containsExactly(expected, project);
        assertThatThrownBy(
                        () ->
                                old.sql(
                                                "SELECT * FROM deletion_ledger.append_server(:root,:time,1,:audit,:execution)")
                                        .param("root", server)
                                        .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                                        .param("audit", audit)
                                        .param("execution", execution)
                                        .query()
                                        .singleRow())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> old.sql("DELETE FROM deletion_ledger.roots").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                old.sql(
                                                "SELECT * FROM deletion_ledger.append_root('FUTURE',gen_random_uuid(),now(),1,gen_random_uuid(),gen_random_uuid(),NULL)")
                                        .query()
                                        .singleRow())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(fixture.client().head().sequence()).isEqualTo(2);
    }

    @Test
    void explicitTypedUpgradeRefusesWrongIdentityAndIncompleteOldPrefix() throws Exception {
        var fixture =
                deletionLedger(
                        java.nio.file.Files.readString(
                                java.nio.file.Path.of(
                                        "integration-tests/src/test/resources/deletion-ledger/server-only.sql")));
        assertThatThrownBy(() -> ledgerUpgrade(fixture, UUID.randomUUID()))
                .isInstanceOf(java.sql.SQLException.class);
        assertThatThrownBy(fixture.client()::head).isInstanceOf(IllegalStateException.class);
        var source =
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                        fixture.source().getUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        JdbcClient.create(source).sql("UPDATE deletion_ledger.identity SET head=1").update();
        assertThatThrownBy(() -> ledgerUpgrade(fixture, fixture.id()))
                .isInstanceOf(java.sql.SQLException.class);
        assertThatThrownBy(fixture.client()::head).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void deletionCannotExecuteBeforeExactThirtyDaysAndDoesNotTouchOtherServerOrProfiles()
            throws Exception {
        UUID server = create(true), otherServer = create(true);
        direct(admin, server, member, null, "private erased", "deletion-own-source");
        var otherSource =
                direct(
                        admin,
                        otherServer,
                        member,
                        null,
                        "other preserved",
                        "deletion-other-source");
        archive(server);
        deletionChange(server, "REQUEST");
        var fixture = deletionLedger();
        var executor = deletionExecutor(fixture.client(), fixture.id());
        clock.advance(30 * 86400L - 1);
        assertThat(executor.runBatch(1)).isZero();
        clock.advance(1);
        assertThat(executor.runBatch(1)).isOne();
        assertThat(executor.runBatch(1)).isZero();
        assertThat(fixture.client().head().sequence()).isOne();
        assertThat(servers.get(server)).isNull();
        assertThat(reviewMapper.entitlement(otherSource.entitlementId()).state())
                .isEqualTo("ACTIVE");
        assertThat(entry.profile(id(member)).member()).isTrue();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.server_deletion_tombstones WHERE server_id=:id")
                                .param("id", server)
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void ledgerOutageLeavesIrreversibleRootHiddenAndNoBrowserCanCancelIt() throws Exception {
        UUID server = create(true);
        archive(server);
        deletionChange(server, "REQUEST");
        var fixture = deletionLedger();
        clock.advance(30 * 86400L);
        var unavailable =
                (org.las.log.platform.deletion.SuppressionLedger)
                        java.lang.reflect.Proxy.newProxyInstance(
                                getClass().getClassLoader(),
                                new Class<?>[] {
                                    org.las.log.platform.deletion.SuppressionLedger.class
                                },
                                (proxy, method, args) -> {
                                    assertThat(
                                                    org.springframework.transaction.support
                                                            .TransactionSynchronizationManager
                                                            .isActualTransactionActive())
                                            .isFalse();
                                    throw new IllegalStateException("fixture ledger unavailable");
                                });
        assertThatThrownBy(() -> deletionExecutor(unavailable, fixture.id()).runBatch(1))
                .isInstanceOf(IllegalStateException.class);
        assertThat(deletionMapper.latest(server).state()).isEqualTo("EXECUTING");
        assertThat(servers.get(server)).isNull();
        assertThat(deletionMapper.raw(server)).isNotNull();
        admin = relogin(admin);
        assertCode(() -> deletionChange(server, "CANCEL"), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(() -> management.detail(admin, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(deletionExecutor(fixture.client(), fixture.id()).runBatch(1)).isOne();
    }

    @Test
    void crashAfterIndependentAppendRetriesWithoutDuplicateRootOrPartialPurge() throws Exception {
        UUID server = create(true);
        management.rules(admin, server, "private content to erase", true, etag(server), "rules");
        archive(server);
        deletionChange(server, "REQUEST");
        var fixture = deletionLedger();
        clock.advance(30 * 86400L);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_purge() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_purge BEFORE DELETE ON laslog.server_rule_revisions FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_purge()")
                .update();
        try {
            assertThatThrownBy(() -> deletionExecutor(fixture.client(), fixture.id()).runBatch(1))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_purge ON laslog.server_rule_revisions").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_purge()").update();
        }
        assertThat(fixture.client().head().sequence()).isOne();
        assertThat(deletionMapper.raw(server)).isNotNull();
        assertThat(servers.get(server)).isNull();
        assertThat(deletionExecutor(fixture.client(), fixture.id()).runBatch(1)).isOne();
        assertThat(fixture.client().head().sequence()).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.server_rule_revisions WHERE server_id=:id")
                                .param("id", server)
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void unknownServerStorageOwnerBlocksCompletionInsteadOfSilentlyOrphaningData()
            throws Exception {
        UUID server = create(true);
        archive(server);
        deletionChange(server, "REQUEST");
        var fixture = deletionLedger();
        clock.advance(30 * 86400L);
        jdbc.sql(
                        "CREATE TABLE laslog.fixture_future_server_owner(server_id uuid NOT NULL,body text)")
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.fixture_future_server_owner VALUES(:id,'must not escape manifest')")
                .param("id", server)
                .update();
        try {
            assertThatThrownBy(() -> deletionExecutor(fixture.client(), fixture.id()).runBatch(1))
                    .isInstanceOf(RuntimeException.class);
            assertThat(deletionMapper.raw(server)).isNotNull();
            assertThat(deletionMapper.latest(server).state()).isEqualTo("EXECUTING");
        } finally {
            jdbc.sql("DROP TABLE laslog.fixture_future_server_owner").update();
        }
        assertThat(deletionExecutor(fixture.client(), fixture.id()).runBatch(1)).isOne();
    }

    @Test
    void suppressionReplayErasesActualOlderBusinessDumpWithoutRestoringDeletedAuthority()
            throws Exception {
        UUID server = create(true);
        var source = direct(admin, server, member, null, "private root", "deletion-restore-source");
        archive(server);
        deletionChange(server, "REQUEST");
        deletionChange(server, "CANCEL");
        var fixture = deletionLedger();
        var dump =
                POSTGRES.execInContainer(
                        "pg_dump",
                        "-U",
                        POSTGRES.getUsername(),
                        "-d",
                        POSTGRES.getDatabaseName(),
                        "--schema=laslog",
                        "--no-owner",
                        "--no-privileges",
                        "--inserts");
        assertThat(dump.getExitCode()).isZero();
        String sql =
                dump.getStdout()
                        .lines()
                        .filter(line -> !line.startsWith("\\"))
                        .collect(java.util.stream.Collectors.joining("\n"));
        deletionChange(server, "REQUEST");
        clock.advance(30 * 86400L);
        assertThat(deletionExecutor(fixture.client(), fixture.id()).runBatch(1)).isOne();
        admin = relogin(admin);
        assertThat(deletion().view(admin, server).state()).isEqualTo("DELETED");
        assertThat(deletion().view(admin, server).requestId()).isNull();
        String database = "restored_" + UUID.randomUUID().toString().replace("-", "");
        deletionDatabases.add(database);
        jdbc.sql("CREATE DATABASE " + database).update();
        var restored =
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                        deletionDatabaseUrl(database),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword());
        try (var connection = restored.getConnection()) {
            connection.createStatement().execute(sql);
        }
        var read = JdbcClient.create(restored);
        assertThat(
                        read.sql(
                                        "SELECT count(*) FROM laslog.whitelist_entitlements WHERE entitlement_id=:id")
                                .param("id", source.entitlementId())
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        read.sql("SELECT state FROM laslog.server_deletion_requests")
                                .query(String.class)
                                .single())
                .isEqualTo("CANCELLED");
        var factory = new org.mybatis.spring.SqlSessionFactoryBean();
        factory.setDataSource(restored);
        var configuration = new org.apache.ibatis.session.Configuration();
        configuration
                .getTypeHandlerRegistry()
                .register(UUID.class, org.las.log.persistence.mybatis.UuidTypeHandler.class);
        configuration
                .getTypeHandlerRegistry()
                .register(
                        Instant.class, org.las.log.persistence.mybatis.UtcInstantTypeHandler.class);
        configuration.setLocalCacheScope(org.apache.ibatis.session.LocalCacheScope.STATEMENT);
        factory.setConfiguration(configuration);
        factory.setMapperLocations(
                new org.springframework.core.io.support.PathMatchingResourcePatternResolver()
                        .getResources("classpath*:mybatis/**/*.xml"));
        var template = new org.mybatis.spring.SqlSessionTemplate(factory.getObject());
        var transactionsRestored =
                new org.springframework.jdbc.support.JdbcTransactionManager(restored);
        var owner =
                new ServerDeletionExecutor(
                        template.getMapper(ServerDeletionMapper.class),
                        template.getMapper(GovernanceMapper.class),
                        template.getMapper(EntryMapper.class),
                        fixture.client(),
                        fixture.id(),
                        "https://auth.example",
                        clock,
                        transactionsRestored);
        var replay =
                new org.las.log.platform.deletion.SuppressionReplay(
                        fixture.client(),
                        fixture.id(),
                        template.getMapper(
                                org.las.log.platform.deletion.infrastructure.SuppressionReplayMapper
                                        .class),
                        template.getMapper(GovernanceMapper.class),
                        transactionsRestored,
                        List.of(owner));
        assertThat(replay.reconcile()).isOne();
        assertThat(replay.reconcile()).isOne();
        assertThat(
                        read.sql("SELECT count(*) FROM laslog.managed_servers WHERE server_id=:id")
                                .param("id", server)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        read.sql(
                                        "SELECT count(*) FROM laslog.whitelist_entitlements WHERE entitlement_id=:id")
                                .param("id", source.entitlementId())
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        read.sql("SELECT count(*) FROM laslog.platform_profiles")
                                .query(Long.class)
                                .single())
                .isEqualTo(4);
    }

    @Test
    void
            completeServerRootPurgeCoversCyclicRenewalsInvitationsVisitorsModerationAndReminderMetadata()
                    throws Exception {
        UUID server = open(), otherServer = create(true);
        var application = submit(member, server, "private application", "deletion-graph-app");
        var approved =
                reviews.decide(
                        admin,
                        server,
                        application.applicationId(),
                        "APPROVE",
                        null,
                        clock.instant().plusSeconds(2 * 86400L),
                        true,
                        "\"v0\"",
                        "approve");
        UUID entitlement = approved.application().review().entitlementId();
        renew(member, server, entitlement, "private renewal", "deletion-graph-renew");
        management.assign(admin, server, id(member), null, "role", true, etag(server), "assign");
        qualify(visitor, server, null);
        direct(admin, server, visitor, null, "visitor source", "deletion-graph-visitor");
        direct(
                admin,
                server,
                other,
                clock.instant().plusSeconds(86400),
                "finite",
                "deletion-graph-finite");
        UUID ban = ban(admin, server, other, null, "private ban reason", "deletion-graph-ban");
        banService.submitAppeal(
                other, server, ban, "private appeal", true, "\"v0\"", "deletion-graph-appeal");
        prepareReadyPromotion(visitor);
        var invitation =
                attached(
                        List.of(memberGrant(server, null), memberGrant(otherServer, null)),
                        id(visitor),
                        "deletion-graph-invite");
        var result =
                invitations.redeem(
                        visitor,
                        invitation.token(),
                        true,
                        memberConsents(invitations.inspect(visitor, invitation.token(), "inspect")),
                        "redeem");
        var unused =
                attached(
                        List.of(memberGrant(server, null), memberGrant(otherServer, null)),
                        null,
                        "deletion-graph-unused");
        UUID preserved = reviewMapper.own(id(visitor), otherServer).getFirst().id();
        assertThat(result.entitlementIds()).hasSize(2);
        assertThat(reminders().deliverBatch(100)).isPositive();
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "DELETE FROM laslog.whitelist_entitlements WHERE server_id=:id")
                                        .param("id", server)
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        archive(server);
        deletionChange(server, "REQUEST");
        var ledger = deletionLedger();
        clock.advance(30 * 86400L);
        assertThat(deletionExecutor(ledger.client(), ledger.id()).runBatch(1)).isOne();
        for (String table :
                List.of(
                        "whitelist_applications",
                        "whitelist_entitlements",
                        "server_rule_revisions",
                        "server_rule_acceptances",
                        "server_bans",
                        "server_ban_appeals",
                        "member_invitation_servers",
                        "member_invitation_entitlements",
                        "whitelist_reminder_deliveries",
                        "whitelist_support_heads"))
            assertThat(
                            jdbc.sql(
                                            "SELECT count(*) FROM laslog."
                                                    + table
                                                    + " WHERE server_id=:id")
                                    .param("id", server)
                                    .query(Long.class)
                                    .single())
                    .as(table)
                    .isZero();
        assertThat(reviewMapper.entitlement(preserved).state()).isEqualTo("ACTIVE");
        assertThat(entry.profile(id(visitor)).member()).isTrue();
        assertThat(entry.invitation(invitation.invitationId()).state()).isEqualTo("EXHAUSTED");
        assertThat(entry.invitation(unused.invitationId()).state()).isEqualTo("REVOKED");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notifications WHERE kind LIKE 'WHITELIST_SUPPORT_EXPIRING_%'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void requiredDeletionRequestNoticeAndFinalSsoDeadlineRollBackWaitingIntent() throws Exception {
        UUID server = create(true);
        archive(server);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_deletion_request() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_deletion_request BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN(NEW.kind='SERVER_DELETION_REQUEST') EXECUTE FUNCTION laslog.fixture_skip_deletion_request()")
                .update();
        try {
            assertCode(
                    () -> deletionChange(server, "REQUEST"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_deletion_request ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_deletion_request()").update();
        }
        assertThat(deletionMapper.latest(server)).isNull();
        waitDuringBan(() -> deletionChange(server, "REQUEST"), 61, "SERVER_DELETION_REQUEST");
        assertThat(deletionMapper.latest(server)).isNull();
        assertThat(deletionMapper.historyFor(server)).isEmpty();
    }

    @Test
    void requiredFinalDeletionNoticeFailurePreservesIrreversibleSuppressionAndRetriesWholeCleanup()
            throws Exception {
        UUID server = create(true);
        archive(server);
        deletionChange(server, "REQUEST");
        var ledger = deletionLedger();
        clock.advance(30 * 86400L);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_deletion_final() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_deletion_final BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN(NEW.kind='SERVER_DELETED') EXECUTE FUNCTION laslog.fixture_skip_deletion_final()")
                .update();
        try {
            assertThatThrownBy(() -> deletionExecutor(ledger.client(), ledger.id()).runBatch(1))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_deletion_final ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_deletion_final()").update();
        }
        assertThat(ledger.client().head().sequence()).isOne();
        assertThat(deletionMapper.latest(server).state()).isEqualTo("EXECUTING");
        assertThat(servers.get(server)).isNull();
        assertThat(deletionMapper.raw(server)).isNotNull();
        assertThat(
                        suppressionReplay(
                                        ledger.client(),
                                        ledger.id(),
                                        deletionExecutor(ledger.client(), ledger.id()))
                                .reconcile())
                .isOne();
        assertThat(deletionMapper.latest(server).state()).isEqualTo("DELETED");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind='SERVER_DELETED'")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void tombstoneRejectsIdentityReuseAndCheckpointRejectsOlderIndependentLedger()
            throws Exception {
        UUID server = create(true);
        archive(server);
        deletionChange(server, "REQUEST");
        var ledger = deletionLedger();
        clock.advance(30 * 86400L);
        var executor = deletionExecutor(ledger.client(), ledger.id());
        assertThat(executor.runBatch(1)).isOne();
        var replay = suppressionReplay(ledger.client(), ledger.id(), executor);
        assertThat(replay.reconcile()).isOne();
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'same identifier',now(),now())")
                                        .param("id", server)
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        var independentAdmin =
                JdbcClient.create(
                        new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                ledger.source().getUrl(),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword()));
        independentAdmin.sql("UPDATE deletion_ledger.identity SET head=0").update();
        assertThatThrownBy(replay::reconcile).isInstanceOf(IllegalStateException.class);
        assertThat(servers.get(server)).isNull();
    }

    @Test
    void concurrentCancellationAndGovernedExecutionHaveOnlyOneIrreversibleWinner()
            throws Exception {
        UUID server = create(true);
        archive(server);
        deletionChange(server, "REQUEST");
        var ledger = deletionLedger();
        clock.advance(30 * 86400L);
        admin = relogin(admin);
        var checked = deletion().view(admin, server);
        var start = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var cancel =
                    threads.submit(
                            () -> {
                                start.await();
                                try {
                                    deletion()
                                            .change(
                                                    admin,
                                                    server,
                                                    "CANCEL",
                                                    checked.requestId(),
                                                    checked.revision(),
                                                    "protect",
                                                    true,
                                                    "\"v" + checked.serverRevision() + "\"",
                                                    "cancel");
                                    return true;
                                } catch (ApiException lost) {
                                    assertThat(lost.code())
                                            .isIn(
                                                    ApiErrorCode.RESOURCE_NOT_FOUND,
                                                    ApiErrorCode.PRECONDITION_FAILED,
                                                    ApiErrorCode.STATE_CONFLICT);
                                    return false;
                                }
                            });
            var execute =
                    threads.submit(
                            () -> {
                                start.await();
                                return deletionExecutor(ledger.client(), ledger.id()).runBatch(1);
                            });
            start.countDown();
            boolean cancelled = cancel.get(15, TimeUnit.SECONDS);
            int executed = execute.get(15, TimeUnit.SECONDS);
            assertThat(cancelled ? executed == 0 : executed == 1).isTrue();
            assertThat(deletionMapper.latest(server).state())
                    .isEqualTo(cancelled ? "CANCELLED" : "DELETED");
            assertThat(ledger.client().head().sequence()).isEqualTo(cancelled ? 0 : 1);
        }
    }

    @Test
    void agedDetailedDeletionAuditDoesNotResurrectOnIndependentRootReplay() throws Exception {
        UUID server = create(true);
        archive(server);
        deletionChange(server, "REQUEST");
        var ledger = deletionLedger();
        clock.advance(30 * 86400L);
        var executor = deletionExecutor(ledger.client(), ledger.id());
        executor.runBatch(1);
        UUID audit = deletionMapper.latest(server).auditId();
        notifications().deliverBatch(100);
        clock.advance(3 * 366 * 86400L);
        new org.las.log.platform.retention.SharedRetentionService(
                        retentionMapper, clock, transactions)
                .reconcileStartup();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE event_id=:id")
                                .param("id", audit)
                                .query(Long.class)
                                .single())
                .isZero();
        suppressionReplay(ledger.client(), ledger.id(), executor).reconcile();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE event_id=:id")
                                .param("id", audit)
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(deletionMapper.tombstone(server)).isNotNull();
    }

    private ServerDeletionService deletion() {
        return new ServerDeletionService(
                deletionMapper,
                metadata,
                servers,
                lifecycleMapper,
                entry,
                facts,
                access,
                sessions,
                passwords,
                clock,
                "https://auth.example",
                transactions);
    }

    private ServerDeletionService.View deletionChange(UUID server, String action) {
        var view = deletion().view(admin, server);
        return deletion()
                .change(
                        admin,
                        server,
                        action,
                        view.requestId(),
                        view.revision(),
                        "governed deletion reason",
                        true,
                        view.serverRevision() == null
                                ? "\"v0\""
                                : "\"v" + view.serverRevision() + "\"",
                        "deletion");
    }

    private ServerDeletionExecutor deletionExecutor(
            org.las.log.platform.deletion.SuppressionLedger ledger, UUID id) {
        return new ServerDeletionExecutor(
                deletionMapper,
                governance,
                entry,
                ledger,
                id,
                "https://auth.example",
                clock,
                transactions);
    }

    private org.las.log.platform.deletion.SuppressionReplay suppressionReplay(
            org.las.log.platform.deletion.SuppressionLedger ledger,
            UUID id,
            ServerDeletionExecutor owner) {
        return new org.las.log.platform.deletion.SuppressionReplay(
                ledger, id, suppressionReplayMapper, governance, transactions, List.of(owner));
    }

    private record DeletionLedger(
            org.springframework.jdbc.datasource.DriverManagerDataSource source,
            UUID id,
            org.las.log.platform.deletion.PostgresSuppressionLedger client) {}

    private String deletionDatabaseUrl(String database) {
        return "jdbc:postgresql://"
                + POSTGRES.getHost()
                + ":"
                + POSTGRES.getMappedPort(5432)
                + "/"
                + database;
    }

    private DeletionLedger deletionLedger() throws Exception {
        return deletionLedger(
                java.nio.file.Files.readString(
                        java.nio.file.Path.of("../../tools/deletion-ledger/schema.sql")));
    }

    private DeletionLedger deletionLedger(String schema) throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", ""),
                database = "ledger_" + suffix,
                role = "ledger_runtime_" + suffix,
                password = "isolated-fixture-only";
        deletionDatabases.add(database);
        deletionRoles.add(role);
        jdbc.sql("CREATE DATABASE " + database).update();
        jdbc.sql("CREATE ROLE " + role + " LOGIN PASSWORD '" + password + "'").update();
        UUID id = UUID.randomUUID();
        String sql =
                schema.replace(":'ledger_id'", "'" + id + "'")
                        .replace(":\"ledger_role\"", "\"" + role + "\"");
        try (var connection =
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                deletionDatabaseUrl(database),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword())
                        .getConnection()) {
            connection.createStatement().execute(sql);
        }
        var source =
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                        deletionDatabaseUrl(database), role, password);
        return new DeletionLedger(
                source,
                id,
                new org.las.log.platform.deletion.PostgresSuppressionLedger(source, id, 2));
    }

    private void ledgerUpgrade(DeletionLedger fixture, UUID expected) throws Exception {
        for (String script : List.of("upgrade-server-roots.sql", "upgrade-content-roots.sql")) {
            String sql =
                    java.nio.file.Files.readString(
                                    java.nio.file.Path.of("../../tools/deletion-ledger/" + script))
                            .replace(":'ledger_id'", "'" + expected + "'")
                            .replace(
                                    ":\"ledger_role\"",
                                    "\"" + fixture.source().getUsername() + "\"");
            try (var connection =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    fixture.source().getUrl(),
                                    POSTGRES.getUsername(),
                                    POSTGRES.getPassword())
                            .getConnection()) {
                connection.createStatement().execute(sql);
            }
        }
    }

    @Test
    void qualificationAloneCreatesNoReminderScopeUntilAnActualEntitlementExists() {
        UUID server = create(true);
        qualify(visitor, server, null);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.whitelist_reminder_scopes WHERE principal_id=:id AND server_id=:server")
                                .param("id", id(visitor))
                                .param("server", server)
                                .query(Long.class)
                                .single())
                .isZero();
        direct(admin, server, visitor, null, "actual source", "reminder-discovery-source");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.whitelist_reminder_scopes WHERE principal_id=:id AND server_id=:server")
                                .param("id", id(visitor))
                                .param("server", server)
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void reminderUsesExactThirtySevenOneDayThresholdsWithoutReplay() {
        UUID server = create(true);
        direct(
                admin,
                server,
                member,
                clock.instant().plusSeconds(30 * 86400L),
                "private reason",
                "reminder-threshold");
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(30);
        assertThat(reminders().deliverBatch(100)).isZero();
        clock.advance(23 * 86400L);
        assertThat(reminders().deliverBatch(100)).isOne();
        clock.advance(6 * 86400L);
        assertThat(reminders().deliverBatch(100)).isOne();
        clock.advance(86400);
        assertThat(reminders().deliverBatch(100)).isZero();
        assertThat(reminderStages()).containsExactly(30, 7, 1);
    }

    @Test
    void reminderCatchupOnlySendsClosestStageAndExpiredNeverCatchesUp() {
        UUID server = create(true);
        direct(
                admin,
                server,
                member,
                clock.instant().plusSeconds(2 * 86400L),
                "reason",
                "reminder-catchup");
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(7);
        clock.advance(2 * 86400L);
        assertThat(reminders().deliverBatch(100)).isZero();
    }

    @Test
    void reminderUnionIgnoresShortSourceAndFallsBackAfterLongSourceEnds() {
        UUID server = create(true);
        Instant shorter = clock.instant().plusSeconds(5 * 86400L);
        direct(admin, server, member, shorter, "short", "reminder-short");
        var longer =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(60 * 86400L),
                        "long",
                        "reminder-long");
        assertThat(reminders().deliverBatch(100)).isZero();
        entitlementGovernance.surrender(
                member, server, longer.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(
                        jdbc.sql("SELECT effective_until FROM laslog.whitelist_reminder_deliveries")
                                .query(Instant.class)
                                .single())
                .isEqualTo(shorter);
        assertThat(reminderStages()).containsExactly(7);
    }

    @Test
    void unboundedUnionSuppressesAdvanceHintsUntilItsIndependentSourceEnds() {
        UUID server = create(true);
        direct(
                admin,
                server,
                member,
                clock.instant().plusSeconds(86400),
                "finite",
                "reminder-finite");
        var unlimited = direct(admin, server, member, null, "unlimited", "reminder-unlimited");
        assertThat(reminders().deliverBatch(100)).isZero();
        entitlementGovernance.surrender(
                member, server, unlimited.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(1);
    }

    @Test
    void reminderUsesVisitorQualificationCapAndStopsBeforeExpiryWorker() {
        UUID server = create(true);
        qualify(visitor, server, clock.instant().plusSeconds(10 * 86400L));
        var grant = direct(admin, server, visitor, null, "visitor", "reminder-visitor");
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(30);
        clock.advance(10 * 86400L);
        assertThat(reminders().deliverBatch(100)).isZero();
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
    }

    @Test
    void extensionBeforeReminderInvalidatesOldDeadlineWithoutChangingBusinessSource() {
        UUID server = create(true);
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(5 * 86400L),
                        "finite",
                        "reminder-extend");
        entitlementGovernance.extend(
                admin,
                server,
                grant.entitlementId(),
                clock.instant().plusSeconds(40 * 86400L),
                "extend",
                true,
                "\"v0\"",
                "extend");
        assertThat(reminders().deliverBatch(100)).isZero();
        clock.advance(10 * 86400L);
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(30);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isOne();
    }

    @Test
    void reminderDedupUsesUnionDeadlineNotProjectionRevisionAndKeepsHistoricalMetadata() {
        UUID server = create(true);
        Instant first = clock.instant().plusSeconds(10 * 86400L);
        direct(admin, server, member, first, "private reason", "reminder-revision-a");
        assertThat(reminders().deliverBatch(100)).isOne();
        direct(
                admin,
                server,
                member,
                clock.instant().plusSeconds(86400),
                "shorter",
                "reminder-revision-b");
        assertThat(reminders().deliverBatch(100)).isZero();
        direct(
                admin,
                server,
                member,
                clock.instant().plusSeconds(20 * 86400L),
                "longer",
                "reminder-revision-c");
        assertThat(reminders().deliverBatch(100)).isOne();
        var own = notifications().list(member).stream().filter(n -> n.reminder() != null).toList();
        assertThat(own).hasSize(2);
        assertThat(own).extracting(n -> n.reminder().effectiveUntil()).contains(first);
        assertThat(own)
                .allSatisfy(
                        n -> {
                            assertThat(n.reminder().serverId()).isEqualTo(server);
                            assertThat(n.toString())
                                    .doesNotContain("private reason", "First rules");
                        });
        assertThat(notifications().list(other)).isEmpty();
    }

    @Test
    void globalMuteAcrossServersNeverMutesLifecycleAndReenableDoesNotReplay() {
        UUID one = create(true), two = create(true);
        direct(
                admin,
                one,
                member,
                clock.instant().plusSeconds(2 * 86400L),
                "one",
                "reminder-mute-a");
        direct(
                admin,
                two,
                member,
                clock.instant().plusSeconds(2 * 86400L),
                "two",
                "reminder-mute-b");
        var service = notifications();
        service.updatePreference(member, false, true, "\"v0\"", "mute");
        assertThat(reminders().deliverBatch(100)).isZero();
        service.deliverBatch(100);
        assertThat(service.list(member))
                .anyMatch(n -> n.kind().equals("WHITELIST_ENTITLEMENT_CHANGED"));
        service.updatePreference(member, true, true, "\"v1\"", "enable");
        assertThat(reminders().deliverBatch(100)).isEqualTo(2);
        service.updatePreference(member, false, true, "\"v2\"", "mute");
        service.updatePreference(member, true, true, "\"v3\"", "enable");
        assertThat(reminders().deliverBatch(100)).isZero();
        assertThat(reminderStages()).containsExactly(7, 7);
    }

    @Test
    void ownPreferenceHasIndependentVersionNoPasswordAndCannotAffectAnotherOwner() {
        var service = notifications();
        assertThat(service.preference(visitor).whitelistRemindersEnabled()).isTrue();
        assertThat(service.preference(visitor).revision()).isEqualTo("0");
        assertThat(service.updatePreference(visitor, true, true, "\"v0\"", "noop").updatedAt())
                .isNull();
        var muted = service.updatePreference(visitor, false, true, "\"v0\"", "mute");
        assertThat(muted.revision()).isEqualTo("1");
        assertThat(service.preference(member).whitelistRemindersEnabled()).isTrue();
        assertThat(entry.profile(id(visitor)).member()).isFalse();
        assertCode(
                () -> service.updatePreference(visitor, true, true, "\"v0\"", "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertCode(
                () -> service.updatePreference(visitor, true, true, null, "missing"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        assertCode(
                () -> service.updatePreference(visitor, true, false, "\"v1\"", "unconfirmed"),
                ApiErrorCode.INVALID_REQUEST);
        assertThat(service.preference(visitor)).isEqualTo(muted);
    }

    @Test
    void requiredPreferenceAuditZeroRowsRollBackOnlyPreference() {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_pref() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_pref BEFORE INSERT ON laslog.platform_audit_events FOR EACH ROW WHEN (NEW.action='NOTIFICATION_PREFERENCE_UPDATE' AND NEW.outcome='SUCCEEDED') EXECUTE FUNCTION laslog.fixture_skip_pref()")
                .update();
        try {
            assertCode(
                    () -> notifications().updatePreference(member, false, true, "\"v0\"", "fail"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_pref ON laslog.platform_audit_events").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_pref()").update();
        }
        assertThat(notifications().preference(member).revision()).isEqualTo("0");
    }

    @Test
    void anyRequiredReminderZeroRowRollsBackReceiptAuditIntentAndInboxWithoutUndoingGrant() {
        UUID server = create(true);
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(86400),
                        "committed",
                        "reminder-zero-rows");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_reminder() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        try {
            for (String table :
                    List.of(
                            "whitelist_reminder_deliveries",
                            "platform_audit_events",
                            "platform_notification_outbox",
                            "platform_notifications")) {
                String condition =
                        table.equals("platform_audit_events")
                                ? " WHEN (NEW.action='WHITELIST_SUPPORT_REMINDER')"
                                : table.startsWith("platform_notification")
                                        ? " WHEN (NEW.kind LIKE 'WHITELIST_SUPPORT_EXPIRING_%')"
                                        : "";
                jdbc.sql(
                                "CREATE TRIGGER fixture_skip_reminder BEFORE INSERT ON laslog."
                                        + table
                                        + " FOR EACH ROW"
                                        + condition
                                        + " EXECUTE FUNCTION laslog.fixture_skip_reminder()")
                        .update();
                try {
                    assertCode(
                            () -> reminders().deliverBatch(100),
                            ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                } finally {
                    jdbc.sql("DROP TRIGGER fixture_skip_reminder ON laslog." + table).update();
                }
                assertThat(reminderStages()).isEmpty();
                assertThat(
                                jdbc.sql(
                                                "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind LIKE 'WHITELIST_SUPPORT_EXPIRING_%'")
                                        .query(Long.class)
                                        .single())
                        .isZero();
                assertThat(reviewMapper.entitlement(grant.entitlementId()).state())
                        .isEqualTo("ACTIVE");
            }
        } finally {
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_reminder()").update();
        }
        assertThat(reminders().deliverBatch(100)).isOne();
    }

    @Test
    void requiredDiscoveryQueueFailureRollsBackSourceCreation() {
        UUID server = create(true);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_discovery() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_discovery BEFORE INSERT ON laslog.whitelist_reminder_scopes FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_discovery()")
                .update();
        try {
            assertCode(
                    () -> direct(admin, server, member, null, "reason", "reminder-discovery-fail"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_discovery ON laslog.whitelist_reminder_scopes")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_discovery()").update();
        }
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
    }

    @Test
    void boundedReminderScanRotatesEvenWhenApplicationClockIsStationary() {
        UUID server = create(true);
        direct(admin, server, member, clock.instant().plusSeconds(86400), "one", "reminder-fair-a");
        direct(admin, server, other, clock.instant().plusSeconds(86400), "two", "reminder-fair-b");
        assertThat(reminders().deliverBatch(1)).isOne();
        assertThat(reminders().deliverBatch(1)).isOne();
        assertThat(reminders().deliverBatch(1)).isZero();
        assertThat(reminderStages()).hasSize(2);
        assertThatThrownBy(() -> reminders().deliverBatch(101))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void concurrentReminderWorkersCommitOneReceiptAndOneInbox() throws Exception {
        UUID server = create(true);
        direct(
                admin,
                server,
                member,
                clock.instant().plusSeconds(86400),
                "one",
                "reminder-concurrent");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> work =
                    () -> {
                        start.await();
                        return reminders().deliverBatch(100);
                    };
            var a = executor.submit(work);
            var b = executor.submit(work);
            start.countDown();
            assertThat(a.get(15, TimeUnit.SECONDS) + b.get(15, TimeUnit.SECONDS)).isOne();
        }
        assertThat(reminderStages()).hasSize(1);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notifications WHERE kind LIKE 'WHITELIST_SUPPORT_EXPIRING_%'")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void expiryDuringFinalReminderSqlRollsBackWholeDelivery() throws Exception {
        UUID server = create(true);
        direct(admin, server, member, clock.instant().plusSeconds(1), "one", "reminder-deadline");
        waitDuringReminderScan(1);
        assertThat(reminderStages()).isEmpty();
        assertThat(reminders().deliverBatch(100)).isZero();
    }

    @Test
    void thresholdDuringFinalReminderSqlRetriesOnlyTheNewClosestStage() throws Exception {
        UUID server = create(true);
        direct(
                admin,
                server,
                member,
                clock.instant().plusSeconds(7 * 86400L + 1),
                "one",
                "reminder-stage-race");
        waitDuringReminderScan(1);
        assertThat(reminderStages()).isEmpty();
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(7);
    }

    @Test
    void sevenDayThresholdAtBeforeCommitRetriesOnlyTheNewStage() {
        reminderCrossesBoundaryAtBeforeCommit(7);
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(7);
    }

    @Test
    void oneDayThresholdAtBeforeCommitRetriesOnlyTheNewStage() {
        reminderCrossesBoundaryAtBeforeCommit(1);
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(1);
    }

    @Test
    void exactExpiryAtBeforeCommitRollsBackTheEntireReminderBatch() {
        reminderCrossesBoundaryAtBeforeCommit(0);
        assertThat(reminders().deliverBatch(100)).isZero();
    }

    private void reminderCrossesBoundaryAtBeforeCommit(int days) {
        UUID server = create(true);
        Instant deadline = clock.instant().plusSeconds(days * 86400L + 1);
        var grant = direct(admin, server, member, deadline, "finite", "commit-deadline");
        var worker =
                reminders(
                        (event, recipient, kind, at) -> {
                            int inserted = entry.publish(event, recipient, kind, at);
                            TransactionSynchronizationManager.registerSynchronization(
                                    new TransactionSynchronization() {
                                        @Override
                                        public void beforeCommit(boolean readOnly) {
                                            clock.advance(1);
                                        }
                                    });
                            return inserted;
                        });

        assertCode(() -> worker.deliverBatch(100), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(notifications().list(member))
                .noneMatch(n -> n.kind().startsWith("WHITELIST_SUPPORT_EXPIRING_"));
        assertThat(reminderStages()).isEmpty();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='WHITELIST_SUPPORT_REMINDER'")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind LIKE 'WHITELIST_SUPPORT_EXPIRING_%'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void archivedAndSuspendedScopesProduceNoOrdinaryHintAndRestoreUsesCurrentStage() {
        UUID server = create(true);
        direct(
                admin,
                server,
                member,
                clock.instant().plusSeconds(2 * 86400L),
                "one",
                "reminder-archive");
        archive(server);
        assertThat(reminders().deliverBatch(100)).isZero();
        restore(server);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", id(member))
                .update();
        assertThat(reminders().deliverBatch(100)).isZero();
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=false WHERE principal_id=:id")
                .param("id", id(member))
                .update();
        assertThat(reminders().deliverBatch(100)).isOne();
        assertThat(reminderStages()).containsExactly(7);
    }

    @Test
    void v32UpgradeBackfillsDiscoveryOnlyAndPreservesOriginalSource() throws Exception {
        String database = "reminder_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("32")
                    .load()
                    .migrate();
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            var fixture = JdbcClient.create(source);
            UUID principal = UUID.randomUUID(),
                    server = UUID.randomUUID(),
                    entitlement = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:sub,false)")
                    .param("id", principal)
                    .param("sub", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved',now(),now())")
                    .param("id", server)
                    .update();
            new org.springframework.transaction.support.TransactionTemplate(
                            new org.springframework.jdbc.support.JdbcTransactionManager(source))
                    .execute(
                            status -> {
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_entitlements VALUES(:id,:principal,:server,null,'DIRECT_GRANT','MEMBER',now(),now()+interval '2 days','ACTIVE',0,null)")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_direct_grants VALUES(:id,:principal,:server,:principal,'Preserved',true,now())")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                return null;
                            });
            String before =
                    fixture.sql("SELECT row_to_json(e)::text FROM laslog.whitelist_entitlements e")
                            .query(String.class)
                            .single();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT row_to_json(e)::text FROM laslog.whitelist_entitlements e")
                                    .query(String.class)
                                    .single())
                    .isEqualTo(before);
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.whitelist_reminder_scopes")
                                    .query(Long.class)
                                    .single())
                    .isOne();
            for (String table :
                    List.of(
                            "notification_preferences",
                            "whitelist_reminder_deliveries",
                            "platform_notifications"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private WhitelistReminderService reminders() {
        return reminders(entry);
    }

    private WhitelistReminderService reminders(
            org.las.log.platform.notification.NotificationPublisher publisher) {
        return new WhitelistReminderService(
                reminderMapper,
                supports,
                new org.las.log.platform.notification.WhitelistInbox(publisher, notificationMapper),
                governance,
                new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                transactions);
    }

    private org.las.log.platform.notification.PlatformNotificationService notifications() {
        return new org.las.log.platform.notification.PlatformNotificationService(
                notificationMapper,
                entry,
                access,
                sessions,
                clock,
                "https://auth.example",
                transactions);
    }

    private List<Integer> reminderStages() {
        return jdbc.sql(
                        "SELECT stage_days FROM laslog.whitelist_reminder_deliveries ORDER BY created_at,event_id")
                .query(Integer.class)
                .list();
    }

    private void waitDuringReminderScan(long seconds) throws Exception {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_reminder_scan() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170033); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_reminder_scan AFTER UPDATE ON laslog.whitelist_reminder_scopes FOR EACH ROW EXECUTE FUNCTION laslog.fixture_wait_reminder_scan()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170033)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command = executor.submit(() -> reminders().deliverBatch(100));
                try {
                    waitFor("%UPDATE laslog.whitelist_reminder_scopes%");
                    clock.advance(seconds);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_wait_reminder_scan ON laslog.whitelist_reminder_scopes")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_reminder_scan()").update();
        }
    }

    @Test
    void accessSummaryRanksUrgencyAndNeverAcceptsRulesOrExposesAnotherPersonsApplication() {
        UUID paused = create(false),
                accepting = open(),
                pending = open(),
                restricted = open(),
                expiring = open(),
                permanent = open(),
                waiting = open();
        var request = submit(member, pending, "for review", "access-summary-pending");
        var withdrawn = submit(member, waiting, "withdraw", "access-summary-withdrawal");
        applications.withdraw(
                member, waiting, withdrawn.applicationId(), true, "\"v0\"", "withdraw");
        direct(
                admin,
                permanent,
                member,
                clock.instant().plusSeconds(3600),
                "finite",
                "access-finite");
        direct(admin, permanent, member, null, "permanent", "access-permanent");
        var deadline = clock.instant().plusSeconds(30 * 86400L);
        direct(admin, expiring, member, deadline, "ends", "access-expiry");
        var banEnd = clock.instant().plusSeconds(60);
        ban(admin, restricted, member, banEnd, "ban reason", "access-restriction");
        var original = count();
        var summary = service.access(member);
        assertThat(summary.items())
                .extracting(OwnServerAccess.Item::serverId)
                .containsExactly(
                        restricted, expiring, pending, permanent, waiting, accepting, paused);
        assertThat(summary.items())
                .extracting(row -> row.status().name())
                .containsExactly(
                        "BANNED", "EXPIRING", "PENDING", "ACTIVE", "COOLDOWN", "OPEN", "PAUSED");
        assertThat(summary.items().get(0).banUntil()).isEqualTo(banEnd);
        assertThat(summary.items().get(1).supportedUntil()).isEqualTo(deadline);
        assertThat(summary.items().get(2).pendingApplicationId())
                .isEqualTo(request.applicationId());
        assertThat(summary.items().get(3).sourceCount()).isEqualTo(2);
        assertThat(summary.items().get(3).supportedUntil()).isNull();
        assertThat(summary.items().get(4).cooldownUntil())
                .isEqualTo(clock.instant().plusSeconds(86400));
        assertThat(summary.items().get(5).rulesAccepted()).isTrue();
        assertThat(summary.items().get(6).rulesPublished()).isFalse();
        assertThat(service.access(admin).items())
                .allSatisfy(
                        item -> {
                            assertThat(item.pendingApplicationId()).isNull();
                            assertThat(item.sourceCount()).isZero();
                            assertThat(item.banUntil()).isNull();
                            assertThat(item.rulesAccepted()).isFalse();
                        });
        assertThat(count()).isEqualTo(original);
        clock.advance(60);
        assertThat(service.access(member).items())
                .filteredOn(row -> row.serverId().equals(restricted))
                .singleElement()
                .satisfies(row -> assertThat(row.status()).isEqualTo(OwnServerAccess.Status.OPEN));
        endCooldown(admin, cooldowns.inspect(admin, waiting, id(member)));
        assertThat(service.access(member).items())
                .filteredOn(row -> row.serverId().equals(waiting))
                .singleElement()
                .satisfies(row -> assertThat(row.cooldownUntil()).isNull());
    }

    @Test
    void accessSummaryFollowsVisitorQualificationAndRenewalAtExactSourceExpiry() {
        UUID server = open();
        create(true);
        assertThat(service.access(visitor).items()).isEmpty();
        var until = clock.instant().plusSeconds(100);
        qualify(visitor, server, until);
        assertThat(service.access(visitor).items())
                .extracting(OwnServerAccess.Item::serverId)
                .containsExactly(server);
        var grant = direct(admin, server, member, until, "soon", "access-renew-grant");
        var request =
                renew(member, server, grant.entitlementId(), "extend", "access-renew-request");
        assertThat(service.access(member).items().getFirst())
                .satisfies(
                        row -> {
                            assertThat(row.status()).isEqualTo(OwnServerAccess.Status.RENEWING);
                            assertThat(row.pendingApplicationId())
                                    .isEqualTo(request.applicationId());
                            assertThat(row.supportedUntil()).isEqualTo(until);
                        });
        clock.advance(100);
        assertThat(service.access(visitor).items()).isEmpty();
        assertThat(service.access(member).items().getFirst())
                .satisfies(
                        row -> {
                            assertThat(row.status()).isEqualTo(OwnServerAccess.Status.RENEWING);
                            assertThat(row.sourceCount()).isZero();
                            assertThat(row.supportedUntil()).isNull();
                        });
    }

    @Test
    void memberPreviewIsIndependentFromAdministrationAndReadsNeverAccept() {
        UUID one = create(true), two = create(false);
        assertThat(service.available(member).items())
                .extracting(ServerRulesAcceptanceService.Item::serverId)
                .containsExactlyInAnyOrder(one, two);
        assertThat(service.preview(member, one).rules()).isEqualTo("First rules");
        assertThat(service.own(member, one).acceptedAt()).isNull();
        assertThat(service.preview(member, two).rules()).isNull();
        assertThat(management.managed(member).items()).isEmpty();
        assertThat(count()).isZero();
        assertThat(visitorMapper.list(id(member))).isEmpty();
        assertThat(entry.activeAdministrator(id(member))).isFalse();
    }

    @Test
    void visitorCannotPreviewOrInventQualificationWithoutIndependentSupport() {
        UUID server = create(true);
        var available = service.available(visitor);
        assertThat(available.qualificationOwnerAvailable()).isTrue();
        assertThat(available.items()).isEmpty();
        assertCode(() -> service.preview(visitor, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(() -> accept(visitor, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(count()).isZero();
    }

    @Test
    void presentationInheritsWithoutChangingVersionedRulesOrExposingOtherScopes() {
        UUID server = create(true);
        var preview = service.preview(member, server);
        assertThat(service.presentation(member, server, null).connectionAddress()).isNull();
        assertThat(service.presentation(member, server, "first.example.net").connectionAddress())
                .isEqualTo("first.example.net");
        assertThat(service.presentation(member, server, "new.example.net").connectionAddress())
                .isEqualTo("new.example.net");
        assertThat(service.preview(member, server)).isEqualTo(preview);
        assertCode(
                () -> service.presentation(visitor, server, "new.example.net"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        management.presentation(
                admin,
                server,
                "[2001:db8::15]:25565",
                List.of(new ServerPresentation.Field("Version", "1.21")),
                true,
                etag(server),
                "override");
        var view = service.presentation(member, server, "new.example.net");
        assertThat(view.connectionAddress()).isEqualTo("[2001:db8::15]:25565");
        assertThat(view.displayFields())
                .containsExactly(new ServerPresentation.Field("Version", "1.21"));
        assertThat(service.own(member, server).acceptedAt()).isNull();
    }

    @Test
    void ownAcceptanceNeedsCurrentBodyAndConfirmationButNoPasswordAndCreatesNoOtherAuthority() {
        UUID server = create(true);
        var first = accept(member, server);
        assertThat(first.rulesVersion()).isEqualTo("1");
        assertThat(first.acceptedAt()).isEqualTo(clock.instant());
        assertThat(service.own(member, server)).isEqualTo(first);
        assertThat(visitorMapper.list(id(member))).isEmpty();
        assertThat(servers.assignments(server)).isEmpty();
        assertThat(entry.activeAdministrator(id(member))).isFalse();
        var row = servers.get(server);
        assertCode(
                () ->
                        service.accept(
                                other,
                                server,
                                row.rulesId(),
                                "1",
                                false,
                                etag(server),
                                "no-confirmation"),
                ApiErrorCode.INVALID_REQUEST);
        assertThat(count()).isOne();
    }

    @Test
    void repeatsPreserveOriginalTimeAndDoNotDuplicateAuditOrNotification() {
        UUID server = create(true);
        var first = accept(member, server);
        String version = etag(server);
        clock.advance(1);
        assertThat(accept(member, server)).isEqualTo(first);
        assertThat(etag(server)).isEqualTo(version);
        assertThat(count()).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='SERVER_RULES_ACCEPTED'")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind='SERVER_RULES_ACCEPTED'")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void acknowledgementIsPerPrincipalAndDoesNotEnterStableResourceBody() {
        UUID server = create(true);
        var before = service.preview(member, server);
        accept(member, server);
        assertThat(service.own(other, server).acceptedAt()).isNull();
        assertThat(service.preview(other, server)).isEqualTo(before);
        assertThat(service.preview(member, server)).isEqualTo(before);
        assertThat(accept(other, server).acceptedAt()).isNotNull();
        assertThat(count()).isEqualTo(2);
    }

    @Test
    void replacementRulesNeedNewExplicitAcceptanceAndPreserveOldEvidence() {
        UUID server = create(true);
        var accepted = accept(member, server);
        var old = servers.get(server);
        String expected = etag(server);
        management.rules(admin, server, "Second rules", true, expected, "publish");
        assertThat(service.own(member, server).acceptedAt()).isNull();
        assertCode(
                () -> service.accept(member, server, old.rulesId(), "1", true, expected, "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertCode(
                () ->
                        service.accept(
                                member,
                                server,
                                old.rulesId(),
                                "1",
                                true,
                                etag(server),
                                "old-rules"),
                ApiErrorCode.STATE_CONFLICT);
        var fresh = accept(member, server);
        assertThat(fresh.rulesVersion()).isEqualTo("2");
        assertThat(mapper.find(id(member), server, accepted.rulesId()).acceptedAt())
                .isEqualTo(accepted.acceptedAt());
        assertThat(count()).isEqualTo(2);
    }

    @Test
    void foreignUnpublishedInvalidOrWeakVersionCannotCreateAcknowledgement() {
        UUID one = create(true), two = create(true), unpublished = create(false);
        var foreign = servers.get(two);
        assertCode(
                () ->
                        service.accept(
                                member, one, foreign.rulesId(), "1", true, etag(one), "foreign"),
                ApiErrorCode.STATE_CONFLICT);
        assertCode(
                () ->
                        service.accept(
                                member,
                                unpublished,
                                UUID.randomUUID(),
                                "1",
                                true,
                                etag(unpublished),
                                "unpublished"),
                ApiErrorCode.STATE_CONFLICT);
        for (String version : List.of("0", "01", "9223372036854775808"))
            assertCode(
                    () ->
                            service.accept(
                                    member,
                                    one,
                                    servers.get(one).rulesId(),
                                    version,
                                    true,
                                    etag(one),
                                    "invalid-version"),
                    ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () ->
                        service.accept(
                                member,
                                one,
                                servers.get(one).rulesId(),
                                "1",
                                true,
                                null,
                                "missing"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        for (String header : List.of("*", "W/" + etag(one)))
            assertCode(
                    () ->
                            service.accept(
                                    member,
                                    one,
                                    servers.get(one).rulesId(),
                                    "1",
                                    true,
                                    header,
                                    "weak"),
                    ApiErrorCode.PRECONDITION_FAILED);
        assertThat(count()).isZero();
    }

    @Test
    void unenteredSuspendedTerminalAndSsoUnavailableActorsNeverAccept() {
        UUID server = create(true);
        var unentered = actor(false, false);
        assertCode(() -> service.preview(unentered, server), ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", id(member))
                .update();
        assertCode(() -> accept(member, server), ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        jdbc.sql("UPDATE laslog.platform_principals SET terminal=true WHERE principal_id=:id")
                .param("id", id(other))
                .update();
        assertCode(() -> accept(other, server), ApiErrorCode.SSO_ACCESS_DENIED);
        reasons.put(admin.subject(), SsoAccessState.Reason.ACCOUNT_STATE_INVALID);
        clock.advance(61);
        assertThatThrownBy(() -> accept(admin, server))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(count()).isZero();
    }

    @Test
    void membershipLossAndArchiveOverrideHistoryWithoutRewritingIt() {
        UUID server = create(true);
        var acknowledged = accept(member, server);
        governance.accessState(id(member), false, false);
        assertCode(() -> service.own(member, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(mapper.find(id(member), server, acknowledged.rulesId()).acceptedAt())
                .isEqualTo(acknowledged.acceptedAt());
        entry.promote(id(member));
        assertThat(service.own(member, server)).isEqualTo(acknowledged);
        jdbc.sql(
                        "UPDATE laslog.managed_servers SET state='ARCHIVED',revision=revision+1 WHERE server_id=:id")
                .param("id", server)
                .update();
        assertCode(() -> service.preview(member, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(service.available(member).items()).isEmpty();
    }

    @Test
    void databaseOwnershipAndAppendOnlyEvidenceCannotBeForged() {
        UUID one = create(true), two = create(true);
        accept(member, one);
        var otherRules = servers.get(two);
        assertThatThrownBy(
                        () ->
                                mapper.insert(
                                        new RuleAcceptanceMapper.Row(
                                                UUID.randomUUID(),
                                                id(other),
                                                one,
                                                otherRules.rulesId(),
                                                1,
                                                clock.instant(),
                                                "SELF_CONFIRMED")))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.server_rule_acceptances SET accepted_at=accepted_at+interval '1 second'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.server_rule_acceptances").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void requiredAuditAndSilentlySkippedIntentRollBackAllAcceptanceFacts() {
        UUID server = create(true);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT fixture_reject_acceptance CHECK(action<>'SERVER_RULES_ACCEPTED') NOT VALID")
                .update();
        try {
            assertCode(() -> accept(member, server), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_audit_events DROP CONSTRAINT fixture_reject_acceptance")
                    .update();
        }
        assertThat(count()).isZero();
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_rules_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_rules_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='SERVER_RULES_ACCEPTED') EXECUTE FUNCTION laslog.fixture_skip_rules_notice()")
                .update();
        try {
            assertCode(() -> accept(member, server), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_rules_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_rules_notice()").update();
        }
        assertThat(count()).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='SERVER_RULES_ACCEPTED'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void simultaneousSameVersionCommitsOneAcknowledgementAndOneIntent() throws Exception {
        UUID server = create(true);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<ServerRulesAcceptanceService.Acceptance> command =
                    () -> {
                        start.await();
                        return accept(member, server);
                    };
            var a = executor.submit(command);
            var b = executor.submit(command);
            start.countDown();
            assertThat(a.get(15, TimeUnit.SECONDS)).isEqualTo(b.get(15, TimeUnit.SECONDS));
        }
        assertThat(count()).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind='SERVER_RULES_ACCEPTED'")
                                .query(Long.class)
                                .single())
                .isOne();
    }

    @Test
    void membershipReductionDuringRealGateWaitRejectsBeforeWriting() throws Exception {
        UUID server = create(true);
        var row = servers.get(server);
        String expected = etag(server);
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command =
                        executor.submit(
                                () ->
                                        service.accept(
                                                member,
                                                server,
                                                row.rulesId(),
                                                "1",
                                                true,
                                                expected,
                                                "wait"));
                try {
                    waitFor("%platform_authority_gate%");
                    try (var statement =
                            connection.prepareStatement(
                                    "UPDATE laslog.platform_profiles SET member=false WHERE principal_id=?")) {
                        statement.setObject(1, id(member));
                        statement.executeUpdate();
                    }
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        }
        assertThat(count()).isZero();
    }

    @Test
    void ssoDeadlineDuringFinalNotificationSqlRollsBackAcknowledgement() throws Exception {
        UUID server = create(true);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_rules_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170022); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_rules_notice AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='SERVER_RULES_ACCEPTED') EXECUTE FUNCTION laslog.fixture_wait_rules_notice()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170022)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command = executor.submit(() -> accept(member, server));
                try {
                    waitFor("%INSERT INTO laslog.platform_notification_outbox%");
                    clock.advance(61);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SsoStateUnavailableException.class);
            }
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_wait_rules_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_rules_notice()").update();
        }
        assertThat(count()).isZero();
    }

    @Test
    void sharedExplanationIsSelfConsentCandidateNotWhitelistingOrAdminAuthority() {
        UUID server = create(true);
        var registry =
                new VisitorResourceRegistry(
                        visitorMapper,
                        List.of(
                                new ServerVisitorResourceOwner(
                                        servers,
                                        reviewMapper,
                                        applicationMapper,
                                        entitlementLifecycle,
                                        new WhitelistApplicationLifecycle(
                                                applicationMapper,
                                                servers,
                                                entry,
                                                governance,
                                                facts,
                                                clock),
                                        clock),
                                new org.las.log.project.ProjectVisitorResourceOwner(
                                        projectMemberships,
                                        new org.las.log.time.TimeAuthority(
                                                clock, () -> clock.nanos))));
        var authority = new ServerParticipantAuthority(policy);
        var explanations =
                new AuthorizationExplanationService(
                        facts,
                        entry,
                        registry,
                        assignments,
                        access,
                        sessions,
                        "https://auth.example",
                        clock,
                        transactions,
                        new DomainAuthorityRegistry(List.of(authority)));
        var request = new AuthorizationRequest("server.rules.self.accept", "SERVER", server);
        var answer = explanations.own(member, request, "explain");
        assertThat(answer.sources()).containsExactly("BASELINE");
        assertThat(answer.remainingChecks()).contains("CURRENT_RULES_VERSION");
        assertThat(count()).isZero();
        assertThat(explanations.own(visitor, request, "visitor").decision()).isEqualTo("DENIED");
        assertThat(
                        explanations
                                .own(
                                        member,
                                        new AuthorizationRequest(
                                                "server.access.qualify", "SERVER", server),
                                        "qualification")
                                .decision())
                .isEqualTo("DENIED");
    }

    @Test
    void actualV21UpgradePreservesRulesAndSeedsNoAcceptanceOrVisitorOwner() throws Exception {
        String database = "rules_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("21")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID server = UUID.randomUUID(), rules = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:server,'Preserved',now(),now())")
                    .param("server", server)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_revisions VALUES(:rules,:server,1,'Preserved rules',:publisher,now())")
                    .param("rules", rules)
                    .param("server", server)
                    .param("publisher", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "UPDATE laslog.managed_servers SET current_rules_id=:rules,rules_version=1 WHERE server_id=:server")
                    .param("rules", rules)
                    .param("server", server)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("22")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT body FROM laslog.server_rule_revisions")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("Preserved rules");
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.server_rule_acceptances")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT scope_type FROM laslog.visitor_resource_domains")
                                    .query(String.class)
                                    .list())
                    .isEmpty();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void publicationDuringRealGateWaitCannotAcknowledgeReplacedRules() throws Exception {
        UUID server = create(true);
        var original = servers.get(server);
        String expected = etag(server);
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command =
                        executor.submit(
                                () ->
                                        service.accept(
                                                member,
                                                server,
                                                original.rulesId(),
                                                "1",
                                                true,
                                                expected,
                                                "publication-wait"));
                try {
                    waitFor("%platform_authority_gate%");
                    UUID newRules = UUID.randomUUID();
                    try (var statement =
                            connection.prepareStatement(
                                    "INSERT INTO laslog.server_rule_revisions VALUES(?,?,2,'Second rules',?,?)")) {
                        statement.setObject(1, newRules);
                        statement.setObject(2, server);
                        statement.setObject(3, id(admin));
                        statement.setObject(4, clock.instant().atOffset(ZoneOffset.UTC));
                        statement.executeUpdate();
                    }
                    try (var statement =
                            connection.prepareStatement(
                                    "UPDATE laslog.managed_servers SET current_rules_id=?,rules_version=2,revision=revision+1 WHERE server_id=?")) {
                        statement.setObject(1, newRules);
                        statement.setObject(2, server);
                        statement.executeUpdate();
                    }
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        }
        assertThat(count()).isZero();
        assertThat(service.own(member, server).rulesVersion()).isEqualTo("2");
    }

    @Test
    void participantListUsesActualLockedPresentationRatherThanEarlierDiscoverySnapshot() {
        UUID server = create(true);
        var delayed =
                (RuleAcceptanceMapper)
                        java.lang.reflect.Proxy.newProxyInstance(
                                RuleAcceptanceMapper.class.getClassLoader(),
                                new Class<?>[] {RuleAcceptanceMapper.class},
                                (proxy, method, args) -> {
                                    Object result;
                                    try {
                                        result = method.invoke(mapper, args);
                                    } catch (java.lang.reflect.InvocationTargetException failure) {
                                        throw failure.getCause();
                                    }
                                    if (method.getName().equals("activeServers"))
                                        servers.profile(
                                                server,
                                                "Current locked name",
                                                null,
                                                clock.instant());
                                    return result;
                                });
        var reader =
                new ServerRulesAcceptanceService(
                        servers,
                        delayed,
                        policy,
                        entry,
                        facts,
                        access,
                        sessions,
                        "https://auth.example",
                        clock,
                        transactions);
        var item = reader.available(member).items().getFirst();
        assertThat(item.name()).isEqualTo("Current locked name");
        assertThat(item.revision()).isEqualTo(Long.toString(servers.get(server).revision()));
    }

    @Test
    void applicationIntakeRequiresRulesAndCurrentScopedAdministratorButNoNewPassword() {
        UUID empty = create(false);
        assertCode(
                () -> management.intake(admin, empty, "OPEN", "open", true, etag(empty), "open"),
                ApiErrorCode.STATE_CONFLICT);
        UUID server = create(true);
        management.assign(admin, server, id(member), null, "scope", true, etag(server), "scope");
        management.intake(member, server, "OPEN", "ready", true, etag(server), "open");
        assertThat(servers.get(server).intake()).isEqualTo("OPEN");
        String version = etag(server);
        management.intake(member, server, "OPEN", "same", true, version, "noop");
        assertThat(etag(server)).isEqualTo(version);
        assertCode(
                () -> management.intake(other, server, "PAUSED", "other", true, version, "forged"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void initialApplicationPinsOwnCurrentAcceptanceAndCreatesNoEntitlement() {
        UUID server = open();
        var result = submit(member, server, "  application\r\nstatement  ", "application-key");
        var row = applicationMapper.get(result.applicationId());
        assertThat(row.statement()).isEqualTo("application\nstatement");
        assertThat(row.source()).isEqualTo("MEMBER_SELF");
        assertThat(row.state()).isEqualTo("SUBMITTED");
        assertThat(row.acceptanceId())
                .isEqualTo(mapper.find(id(member), server, row.rulesId()).id());
        assertThat(applications.own(member, server).pendingApplicationId()).isEqualTo(row.id());
        assertThat(visitorMapper.list(id(member))).isEmpty();
        assertThat(servers.assignments(server)).isEmpty();
    }

    @Test
    void pausedUnacceptedWrongRulesAndDuplicateApplicationHaveExplicitRefusal() {
        UUID server = create(true);
        accept(member, server);
        assertCode(
                () -> submit(member, server, "reason", "paused-key"),
                ApiErrorCode.APPLICATION_INTAKE_PAUSED);
        management.intake(admin, server, "OPEN", "open", true, etag(server), "open");
        assertCode(
                () -> submit(other, server, "reason", "unaccepted-key"),
                ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
        var row = servers.get(server);
        assertCode(
                () ->
                        applications.submit(
                                member,
                                server,
                                "reason",
                                UUID.randomUUID(),
                                "1",
                                true,
                                etag(server),
                                "wrong-rules-key",
                                "wrong"),
                ApiErrorCode.STATE_CONFLICT);
        submit(member, server, "first", "first-submit-key");
        assertCode(
                () -> submit(member, server, "second", "second-submit-key"),
                ApiErrorCode.APPLICATION_ALREADY_PENDING);
    }

    @Test
    void submissionReplayIsHistoricalAndReauthorizesWithoutRenewingWithdrawnApplication() {
        UUID server = open();
        var first = submit(member, server, "reason", "historical-key");
        var withdrawn =
                applications.withdraw(
                        member, server, first.applicationId(), true, "\"v0\"", "withdraw");
        management.intake(admin, server, "PAUSED", "pause", true, etag(server), "pause");
        var repeat = submit(member, server, "reason", "historical-key");
        assertThat(repeat.repeated()).isTrue();
        assertThat(repeat.applicationId()).isEqualTo(first.applicationId());
        assertThat(applicationMapper.get(first.applicationId()).endedAt())
                .isEqualTo(withdrawn.endedAt());
        assertCode(
                () -> submit(member, server, "different", "historical-key"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        governance.accessState(id(member), false, false);
        assertCode(
                () -> submit(member, server, "reason", "historical-key"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void statementUnicodeLimitConfirmationAndNoContactFieldsAreIndependentOfRulesAcceptance() {
        UUID server = open();
        for (String text : List.of("x".repeat(2001), "\uD800", "bad\ttext", " "))
            assertCode(
                    () -> submit(member, server, text, UUID.randomUUID().toString()),
                    ApiErrorCode.INVALID_REQUEST);
        var row = servers.get(server);
        assertCode(
                () ->
                        applications.submit(
                                member,
                                server,
                                "reason",
                                row.rulesId(),
                                "1",
                                false,
                                etag(server),
                                "unconfirmed-key",
                                "unconfirmed"),
                ApiErrorCode.INVALID_REQUEST);
        var result = submit(member, server, "😀".repeat(2000), "unicode-key");
        assertThat(
                        applicationMapper
                                .get(result.applicationId())
                                .statement()
                                .codePointCount(0, 4000))
                .isEqualTo(2000);
    }

    @Test
    void ownApplicationDetailAndStatementArePrivateAcrossPersonAndServer() {
        UUID one = open(), two = create(true);
        var result = submit(member, one, "private-application-body", "privacy-key");
        assertCode(
                () -> applications.detail(other, one, result.applicationId()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> applications.detail(member, two, result.applicationId()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(applications.own(other, one).items()).isEmpty();
        assertThat(
                        jdbc.sql(
                                        "SELECT string_agg(row_to_json(a)::text,'') FROM laslog.platform_audit_events a")
                                .query(String.class)
                                .single())
                .doesNotContain("private-application-body");
    }

    @Test
    void withdrawalWhilePausedIsImmutableAndIdempotentWithOriginal24HourCooldown() {
        UUID server = open();
        Instant beforeSubmission = clock.instant();
        clock.time = beforeSubmission.plusSeconds(4);
        var result = submit(member, server, "reason", "withdraw-key");
        management.intake(admin, server, "PAUSED", "pause", true, etag(server), "pause");
        clock.time = beforeSubmission;
        var ended =
                applications.withdraw(
                        member, server, result.applicationId(), true, "\"v0\"", "withdraw");
        assertThat(ended.state()).isEqualTo("WITHDRAWN");
        assertThat(ended.endedAt())
                .isEqualTo(beforeSubmission)
                .isBefore(applicationMapper.get(result.applicationId()).submittedAt());
        var deadline = ended.endedAt().plusSeconds(86400);
        assertThat(applications.own(member, server).cooldownUntil()).isEqualTo(deadline);
        clock.advance(1);
        assertThat(
                        applications
                                .withdraw(
                                        member,
                                        server,
                                        result.applicationId(),
                                        true,
                                        "\"v1\"",
                                        "repeat")
                                .endedAt())
                .isEqualTo(ended.endedAt());
        assertThat(applications.own(member, server).cooldownUntil()).isEqualTo(deadline);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.whitelist_applications SET statement='tampered'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.whitelist_applications").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void cooldownEndsAtExact24HoursAndIsLimitedToSameServer() {
        UUID server = open();
        var result = submit(member, server, "reason", "cooldown-key");
        applications.withdraw(member, server, result.applicationId(), true, "\"v0\"", "withdraw");
        assertCode(
                () -> submit(member, server, "next", "cooldown-blocked-key"),
                ApiErrorCode.APPLICATION_COOLDOWN);
        UUID another = open();
        submit(member, another, "other server", "other-server-key");
        clock.advance(86399);
        member = relogin(member);
        assertCode(
                () -> submit(member, server, "next", "before-boundary-key"),
                ApiErrorCode.APPLICATION_COOLDOWN);
        clock.advance(1);
        assertThat(submit(member, server, "next", "exact-boundary-key").repeated()).isFalse();
    }

    @Test
    void sameKeyRaceAndDifferentKeyRaceCannotCreateTwoPendingApplications() throws Exception {
        UUID server = open();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<WhitelistApplicationService.Submitted> command =
                    () -> {
                        start.await();
                        return submit(member, server, "reason", "same-race-key");
                    };
            var a = executor.submit(command);
            var b = executor.submit(command);
            start.countDown();
            assertThat(a.get(15, TimeUnit.SECONDS).applicationId())
                    .isEqualTo(b.get(15, TimeUnit.SECONDS).applicationId());
        }
        assertThat(applicationMapper.own(id(member), server)).hasSize(1);
        assertCode(
                () -> submit(member, server, "reason", "another-race-key"),
                ApiErrorCode.APPLICATION_ALREADY_PENDING);
        accept(other, server);
        var differentStart = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> command =
                    () -> {
                        differentStart.await();
                        try {
                            submit(other, server, "reason", UUID.randomUUID().toString());
                            return true;
                        } catch (ApiException denied) {
                            assertThat(denied.code())
                                    .isEqualTo(ApiErrorCode.APPLICATION_ALREADY_PENDING);
                            return false;
                        }
                    };
            var a = executor.submit(command);
            var b = executor.submit(command);
            differentStart.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
    }

    @Test
    void submitAndWithdrawalVersionChecksNeverSilentlyRetry() {
        UUID server = open();
        var row = servers.get(server);
        assertCode(
                () ->
                        applications.submit(
                                member,
                                server,
                                "reason",
                                row.rulesId(),
                                "1",
                                true,
                                null,
                                "missing-app-key",
                                "missing"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        assertCode(
                () ->
                        applications.submit(
                                member,
                                server,
                                "reason",
                                row.rulesId(),
                                "1",
                                true,
                                "\"v0\"",
                                "stale-app-key",
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        var result = submit(member, server, "reason", "version-key");
        assertCode(
                () ->
                        applications.withdraw(
                                member, server, result.applicationId(), true, "\"v1\"", "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
    }

    @Test
    void requiredApplicationNotificationRollbackAlsoRemovesReceiptAndAudit() {
        UUID server = open();
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_app CHECK(kind<>'WHITELIST_APPLICATION_SUBMITTED') NOT VALID")
                .update();
        try {
            assertCode(
                    () -> submit(member, server, "reason", "notify-fail-key"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_app")
                    .update();
        }
        assertThat(applicationMapper.own(id(member), server)).isEmpty();
        assertThat(applicationMapper.receipt(id(member), server, "notify-fail-key")).isNull();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='WHITELIST_APPLICATION_SUBMITTED'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void memberDemotionClosesEveryPendingApplicationAndRoleBeforeSuccessWithoutCooldown() {
        UUID one = open(), two = open();
        submit(member, one, "one", "demote-one-key");
        submit(member, two, "two", "demote-two-key");
        management.assign(admin, one, id(member), null, "role", true, etag(one), "scope");
        var preview = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
        assertThat(preview.impacts().stream().filter(i -> i.domain().equals("server-applications")))
                .hasSize(2);
        var result =
                accessGovernance.changeAccess(
                        admin,
                        id(member),
                        "DEMOTE",
                        "remove membership",
                        true,
                        preview.revision(),
                        preview.impactDigest(),
                        "demote");
        assertThat(result.revision()).isEqualTo(Long.toString(governance.lockGate().revision()));
        assertThat(applicationMapper.pendingFor(id(member))).isEmpty();
        assertThat(servers.activeFor(id(member))).isEmpty();
        assertThat(applications.own(member, one).items())
                .allSatisfy(i -> assertThat(i.state()).isEqualTo("CLOSED"));
        assertThat(applications.own(member, one).cooldownUntil()).isNull();
        entry.promote(id(member));
        assertThat(applicationMapper.own(id(member), one))
                .allSatisfy(a -> assertThat(a.state()).isEqualTo("CLOSED"));
    }

    @Test
    void failedApplicationCleanupRollsBackMembershipAllApplicationsAndGate() {
        UUID one = open(), two = open();
        submit(member, one, "one", "rollback-one-key");
        submit(member, two, "two", "rollback-two-key");
        long before = governance.lockGate().revision();
        jdbc.sql(
                        "ALTER TABLE laslog.whitelist_applications ADD CONSTRAINT fixture_reject_close CHECK(state<>'CLOSED') NOT VALID")
                .update();
        try {
            var preview = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
            assertCode(
                    () ->
                            accessGovernance.changeAccess(
                                    admin,
                                    id(member),
                                    "DEMOTE",
                                    "remove",
                                    true,
                                    preview.revision(),
                                    preview.impactDigest(),
                                    "rollback"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.whitelist_applications DROP CONSTRAINT fixture_reject_close")
                    .update();
        }
        assertThat(entry.profile(id(member)).member()).isTrue();
        assertThat(applicationMapper.pendingFor(id(member))).hasSize(2);
        assertThat(governance.lockGate().revision()).isEqualTo(before);
    }

    @Test
    void missingApplicationOwnerFailsWithInstalledDomainRatherThanEmptyDemotionImpact() {
        assertCode(
                () ->
                        new org.las.log.platform.governance.PlatformResponsibilityRegistry(
                                governance, List.of()),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    @Test
    void intakePauseDuringRealGateWaitRefusesNewApplication() throws Exception {
        UUID server = open();
        var row = servers.get(server);
        String expected = etag(server);
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command =
                        executor.submit(
                                () ->
                                        applications.submit(
                                                member,
                                                server,
                                                "reason",
                                                row.rulesId(),
                                                "1",
                                                true,
                                                expected,
                                                "intake-wait-key",
                                                "wait"));
                try {
                    waitFor("%platform_authority_gate%");
                    try (var statement =
                            connection.prepareStatement(
                                    "UPDATE laslog.managed_servers SET application_intake='PAUSED',revision=revision+1 WHERE server_id=?")) {
                        statement.setObject(1, server);
                        statement.executeUpdate();
                    }
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        }
        assertThat(applicationMapper.own(id(member), server)).isEmpty();
    }

    @Test
    void applicationFinalNoticeSsoDeadlineRollsBackSubmission() throws Exception {
        UUID server = open();
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_app_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170023); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_app_notice AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_APPLICATION_SUBMITTED') EXECUTE FUNCTION laslog.fixture_wait_app_notice()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170023)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command =
                        executor.submit(() -> submit(member, server, "reason", "deadline-app-key"));
                try {
                    waitFor("%INSERT INTO laslog.platform_notification_outbox%");
                    clock.advance(61);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(SsoStateUnavailableException.class);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_wait_app_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_app_notice()").update();
        }
        assertThat(applicationMapper.own(id(member), server)).isEmpty();
    }

    @Test
    void actualV22UpgradeAddsPausedOpenCapabilityButNoApplicationOrAdmissionSeed()
            throws Exception {
        String database = "application_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("22")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("23")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.whitelist_applications")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT domain_key FROM laslog.platform_responsibility_domains")
                                    .query(String.class)
                                    .list())
                    .containsExactlyInAnyOrder("servers", "server-applications");
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.visitor_resource_domains")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void silentlySkippedApplicationIntentAndFailedWithdrawalNeverCommitPartialState() {
        UUID server = open();
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_app_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_app_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_APPLICATION_SUBMITTED') EXECUTE FUNCTION laslog.fixture_skip_app_notice()")
                .update();
        try {
            assertCode(
                    () -> submit(member, server, "reason", "skipped-app-key"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_app_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_app_notice()").update();
        }
        assertThat(applicationMapper.own(id(member), server)).isEmpty();
        var result = submit(member, server, "reason", "withdraw-failure-key");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_withdraw CHECK(kind<>'WHITELIST_APPLICATION_ENDED') NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            applications.withdraw(
                                    member,
                                    server,
                                    result.applicationId(),
                                    true,
                                    "\"v0\"",
                                    "failed-withdraw"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_withdraw")
                    .update();
        }
        assertThat(applicationMapper.get(result.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(applicationMapper.get(result.applicationId()).revision()).isZero();
        assertThat(applications.own(member, server).cooldownUntil()).isNull();
    }

    @Test
    void applicationAndReceiptOwnershipConstraintsRejectCrossPrincipalForgery() {
        UUID server = open();
        var result = submit(member, server, "reason", "ownership-app-key");
        var original = applicationMapper.get(result.applicationId());
        var forged =
                new WhitelistApplicationMapper.Row(
                        UUID.randomUUID(),
                        id(other),
                        server,
                        original.acceptanceId(),
                        original.rulesId(),
                        original.rulesVersion(),
                        "reason",
                        "MEMBER_SELF",
                        clock.instant(),
                        "SUBMITTED",
                        0,
                        null,
                        null);
        assertThatThrownBy(() -> applicationMapper.insert(forged))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                applicationMapper.receiptInsert(
                                        id(other),
                                        server,
                                        "forged-receipt-key",
                                        "a".repeat(64),
                                        result.applicationId(),
                                        clock.instant(),
                                        clock.instant().plusSeconds(86400)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void reviewApprovesIndependentMemberEntitlementAndPrivateOriginalOutcome() {
        UUID server = open();
        var app = submit(member, server, "statement", "approval-key");
        var result =
                reviews.decide(
                        admin,
                        server,
                        app.applicationId(),
                        "APPROVE",
                        null,
                        null,
                        true,
                        "\"v0\"",
                        "approve");
        assertThat(result.application().state()).isEqualTo("APPROVED");
        assertThat(result.application().review().reviewerPrincipalId()).isEqualTo(id(admin));
        var entitlement = reviewMapper.active(id(member), server, clock.instant());
        assertThat(entitlement.expiresAt()).isNull();
        assertThat(entitlement.applicationId()).isEqualTo(app.applicationId());
        assertThat(applications.detail(member, server, app.applicationId()).review())
                .isEqualTo(result.application().review());
        assertCode(
                () -> submit(member, server, "new", "existing-entitlement-key"),
                ApiErrorCode.WHITELIST_ENTITLEMENT_EXISTS);
    }

    @Test
    void rejectionReasonIsRequiredAndSevenDayCooldownEndsExactlyWithoutEntitlement() {
        UUID server = open();
        var app = submit(member, server, "statement", "rejection-key");
        assertCode(
                () ->
                        reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "REJECT",
                                null,
                                null,
                                true,
                                "\"v0\"",
                                "reject"),
                ApiErrorCode.INVALID_REQUEST);
        var result =
                reviews.decide(
                        admin,
                        server,
                        app.applicationId(),
                        "REJECT",
                        "not ready",
                        null,
                        true,
                        "\"v0\"",
                        "reject");
        assertThat(result.application().review().note()).isEqualTo("not ready");
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
        assertThat(applications.own(member, server).cooldownUntil())
                .isEqualTo(clock.instant().plusSeconds(604800));
        clock.advance(604799);
        member = relogin(member);
        assertCode(
                () -> submit(member, server, "new", "before-reject-key"),
                ApiErrorCode.APPLICATION_COOLDOWN);
        clock.advance(1);
        submit(member, server, "new", "after-reject-key");
    }

    @Test
    void scopedReviewAndSelfApprovalRequireExactScopeAndExplicitReason() {
        UUID server = open(), otherServer = open();
        management.assign(admin, server, id(member), null, "role", true, etag(server), "role");
        var own = submit(member, server, "own", "self-review-key");
        assertCode(
                () ->
                        reviews.decide(
                                member,
                                server,
                                own.applicationId(),
                                "APPROVE",
                                null,
                                null,
                                true,
                                "\"v0\"",
                                "self"),
                ApiErrorCode.INVALID_REQUEST);
        var result =
                reviews.decide(
                        member,
                        server,
                        own.applicationId(),
                        "APPROVE",
                        "self approval reason",
                        null,
                        true,
                        "\"v0\"",
                        "self");
        assertThat(result.application().review().selfReview()).isTrue();
        assertCode(() -> reviews.queue(member, otherServer), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> reviews.preview(other, server, own.applicationId()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void pausedIntakeAndNewRulesDoNotEraseOriginalSubmittedRuleSnapshot() {
        UUID server = open();
        var app = submit(member, server, "reason", "paused-review-key");
        management.intake(admin, server, "PAUSED", "pause", true, etag(server), "pause");
        management.rules(admin, server, "new rules", true, etag(server), "newrules");
        assertThat(reviews.preview(admin, server, app.applicationId()).acceptedRules())
                .isEqualTo("First rules");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                null,
                null,
                true,
                "\"v0\"",
                "approve");
        assertThat(applications.detail(member, server, app.applicationId()).rulesVersion())
                .isEqualTo("1");
    }

    @Test
    void terminalReviewReplayNeverRewritesOrRevivesExpiredEntitlement() {
        UUID server = open();
        var app = submit(member, server, "reason", "review-replay-key");
        var original =
                reviews.decide(
                        admin,
                        server,
                        app.applicationId(),
                        "APPROVE",
                        "original",
                        clock.instant().plusSeconds(1),
                        true,
                        "\"v0\"",
                        "approve");
        clock.advance(1);
        assertThat(entitlementLifecycle.expireBatch(1)).isOne();
        var repeated =
                reviews.decide(
                        admin,
                        server,
                        app.applicationId(),
                        "REJECT",
                        "different",
                        null,
                        true,
                        "\"v0\"",
                        "repeat");
        assertThat(repeated.alreadyProcessed()).isTrue();
        assertThat(repeated.application()).isEqualTo(original.application());
        assertThat(reviewMapper.own(id(member), server))
                .hasSize(1)
                .allSatisfy(row -> assertThat(row.state()).isEqualTo("EXPIRED"));
        assertThat(reviews.ownEntitlements(member, server))
                .allSatisfy(row -> assertThat(row.state()).isEqualTo("EXPIRED"));
    }

    @Test
    void concurrentApproveRejectAndWithdrawalHaveExactlyOneTerminalWinner() throws Exception {
        UUID server = open();
        var app = submit(member, server, "reason", "review-race-key");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(3)) {
            var approve =
                    executor.submit(
                            () -> {
                                start.await();
                                return reviews.decide(
                                        admin,
                                        server,
                                        app.applicationId(),
                                        "APPROVE",
                                        null,
                                        null,
                                        true,
                                        "\"v0\"",
                                        "approve");
                            });
            var reject =
                    executor.submit(
                            () -> {
                                start.await();
                                return reviews.decide(
                                        admin,
                                        server,
                                        app.applicationId(),
                                        "REJECT",
                                        "reject",
                                        null,
                                        true,
                                        "\"v0\"",
                                        "reject");
                            });
            var withdraw =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    applications.withdraw(
                                            member,
                                            server,
                                            app.applicationId(),
                                            true,
                                            "\"v0\"",
                                            "withdraw");
                                    return true;
                                } catch (ApiException processed) {
                                    return false;
                                }
                            });
            start.countDown();
            approve.get(15, TimeUnit.SECONDS);
            reject.get(15, TimeUnit.SECONDS);
            withdraw.get(15, TimeUnit.SECONDS);
        }
        var row = applicationMapper.get(app.applicationId());
        assertThat(row.revision()).isOne();
        assertThat(row.state()).isIn("APPROVED", "REJECTED", "WITHDRAWN");
        assertThat(reviewMapper.own(id(member), server))
                .hasSize(row.state().equals("APPROVED") ? 1 : 0);
    }

    @Test
    void approvalRefusesTargetSuspensionSsoDenialAndInvalidExpiry() {
        UUID server = open();
        var app = submit(member, server, "reason", "target-review-key");
        governance.accessState(id(member), true, true);
        assertCode(
                () ->
                        reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                null,
                                null,
                                true,
                                "\"v0\"",
                                "suspended"),
                ApiErrorCode.STATE_CONFLICT);
        governance.accessState(id(member), true, false);
        assertCode(
                () ->
                        reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                null,
                                clock.instant(),
                                true,
                                "\"v0\"",
                                "expired"),
                ApiErrorCode.INVALID_REQUEST);
        reasons.put(member.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        assertCode(
                () ->
                        reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                null,
                                null,
                                true,
                                "\"v0\"",
                                "frozen"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
    }

    @Test
    void mandatoryEntitlementHistoryOrReviewIntentFailureRollsBackApplicationAndEntitlement() {
        UUID server = open();
        var app = submit(member, server, "reason", "review-failure-key");
        jdbc.sql(
                        "ALTER TABLE laslog.whitelist_entitlement_changes ADD CONSTRAINT fixture_no_created CHECK(action<>'CREATED') NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            reviews.decide(
                                    admin,
                                    server,
                                    app.applicationId(),
                                    "APPROVE",
                                    null,
                                    null,
                                    true,
                                    "\"v0\"",
                                    "historyfail"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.whitelist_entitlement_changes DROP CONSTRAINT fixture_no_created")
                    .update();
        }
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_review CHECK(kind<>'WHITELIST_APPLICATION_REVIEWED') NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            reviews.decide(
                                    admin,
                                    server,
                                    app.applicationId(),
                                    "APPROVE",
                                    null,
                                    null,
                                    true,
                                    "\"v0\"",
                                    "noticefail"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_review")
                    .update();
        }
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(reviewMapper.review(app.applicationId())).isNull();
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
    }

    @Test
    void expirationIsDeniedWithoutWorkerAndNewApprovalReconcilesDueOldRow() {
        UUID server = open();
        var first = submit(member, server, "reason", "expiring-review-key");
        reviews.decide(
                admin,
                server,
                first.applicationId(),
                "APPROVE",
                null,
                clock.instant().plusSeconds(1),
                true,
                "\"v0\"",
                "approve");
        clock.advance(1);
        assertThat(reviewMapper.active(id(member), server, clock.instant())).isNull();
        assertThat(reviews.ownEntitlements(member, server).getFirst().state()).isEqualTo("EXPIRED");
        var next = submit(member, server, "new", "new-expired-key");
        reviews.decide(
                admin,
                server,
                next.applicationId(),
                "APPROVE",
                null,
                null,
                true,
                "\"v0\"",
                "approve-new");
        assertThat(reviewMapper.own(id(member), server)).hasSize(2);
        assertThat(
                        reviewMapper
                                .entitlement(
                                        reviewMapper.review(first.applicationId()).entitlementId())
                                .state())
                .isEqualTo("EXPIRED");
    }

    @Test
    void memberDemotionEndsIndependentEntitlementsWithoutChangingApprovedHistory() {
        UUID one = open(), two = open();
        var first = submit(member, one, "one", "entitlement-one-key");
        var second = submit(member, two, "two", "entitlement-two-key");
        reviews.decide(
                admin,
                one,
                first.applicationId(),
                "APPROVE",
                null,
                null,
                true,
                "\"v0\"",
                "approve-one");
        reviews.decide(
                admin,
                two,
                second.applicationId(),
                "APPROVE",
                null,
                null,
                true,
                "\"v0\"",
                "approve-two");
        var impact = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
        assertThat(impact.impacts().stream().filter(i -> i.domain().equals("server-entitlements")))
                .hasSize(2);
        accessGovernance.changeAccess(
                admin,
                id(member),
                "DEMOTE",
                "demote",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        assertThat(reviewMapper.activeFor(id(member))).isEmpty();
        assertThat(applicationMapper.get(first.applicationId()).state()).isEqualTo("APPROVED");
        assertThat(reviews.ownEntitlements(member, one).getFirst().state())
                .isEqualTo("MEMBERSHIP_REMOVAL");
        entry.promote(id(member));
        assertThat(reviewMapper.active(id(member), one, clock.instant())).isNull();
    }

    @Test
    void failedEntitlementDemotionRollsBackMemberPendingApplicationsRolesAndAllEntitlements() {
        UUID server = open();
        var app = submit(member, server, "reason", "entitlement-rollback-key");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                null,
                null,
                true,
                "\"v0\"",
                "approve");
        UUID otherServer = open();
        submit(member, otherServer, "pending", "other-pending-key");
        management.assign(
                admin, otherServer, id(member), null, "role", true, etag(otherServer), "role");
        long before = governance.lockGate().revision();
        jdbc.sql(
                        "ALTER TABLE laslog.whitelist_entitlement_changes ADD CONSTRAINT fixture_no_demotion CHECK(action<>'MEMBERSHIP_REMOVAL') NOT VALID")
                .update();
        try {
            var impact = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
            assertCode(
                    () ->
                            accessGovernance.changeAccess(
                                    admin,
                                    id(member),
                                    "DEMOTE",
                                    "demote",
                                    true,
                                    impact.revision(),
                                    impact.impactDigest(),
                                    "demote"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.whitelist_entitlement_changes DROP CONSTRAINT fixture_no_demotion")
                    .update();
        }
        assertThat(entry.profile(id(member)).member()).isTrue();
        assertThat(applicationMapper.pendingFor(id(member))).hasSize(1);
        assertThat(servers.activeFor(id(member))).hasSize(1);
        assertThat(reviewMapper.activeFor(id(member))).hasSize(1);
        assertThat(governance.lockGate().revision()).isEqualTo(before);
    }

    @Test
    void deferredReviewConstraintsAndImmutableReviewPreventHalfApprovalOrTampering() {
        UUID server = open();
        var app = submit(member, server, "reason", "db-half-review-key");
        assertThatThrownBy(
                        () ->
                                reviewMapper.decide(
                                        app.applicationId(),
                                        "APPROVED",
                                        "APPLICATION_APPROVED",
                                        clock.instant()))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                null,
                null,
                true,
                "\"v0\"",
                "approve");
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.whitelist_application_reviews SET note='changed'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.whitelist_entitlements SET expires_at=now()+interval '1 day'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void reviewerRoleExpiryDuringFinalNoticeRollsBackEntireApproval() throws Exception {
        UUID server = open();
        management.assign(
                admin,
                server,
                id(other),
                clock.instant().plusSeconds(1),
                "short reviewer",
                true,
                etag(server),
                "role");
        var app = submit(member, server, "reason", "reviewer-expiry-key");
        waitDuringReview(other, server, app.applicationId(), 1, ApiException.class);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
    }

    @Test
    void targetSsoFreshnessDuringFinalNoticeRollsBackApproval() throws Exception {
        UUID server = open();
        var app = submit(member, server, "reason", "review-sso-deadline-key");
        waitDuringReview(
                admin, server, app.applicationId(), 61, SsoStateUnavailableException.class);
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
    }

    @Test
    void entitlementExpiryWorkerIsBoundedSystemAuditedAndRequiredNoticeFailureRollsBack() {
        UUID one = open(), two = open();
        var first = submit(member, one, "one", "expirebatch-one-key");
        var second = submit(member, two, "two", "expirebatch-two-key");
        reviews.decide(
                admin,
                one,
                first.applicationId(),
                "APPROVE",
                null,
                clock.instant().plusSeconds(1),
                true,
                "\"v0\"",
                "approve");
        reviews.decide(
                admin,
                two,
                second.applicationId(),
                "APPROVE",
                null,
                clock.instant().plusSeconds(1),
                true,
                "\"v0\"",
                "approve");
        clock.advance(1);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_entitlement_notice CHECK(kind<>'WHITELIST_ENTITLEMENT_CHANGED') NOT VALID")
                .update();
        try {
            assertThatThrownBy(() -> entitlementLifecycle.expireBatch(1))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_entitlement_notice")
                    .update();
        }
        assertThat(reviewMapper.activeFor(id(member))).hasSize(2);
        assertThat(entitlementLifecycle.expireBatch(1)).isOne();
        assertThat(entitlementLifecycle.expireBatch(1)).isOne();
        assertThat(entitlementLifecycle.expireBatch(1)).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='WHITELIST_ENTITLEMENT_EXPIRED' AND actor_kind='SYSTEM' AND actor_subject IS NULL AND reason='EXPIRATION'")
                                .query(Long.class)
                                .single())
                .isEqualTo(2);
    }

    @Test
    void silentlySkippedReviewIntentRollsBackDecisionAndApprovedEntitlement() {
        UUID server = open();
        var app = submit(member, server, "private-body", "skip-review-key");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_review_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_review_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_APPLICATION_REVIEWED') EXECUTE FUNCTION laslog.fixture_skip_review_notice()")
                .update();
        try {
            assertCode(
                    () ->
                            reviews.decide(
                                    admin,
                                    server,
                                    app.applicationId(),
                                    "APPROVE",
                                    "private-note",
                                    null,
                                    true,
                                    "\"v0\"",
                                    "skip"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_review_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_review_notice()").update();
        }
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
        assertThat(reviewMapper.review(app.applicationId())).isNull();
        assertThat(
                        jdbc.sql(
                                        "SELECT string_agg(row_to_json(a)::text,'') FROM laslog.platform_audit_events a")
                                .query(String.class)
                                .single())
                .doesNotContain("private-body", "private-note");
    }

    @Test
    void actualV23UpgradePreservesPendingHistoryAndAddsNoReviewEntitlementOrVisitorSeed()
            throws Exception {
        String database = "review_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("23")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID principal = UUID.randomUUID(),
                    server = UUID.randomUUID(),
                    rules = UUID.randomUUID(),
                    ack = UUID.randomUUID(),
                    app = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:sub,false)")
                    .param("id", principal)
                    .param("sub", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved',now(),now())")
                    .param("id", server)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_revisions VALUES(:id,:server,1,'Preserved rules',:principal,now())")
                    .param("id", rules)
                    .param("server", server)
                    .param("principal", principal)
                    .update();
            fixture.sql(
                            "UPDATE laslog.managed_servers SET current_rules_id=:id,rules_version=1,application_intake='OPEN' WHERE server_id=:server")
                    .param("id", rules)
                    .param("server", server)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_acceptances VALUES(:ack,:principal,:server,:rules,1,now(),'SELF_CONFIRMED')")
                    .param("ack", ack)
                    .param("principal", principal)
                    .param("server", server)
                    .param("rules", rules)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.whitelist_applications(application_id,principal_id,server_id,acceptance_id,rules_id,rules_version,statement,source,submitted_at,state) VALUES(:app,:principal,:server,:ack,:rules,1,'Preserved statement','MEMBER_SELF',now(),'SUBMITTED')")
                    .param("app", app)
                    .param("principal", principal)
                    .param("server", server)
                    .param("ack", ack)
                    .param("rules", rules)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("24")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT statement FROM laslog.whitelist_applications")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("Preserved statement");
            assertThat(
                            fixture.sql("SELECT state FROM laslog.whitelist_applications")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("SUBMITTED");
            for (String table :
                    List.of(
                            "whitelist_application_reviews",
                            "whitelist_entitlements",
                            "visitor_resource_domains"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT domain_key FROM laslog.platform_responsibility_domains")
                                    .query(String.class)
                                    .list())
                    .containsExactlyInAnyOrder(
                            "servers", "server-applications", "server-entitlements");
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void ownEntitlementReadCrossingExactExpiryCannotReturnAnActiveRecord() {
        UUID server = open();
        var app = submit(member, server, "reason", "own-expiry-read-key");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                null,
                clock.instant().plusSeconds(1),
                true,
                "\"v0\"",
                "approve");
        var late =
                (WhitelistReviewMapper)
                        java.lang.reflect.Proxy.newProxyInstance(
                                WhitelistReviewMapper.class.getClassLoader(),
                                new Class<?>[] {WhitelistReviewMapper.class},
                                (proxy, method, args) -> {
                                    try {
                                        var result = method.invoke(reviewMapper, args);
                                        if (method.getName().equals("own")) {
                                            clock.advance(1);
                                        }
                                        return result;
                                    } catch (java.lang.reflect.InvocationTargetException failure) {
                                        throw failure.getCause();
                                    }
                                });
        var reader =
                new WhitelistReviewService(
                        late,
                        metadata,
                        applicationMapper,
                        servers,
                        entitlementLifecycle,
                        new ServerAuthority(servers, clock),
                        entry,
                        facts,
                        access,
                        sessions,
                        "https://auth.example",
                        clock,
                        transactions,
                        banPolicy,
                        policy);
        assertThat(reader.ownEntitlements(member, server).getFirst().state()).isEqualTo("EXPIRED");
    }

    @Test
    void
            overlappingServerRoleAndEntitlementDemotionAppliesSharedResourceRevisionEffectsAtomically() {
        UUID server = open();
        management.assign(
                admin, server, id(member), null, "same server role", true, etag(server), "role");
        var app = submit(member, server, "same server", "overlapping-demotion-key");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                "approval",
                null,
                true,
                "\"v0\"",
                "approve");
        var impact = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
        assertThat(impact.impacts())
                .anySatisfy(i -> assertThat(i.domain()).isEqualTo("servers"))
                .anySatisfy(i -> assertThat(i.domain()).isEqualTo("server-entitlements"));
        long before = servers.get(server).revision();
        var result =
                accessGovernance.changeAccess(
                        admin,
                        id(member),
                        "DEMOTE",
                        "overlapping effects",
                        true,
                        impact.revision(),
                        impact.impactDigest(),
                        "demote");
        assertThat(result.revision()).isEqualTo(Long.toString(governance.lockGate().revision()));
        assertThat(servers.activeFor(id(member))).isEmpty();
        assertThat(reviewMapper.activeFor(id(member))).isEmpty();
        assertThat(servers.get(server).revision()).isEqualTo(before + 2);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("APPROVED");
    }

    private void waitDuringReview(
            EntryActor reviewer,
            UUID server,
            UUID application,
            long seconds,
            Class<? extends Throwable> type)
            throws Exception {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_review_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170024); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_review_notice AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_APPLICATION_REVIEWED') EXECUTE FUNCTION laslog.fixture_wait_review_notice()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170024)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command =
                        executor.submit(
                                () ->
                                        applicationMapper.get(application).renewalEntitlementId()
                                                        == null
                                                ? reviews.decide(
                                                        reviewer,
                                                        server,
                                                        application,
                                                        "APPROVE",
                                                        null,
                                                        null,
                                                        true,
                                                        "\"v0\"",
                                                        "wait")
                                                : reviewRenewal(
                                                        reviewer,
                                                        server,
                                                        application,
                                                        "APPROVE",
                                                        null,
                                                        null));
                try {
                    waitFor("%INSERT INTO laslog.platform_notification_outbox%");
                    clock.advance(seconds);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(type);
            }
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_wait_review_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_review_notice()").update();
        }
    }

    @Test
    void directMemberGrantCreatesNoApplicationAndStoresActualAttributionWithoutPassword() {
        UUID server = create(false);
        clearPassword(admin);
        var result = direct(admin, server, member, null, "direct member", "direct-basic-key");
        var row = reviewMapper.entitlement(result.entitlementId());
        assertThat(row.applicationId()).isNull();
        assertThat(row.source()).isEqualTo("DIRECT_GRANT");
        assertThat(applicationMapper.own(id(member), server)).isEmpty();
        var detail = entitlementGovernance.own(member, server, row.id());
        assertThat(detail.grant().grantorPrincipalId()).isEqualTo(id(admin));
        assertThat(detail.grant().reason()).isEqualTo("direct member");
        assertThat(mapper.find(id(member), server, servers.get(server).rulesId())).isNull();
    }

    @Test
    void directSelfGrantRequiresReasonAndExactScopeWithoutDelegateRoleGrant() {
        UUID server = create(true);
        management.assign(admin, server, id(member), null, "scope", true, etag(server), "scope");
        assertCode(
                () -> direct(member, server, member, null, " ", "blank-direct-key"),
                ApiErrorCode.INVALID_REQUEST);
        var grant = direct(member, server, member, null, "self reason", "self-direct-key");
        assertThat(
                        entitlementGovernance
                                .own(member, server, grant.entitlementId())
                                .grant()
                                .selfGrant())
                .isTrue();
        UUID otherServer = create(true);
        assertCode(
                () -> direct(member, otherServer, other, null, "wrong", "wrong-scope-key"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void directGrantCannotBypassPendingButMayExplicitlyAddIndependentSource() {
        UUID server = open();
        submit(member, server, "pending", "pending-direct-key");
        assertCode(
                () -> direct(admin, server, member, null, "bypass", "pending-grant-key"),
                ApiErrorCode.APPLICATION_ALREADY_PENDING);
        var first = direct(admin, server, other, null, "first", "existing-first-key");
        var second = direct(admin, server, other, null, "second", "existing-second-key");
        assertThat(second.entitlementId()).isNotEqualTo(first.entitlementId());
        assertThat(entitlementGovernance.ownSupport(other, server).sourceIds())
                .containsExactlyInAnyOrder(first.entitlementId(), second.entitlementId());
    }

    @Test
    void directGrantRejectsUnknownVisitorSuspendedAndSsoDeniedTargets() {
        UUID server = create(true);
        assertCode(
                () ->
                        entitlementGovernance.grant(
                                admin,
                                server,
                                UUID.randomUUID(),
                                null,
                                "unknown",
                                true,
                                etag(server),
                                "unknown-direct-key",
                                "grant"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> direct(admin, server, visitor, null, "visitor", "visitor-direct-key"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        governance.accessState(id(member), true, true);
        assertCode(
                () -> direct(admin, server, member, null, "suspended", "suspended-direct-key"),
                ApiErrorCode.STATE_CONFLICT);
        governance.accessState(id(member), true, false);
        reasons.put(member.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        clock.advance(61);
        assertCode(
                () -> direct(admin, server, member, null, "frozen", "frozen-direct-key"),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void directReplayReturnsOriginalTerminalRecordAndConflictingKeyNeverRegrants() {
        UUID server = create(true);
        var first = direct(admin, server, member, null, "reason", "repeat-direct-key");
        entitlementGovernance.surrender(
                member, server, first.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(direct(admin, server, member, null, "reason", "repeat-direct-key"))
                .isEqualTo(new EntitlementGovernanceService.Granted(first.entitlementId(), true));
        assertThat(reviewMapper.entitlement(first.entitlementId()).state())
                .isEqualTo("VOLUNTARY_SURRENDER");
        assertCode(
                () -> direct(admin, server, member, null, "different", "repeat-direct-key"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        var next = direct(admin, server, member, null, "reason", "new-direct-key");
        assertThat(next.entitlementId()).isNotEqualTo(first.entitlementId());
    }

    @Test
    void concurrentDirectSameKeyAndDifferentKeysCannotDuplicateEffectiveEntitlement()
            throws Exception {
        UUID server = create(true);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<EntitlementGovernanceService.Granted> command =
                    () -> {
                        start.await();
                        return direct(admin, server, member, null, "reason", "race-direct-key");
                    };
            var a = executor.submit(command);
            var b = executor.submit(command);
            start.countDown();
            assertThat(a.get(15, TimeUnit.SECONDS).entitlementId())
                    .isEqualTo(b.get(15, TimeUnit.SECONDS).entitlementId());
        }
        assertThat(reviewMapper.own(id(member), server)).hasSize(1);
        String inspected = etag(server);
        var different = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> command =
                    () -> {
                        different.await();
                        try {
                            entitlementGovernance.grant(
                                    admin,
                                    server,
                                    id(other),
                                    null,
                                    "reason",
                                    true,
                                    inspected,
                                    UUID.randomUUID().toString(),
                                    "grant");
                            return true;
                        } catch (ApiException conflict) {
                            assertThat(conflict.code()).isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                            return false;
                        }
                    };
            var a = executor.submit(command);
            var b = executor.submit(command);
            different.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
    }

    @Test
    void directExpiryReconcilesOldDueRowBeforeNewGrantAndNeverRevivesIt() {
        UUID server = create(true);
        var old =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "short",
                        "short-direct-key");
        clock.advance(1);
        var next = direct(admin, server, member, null, "new", "after-direct-key");
        assertThat(next.entitlementId()).isNotEqualTo(old.entitlementId());
        assertThat(reviewMapper.entitlement(old.entitlementId()).state()).isEqualTo("EXPIRED");
        assertCode(
                () ->
                        entitlementGovernance.surrender(
                                member, server, old.entitlementId(), true, "\"v1\"", "expired"),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void administrativeRemovalRequiresOriginalLoginPasswordAndPreservesApprovedReview() {
        UUID server = open();
        var app = submit(member, server, "reason", "correct-approval-key");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                "original approval",
                null,
                true,
                "\"v0\"",
                "approve");
        UUID entitlement = reviewMapper.review(app.applicationId()).entitlementId();
        clearPassword(admin);
        assertCode(
                () ->
                        entitlementGovernance.remove(
                                admin, server, entitlement, "correction", true, "\"v0\"", "remove"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        var independent = relogin(admin);
        assertCode(
                () ->
                        entitlementGovernance.remove(
                                independent,
                                server,
                                entitlement,
                                "correction",
                                true,
                                "\"v0\"",
                                "other-login"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        var ended =
                entitlementGovernance.remove(
                        admin, server, entitlement, "correction", true, "\"v0\"", "remove");
        assertThat(ended.state()).isEqualTo("ADMINISTRATIVE_REMOVAL");
        assertThat(ended.ending().emailStatus()).isEqualTo("CHANNEL_UNAVAILABLE");
        assertThat(applications.detail(member, server, app.applicationId()).state())
                .isEqualTo("APPROVED");
        assertThat(applications.detail(member, server, app.applicationId()).review().note())
                .isEqualTo("original approval");
    }

    @Test
    void voluntarySurrenderIsOwnerOnlyAndAddsNoCooldownOrPasswordRequirement() {
        UUID server = create(true);
        Instant beforeGrant = clock.instant();
        clock.time = beforeGrant.plusSeconds(4);
        var grant = direct(admin, server, member, null, "reason", "surrender-direct-key");
        clock.time = beforeGrant;
        assertCode(
                () ->
                        entitlementGovernance.surrender(
                                other, server, grant.entitlementId(), true, "\"v0\"", "foreign"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        entitlementGovernance.surrender(
                                admin,
                                server,
                                grant.entitlementId(),
                                true,
                                "\"v0\"",
                                "admin-other"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var ended =
                entitlementGovernance.surrender(
                        member, server, grant.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(ended.state()).isEqualTo("VOLUNTARY_SURRENDER");
        assertThat(ended.endedAt()).isEqualTo(beforeGrant).isBefore(ended.createdAt());
        assertThat(ended.ending().emailStatus()).isNull();
        assertThat(applications.own(member, server).cooldownUntil()).isNull();
        clock.time = beforeGrant.plusSeconds(5);
        assertThat(
                        entitlementGovernance
                                .surrender(
                                        member,
                                        server,
                                        grant.entitlementId(),
                                        true,
                                        "\"v1\"",
                                        "repeat")
                                .endedAt())
                .isEqualTo(ended.endedAt());
    }

    @Test
    void administrativeSevenDayCooldownIsExactAndIsNotNewGrantAuthority() {
        UUID server = open();
        var grant = direct(admin, server, member, null, "reason", "remove-cooldown-key");
        entitlementGovernance.remove(
                admin, server, grant.entitlementId(), "reason", true, "\"v0\"", "remove");
        assertCode(
                () -> submit(member, server, "reason", "removed-blocked-key"),
                ApiErrorCode.APPLICATION_COOLDOWN);
        clock.advance(604799);
        member = relogin(member);
        assertCode(
                () -> submit(member, server, "reason", "removed-before-key"),
                ApiErrorCode.APPLICATION_COOLDOWN);
        clock.advance(1);
        submit(member, server, "reason", "removed-exact-key");
    }

    @Test
    void terminalEndingIsImmutableAndExpiredRecordsCannotBecomeAdministrativeRemoval() {
        UUID server = create(true);
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "short",
                        "ending-expiry-key");
        clock.advance(1);
        assertCode(
                () ->
                        entitlementGovernance.remove(
                                admin,
                                server,
                                grant.entitlementId(),
                                "too late",
                                true,
                                "\"v0\"",
                                "late"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(entitlementLifecycle.expireBatch(1)).isOne();
        assertThat(entitlementGovernanceMapper.ending(grant.entitlementId())).isNull();
        var next = direct(admin, server, member, null, "new", "ending-next-key");
        var ended =
                entitlementGovernance.remove(
                        admin, server, next.entitlementId(), "reason", true, "\"v0\"", "remove");
        assertThat(
                        entitlementGovernance
                                .remove(
                                        admin,
                                        server,
                                        next.entitlementId(),
                                        "not rewritten",
                                        true,
                                        "\"v1\"",
                                        "noop")
                                .ending())
                .isEqualTo(ended.ending());
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.whitelist_entitlement_endings SET reason='tampered'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void grantAndEndingHistoryArePrivateStableFactsWithStrongVersionChecks() {
        UUID server = create(true), foreign = create(true);
        var grant =
                direct(admin, server, member, null, "private grant reason", "private-direct-key");
        var first = entitlementGovernance.own(member, server, grant.entitlementId());
        assertThat(entitlementGovernance.own(member, server, grant.entitlementId()))
                .isEqualTo(first);
        assertCode(
                () -> entitlementGovernance.own(other, server, grant.entitlementId()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> entitlementGovernance.detail(admin, foreign, grant.entitlementId()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        entitlementGovernance.remove(
                                admin,
                                server,
                                grant.entitlementId(),
                                "reason",
                                true,
                                "\"v1\"",
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(
                        jdbc.sql(
                                        "SELECT string_agg(row_to_json(a)::text,'') FROM laslog.platform_audit_events a")
                                .query(String.class)
                                .single())
                .doesNotContain("private grant reason");
    }

    @Test
    void mandatoryDirectNoticeOrEndingChannelEvidenceFailureRollsBackAllFacts() {
        UUID server = create(true);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_governance_notice CHECK(kind<>'WHITELIST_ENTITLEMENT_CHANGED') NOT VALID")
                .update();
        try {
            assertCode(
                    () -> direct(admin, server, member, null, "reason", "failed-direct-key"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_governance_notice")
                    .update();
        }
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
        assertThat(entitlementGovernanceMapper.receipt(id(admin), server, "failed-direct-key"))
                .isNull();
        var grant = direct(admin, server, member, null, "reason", "ending-failure-key");
        jdbc.sql(
                        "ALTER TABLE laslog.whitelist_entitlement_endings ADD CONSTRAINT fixture_no_channel CHECK(email_status IS NULL) NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            entitlementGovernance.remove(
                                    admin,
                                    server,
                                    grant.entitlementId(),
                                    "reason",
                                    true,
                                    "\"v0\"",
                                    "channel-failure"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.whitelist_entitlement_endings DROP CONSTRAINT fixture_no_channel")
                    .update();
        }
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(entitlementGovernanceMapper.ending(grant.entitlementId())).isNull();
    }

    @Test
    void directSourceRequiresAttributionAndReceiptBindsActualGrantor() {
        UUID server = create(true);
        var forged =
                new WhitelistReviewMapper.Entitlement(
                        UUID.randomUUID(),
                        id(member),
                        server,
                        null,
                        "DIRECT_GRANT",
                        "MEMBER",
                        clock.instant(),
                        null,
                        "ACTIVE",
                        0,
                        null);
        assertThatThrownBy(() -> reviewMapper.insertEntitlement(forged))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        var grant = direct(admin, server, member, null, "reason", "receipt-owner-key");
        assertThatThrownBy(
                        () ->
                                entitlementGovernanceMapper.insertReceipt(
                                        id(other),
                                        server,
                                        "forged-actor-key",
                                        "a".repeat(64),
                                        grant.entitlementId(),
                                        clock.instant(),
                                        clock.instant().plusSeconds(86400)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void directMemberSourceParticipatesInSameServerRoleDemotionCleanup() {
        UUID server = create(true);
        management.assign(admin, server, id(member), null, "role", true, etag(server), "role");
        direct(admin, server, member, null, "reason", "direct-demotion-key");
        var impact = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
        accessGovernance.changeAccess(
                admin,
                id(member),
                "DEMOTE",
                "remove",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        assertThat(reviewMapper.activeFor(id(member))).isEmpty();
        assertThat(servers.activeFor(id(member))).isEmpty();
        assertThat(reviews.ownEntitlements(member, server).getFirst().state())
                .isEqualTo("MEMBERSHIP_REMOVAL");
    }

    @Test
    void removalCrossingEntitlementOrPasswordDeadlineDuringFinalNoticeRollsBack() throws Exception {
        UUID server = create(true);
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "short",
                        "remove-deadline-key");
        waitDuringGovernance(
                () ->
                        entitlementGovernance.remove(
                                admin,
                                server,
                                grant.entitlementId(),
                                "reason",
                                true,
                                "\"v0\"",
                                "wait"),
                1);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(entitlementGovernanceMapper.ending(grant.entitlementId())).isNull();
    }

    @Test
    void directGrantFinalNoticeSsoDeadlineRollsBackGrantReceiptAndSource() throws Exception {
        UUID server = create(true);
        waitDuringGovernance(
                () -> direct(admin, server, member, null, "reason", "direct-deadline-key"), 61);
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
        assertThat(entitlementGovernanceMapper.receipt(id(admin), server, "direct-deadline-key"))
                .isNull();
    }

    @Test
    void actualV24UpgradePreservesApprovedSourceAndAddsNoGovernanceSeed() throws Exception {
        String database = "governance_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("24")
                    .load()
                    .migrate();
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            var fixture = JdbcClient.create(source);
            UUID principal = UUID.randomUUID(),
                    server = UUID.randomUUID(),
                    rules = UUID.randomUUID(),
                    ack = UUID.randomUUID(),
                    app = UUID.randomUUID(),
                    entitlement = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:sub,false)")
                    .param("id", principal)
                    .param("sub", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved',now(),now())")
                    .param("id", server)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_revisions VALUES(:id,:server,1,'Preserved rules',:principal,now())")
                    .param("id", rules)
                    .param("server", server)
                    .param("principal", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_acceptances VALUES(:ack,:principal,:server,:rules,1,now(),'SELF_CONFIRMED')")
                    .param("ack", ack)
                    .param("principal", principal)
                    .param("server", server)
                    .param("rules", rules)
                    .update();
            new org.springframework.transaction.support.TransactionTemplate(
                            new org.springframework.jdbc.support.JdbcTransactionManager(source))
                    .execute(
                            status -> {
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_applications(application_id,principal_id,server_id,acceptance_id,rules_id,rules_version,statement,source,submitted_at,state,revision,ended_at,end_reason) VALUES(:app,:principal,:server,:ack,:rules,1,'Preserved statement','MEMBER_SELF',now(),'APPROVED',1,now(),'APPLICATION_APPROVED')")
                                        .param("app", app)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .param("ack", ack)
                                        .param("rules", rules)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_entitlements VALUES(:id,:principal,:server,:app,'APPLICATION_APPROVAL','MEMBER',now(),null,'ACTIVE',0,null)")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .param("app", app)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_application_reviews VALUES(:app,:principal,:server,'APPROVE',:principal,now(),'Preserved reason',true,:id)")
                                        .param("app", app)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .param("id", entitlement)
                                        .update();
                                return null;
                            });
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("25")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT state FROM laslog.whitelist_applications")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("APPROVED");
            assertThat(
                            fixture.sql("SELECT source FROM laslog.whitelist_entitlements")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("APPLICATION_APPROVAL");
            assertThat(
                            fixture.sql("SELECT note FROM laslog.whitelist_application_reviews")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("Preserved reason");
            for (String table :
                    List.of(
                            "whitelist_direct_grants",
                            "whitelist_direct_grant_receipts",
                            "whitelist_entitlement_endings",
                            "visitor_resource_domains"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void noRowGovernanceNoticeRollsBackDirectGrantAndManualEnding() {
        UUID server = create(true);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_governance_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        String trigger =
                "CREATE TRIGGER fixture_skip_governance_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_ENTITLEMENT_CHANGED') EXECUTE FUNCTION laslog.fixture_skip_governance_notice()";
        try {
            jdbc.sql(trigger).update();
            try {
                assertCode(
                        () -> direct(admin, server, member, null, "reason", "no-row-direct-key"),
                        ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            } finally {
                jdbc.sql(
                                "DROP TRIGGER fixture_skip_governance_notice ON laslog.platform_notification_outbox")
                        .update();
            }
            assertThat(reviewMapper.own(id(member), server)).isEmpty();
            assertThat(entitlementGovernanceMapper.receipt(id(admin), server, "no-row-direct-key"))
                    .isNull();
            var grant = direct(admin, server, member, null, "reason", "no-row-end-key");
            jdbc.sql(trigger).update();
            try {
                assertCode(
                        () ->
                                entitlementGovernance.remove(
                                        admin,
                                        server,
                                        grant.entitlementId(),
                                        "reason",
                                        true,
                                        "\"v0\"",
                                        "no-row"),
                        ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            } finally {
                jdbc.sql(
                                "DROP TRIGGER fixture_skip_governance_notice ON laslog.platform_notification_outbox")
                        .update();
            }
            assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
            assertThat(entitlementGovernanceMapper.ending(grant.entitlementId())).isNull();
        } finally {
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_governance_notice()").update();
        }
    }

    @Test
    void removalCrossingPasswordDeadlineInFinalSqlRollsBackEnding() throws Exception {
        UUID server = create(true);
        var grant = direct(admin, server, member, null, "reason", "password-deadline-key");
        clock.advance(898);
        waitDuringGovernance(
                () ->
                        entitlementGovernance.remove(
                                admin,
                                server,
                                grant.entitlementId(),
                                "reason",
                                true,
                                "\"v0\"",
                                "password-wait"),
                2);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(entitlementGovernanceMapper.ending(grant.entitlementId())).isNull();
    }

    @Test
    void directGrantCrossingScopedRoleDeadlineInFinalSqlRollsBackEveryFact() throws Exception {
        UUID server = create(true);
        management.assign(
                admin,
                server,
                id(other),
                clock.instant().plusSeconds(1),
                "scope",
                true,
                etag(server),
                "role");
        waitDuringGovernance(
                () -> direct(other, server, member, null, "reason", "role-deadline-key"), 1);
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
        assertThat(entitlementGovernanceMapper.receipt(id(other), server, "role-deadline-key"))
                .isNull();
    }

    @Test
    void surrenderDoesNotErasePriorAdministrativeRemovalCooldown() {
        UUID server = open();
        var old = direct(admin, server, member, null, "reason", "prior-cooldown-key");
        entitlementGovernance.remove(
                admin, server, old.entitlementId(), "reason", true, "\"v0\"", "remove");
        Instant until = applications.own(member, server).cooldownUntil();
        var next = direct(admin, server, member, null, "new source", "later-cooldown-key");
        entitlementGovernance.surrender(
                member, server, next.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(applications.own(member, server).cooldownUntil()).isEqualTo(until);
        assertCode(
                () -> submit(member, server, "reason", "prior-cooldown-submit"),
                ApiErrorCode.APPLICATION_COOLDOWN);
    }

    @Test
    void directReceiptExpiresAtExactlyTwentyFourHoursWithoutRevivingOriginalEntitlement() {
        UUID server = create(true);
        var grant = direct(admin, server, member, null, "reason", "receipt-expiry-key");
        clock.advance(86400);
        admin = relogin(admin);
        assertCode(
                () -> direct(admin, server, member, null, "reason", "receipt-expiry-key"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(reviewMapper.own(id(member), server)).hasSize(1);
    }

    @Test
    void extensionHistoryRedactsOnlyHumanReasonsAtTheExactDeadlineBeforeAndAfterPhysicalErasure() {
        UUID server = open();
        Instant expiry = clock.instant().plusSeconds(100);
        UUID source =
                direct(admin, server, member, expiry, "initial", "mixed-extension-seed")
                        .entitlementId();
        entitlementGovernance.extend(
                admin,
                server,
                source,
                expiry.plusSeconds(100),
                "human reason",
                true,
                "\"v0\"",
                "extend");
        var request = renew(member, server, source, "renew", "mixed-extension-renewal");
        reviewRenewal(admin, server, request.applicationId(), "APPROVE", null, null);
        entitlementGovernance.surrender(member, server, source, true, "\"v2\"", "surrender");
        var deadline = clock.instant().atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        textTime(deadline.minusSeconds(1));
        var before = entitlementGovernance.extensions(member, server, source, true);
        assertThat(before)
                .extracting(EntitlementGovernanceService.Extension::reason)
                .containsExactly("RENEWAL_APPROVAL", "human reason");
        clock.advance(1);
        var expired = entitlementGovernance.extensions(member, server, source, true);
        assertThat(expired.getFirst()).isEqualTo(before.getFirst());
        assertThat(expired.getLast().reason()).isNull();
        assertThat(expired.getLast().reasonExpired()).isTrue();
        assertThat(expired.getLast().extensionId()).isEqualTo(before.getLast().extensionId());
        assertThat(expired.getLast().revision()).isEqualTo(before.getLast().revision());
        assertThat(entitlementGovernance.extensions(admin, server, source, false))
                .isEqualTo(expired);
        businessRetention().reconcileStartup();
        assertThat(entitlementGovernance.extensions(member, server, source, true))
                .isEqualTo(expired);
    }

    @Test
    void joinedExtensionMetadataCannotCrossTimeInEitherDirectionDuringARead() {
        var projection = new org.las.log.platform.retention.BusinessTextProjection(metadata, clock);
        var at = clock.instant();
        assertCode(
                () ->
                        projection.current(
                                () -> {
                                    assertThat(projection.hidden(at.plusSeconds(5), true, false))
                                            .isFalse();
                                    assertThat(projection.hidden(at.plusSeconds(10), true, false))
                                            .isFalse();
                                    clock.advance(5);
                                    return "stale";
                                }),
                ApiErrorCode.STATE_CONFLICT);
        assertCode(
                () ->
                        projection.current(
                                () -> {
                                    clock.advance(10);
                                    assertThat(projection.hidden(at.plusSeconds(14), true, false))
                                            .isTrue();
                                    assertThat(projection.hidden(at.plusSeconds(9), true, false))
                                            .isTrue();
                                    clock.advance(-2);
                                    return "stale";
                                }),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void directExtensionKeepsOriginalSourceAndAttributionWithoutAdditionalPassword() {
        UUID server = create(true);
        Instant original = clock.instant().plusSeconds(100);
        var grant = direct(admin, server, member, original, "original reason", "extend-basic-key");
        clearPassword(admin);
        var result =
                entitlementGovernance.extend(
                        admin,
                        server,
                        grant.entitlementId(),
                        original.plusSeconds(100),
                        "extension reason",
                        true,
                        "\"v0\"",
                        "extend");
        assertThat(result.entitlementId()).isEqualTo(grant.entitlementId());
        assertThat(result.source()).isEqualTo("DIRECT_GRANT");
        assertThat(result.revision()).isEqualTo("1");
        assertThat(result.grant().reason()).isEqualTo("original reason");
        assertThat(result.expiresAt()).isEqualTo(original.plusSeconds(100));
        var history = entitlementGovernance.extensions(member, server, grant.entitlementId(), true);
        assertThat(history).hasSize(1);
        assertThat(history.getFirst().previousExpiresAt()).isEqualTo(original);
        assertThat(history.getFirst().reason()).isEqualTo("extension reason");
        assertThat(applicationMapper.own(id(member), server)).isEmpty();
    }

    @Test
    void effectiveFiniteEntitlementMayBecomeIndefiniteButNeverShortenOrExtendIndefinite() {
        UUID server = create(true);
        Instant expiry = clock.instant().plusSeconds(100);
        var grant = direct(admin, server, member, expiry, "reason", "extend-indefinite-key");
        for (Instant invalid : List.of(expiry, expiry.minusSeconds(1)))
            assertCode(
                    () ->
                            entitlementGovernance.extend(
                                    admin,
                                    server,
                                    grant.entitlementId(),
                                    invalid,
                                    "reason",
                                    true,
                                    "\"v0\"",
                                    "shorten"),
                    ApiErrorCode.STATE_CONFLICT);
        var extended =
                entitlementGovernance.extend(
                        admin,
                        server,
                        grant.entitlementId(),
                        null,
                        "indefinite",
                        true,
                        "\"v0\"",
                        "extend");
        assertThat(extended.expiresAt()).isNull();
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                grant.entitlementId(),
                                null,
                                "again",
                                true,
                                "\"v1\"",
                                "again"),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void extendingApprovedEntitlementNeverRewritesApprovalOrApplicationSource() {
        UUID server = open();
        var app = submit(member, server, "reason", "extend-approved-key");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                "approved note",
                clock.instant().plusSeconds(100),
                true,
                "\"v0\"",
                "approve");
        UUID id = reviewMapper.review(app.applicationId()).entitlementId();
        var original = applications.detail(member, server, app.applicationId());
        entitlementGovernance.extend(admin, server, id, null, "extend", true, "\"v0\"", "extend");
        assertThat(applications.detail(member, server, app.applicationId())).isEqualTo(original);
        assertThat(entitlementGovernance.own(member, server, id).applicationId())
                .isEqualTo(app.applicationId());
    }

    @Test
    void extensionRequiresActualScopeCurrentEligibleTargetAndStrongVersion() {
        UUID server = create(true), foreign = create(true);
        management.assign(admin, server, id(other), null, "scope", true, etag(server), "scope");
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "extend-scope-key");
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                member,
                                server,
                                grant.entitlementId(),
                                null,
                                "wrong",
                                true,
                                "\"v0\"",
                                "wrong"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                other,
                                foreign,
                                grant.entitlementId(),
                                null,
                                "wrong",
                                true,
                                "\"v0\"",
                                "wrong"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                other,
                                server,
                                grant.entitlementId(),
                                null,
                                "reason",
                                true,
                                "\"v1\"",
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        governance.accessState(id(member), true, true);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                other,
                                server,
                                grant.entitlementId(),
                                null,
                                "reason",
                                true,
                                "\"v0\"",
                                "suspended"),
                ApiErrorCode.STATE_CONFLICT);
        governance.accessState(id(member), true, false);
        assertThat(
                        entitlementGovernance
                                .extend(
                                        other,
                                        server,
                                        grant.entitlementId(),
                                        null,
                                        "reason",
                                        true,
                                        "\"v0\"",
                                        "scope")
                                .expiresAt())
                .isNull();
    }

    @Test
    void expiredRemovedOrSurrenderedEntitlementCannotBeRevivedByExtension() {
        UUID server = create(true);
        var old =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "extend-expired-key");
        clock.advance(1);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                old.entitlementId(),
                                null,
                                "late",
                                true,
                                "\"v0\"",
                                "late"),
                ApiErrorCode.STATE_CONFLICT);
        entitlementLifecycle.expireBatch(1);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                old.entitlementId(),
                                null,
                                "late",
                                true,
                                "\"v1\"",
                                "late"),
                ApiErrorCode.STATE_CONFLICT);
        var next =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "extend-ended-key");
        entitlementGovernance.surrender(
                member, server, next.entitlementId(), true, "\"v0\"", "surrender");
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                next.entitlementId(),
                                null,
                                "late",
                                true,
                                "\"v1\"",
                                "late"),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void extensionEvidenceIsAppendOnlyAndUnjustifiedExpiryWritesRollback() {
        UUID server = create(true);
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "extend-evidence-key");
        assertThatThrownBy(() -> entitlementGovernanceMapper.extend(grant.entitlementId(), null))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        entitlementGovernance.extend(
                admin,
                server,
                grant.entitlementId(),
                null,
                "private extension",
                true,
                "\"v0\"",
                "extend");
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.whitelist_entitlement_extensions SET reason='tamper'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(
                        jdbc.sql(
                                        "SELECT string_agg(row_to_json(a)::text,'') FROM laslog.platform_audit_events a")
                                .query(String.class)
                                .single())
                .doesNotContain("private extension");
        assertCode(
                () -> entitlementGovernance.extensions(other, server, grant.entitlementId(), true),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void concurrentSameVersionExtensionsHaveOnlyOneWinner() throws Exception {
        UUID server = create(true);
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "extend-race-key");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> command =
                    () -> {
                        start.await();
                        try {
                            entitlementGovernance.extend(
                                    admin,
                                    server,
                                    grant.entitlementId(),
                                    null,
                                    "reason",
                                    true,
                                    "\"v0\"",
                                    "race");
                            return true;
                        } catch (ApiException denied) {
                            return false;
                        }
                    };
            var a = executor.submit(command);
            var b = executor.submit(command);
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .hasSize(1);
    }

    @Test
    void extensionPastOriginalExpiryDuringFinalSqlRollsBackExpiryHistoryAndRevision()
            throws Exception {
        UUID server = create(true);
        Instant expiry = clock.instant().plusSeconds(1);
        var grant = direct(admin, server, member, expiry, "reason", "extend-deadline-key");
        waitDuringGovernance(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                grant.entitlementId(),
                                null,
                                "reason",
                                true,
                                "\"v0\"",
                                "wait"),
                1);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).expiresAt()).isEqualTo(expiry);
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .isEmpty();
    }

    @Test
    void cooldownEndingRequiresPlatformAuthorityPasswordDigestAndVersion() {
        UUID server = open();
        var app = submit(member, server, "reason", "cooldown-password-key");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        management.assign(admin, server, id(other), null, "scope", true, etag(server), "scope");
        assertCode(
                () -> cooldowns.inspect(other, server, id(member)),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var checked = cooldowns.inspect(admin, server, id(member));
        clearPassword(admin);
        assertCode(() -> endCooldown(admin, checked), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        assertCode(
                () ->
                        cooldowns.end(
                                admin,
                                server,
                                id(member),
                                "reason",
                                true,
                                "\"v0\"",
                                checked.impactDigest(),
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertCode(
                () ->
                        cooldowns.end(
                                admin,
                                server,
                                id(member),
                                "reason",
                                true,
                                etag(server),
                                "a".repeat(64),
                                "digest"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(endCooldown(admin, checked).endedSources()).isOne();
        assertThat(applications.own(member, server).cooldownUntil()).isNull();
        assertThat(applications.detail(member, server, app.applicationId()).state())
                .isEqualTo("WITHDRAWN");
    }

    @Test
    void cooldownOverrideWaivesOnlyInspectedSourcesNotNewEqualTimestampSources() {
        UUID server = open();
        var first = submit(member, server, "reason", "cooldown-first-key");
        applications.withdraw(member, server, first.applicationId(), true, "\"v0\"", "withdraw");
        endCooldown(admin, cooldowns.inspect(admin, server, id(member)));
        var second = submit(member, server, "reason", "cooldown-second-key");
        applications.withdraw(member, server, second.applicationId(), true, "\"v0\"", "withdraw");
        assertThat(applicationMapper.get(first.applicationId()).endedAt())
                .isEqualTo(applicationMapper.get(second.applicationId()).endedAt());
        var remaining = cooldowns.inspect(admin, server, id(member));
        assertThat(remaining.sources())
                .extracting(WhitelistCooldown.CooldownSource::sourceId)
                .containsExactly(second.applicationId());
        assertCode(
                () -> submit(member, server, "blocked", "cooldown-third-key"),
                ApiErrorCode.APPLICATION_COOLDOWN);
    }

    @Test
    void administrativeRemovalAndRejectionSourcesCanBeEndedWithoutRewritingHistory() {
        UUID server = open();
        var app = submit(member, server, "reason", "cooldown-reject-key");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "REJECT",
                "reason",
                null,
                true,
                "\"v0\"",
                "reject");
        var grant = direct(admin, server, member, null, "reason", "cooldown-remove-key");
        entitlementGovernance.remove(
                admin, server, grant.entitlementId(), "reason", true, "\"v0\"", "remove");
        var checked = cooldowns.inspect(admin, server, id(member));
        assertThat(checked.sources()).hasSize(2);
        assertThat(endCooldown(admin, checked).endedSources()).isEqualTo(2);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("REJECTED");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state())
                .isEqualTo("ADMINISTRATIVE_REMOVAL");
        assertThat(applications.own(member, server).cooldownUntil()).isNull();
        submit(member, server, "new", "cooldown-cleared-key");
    }

    @Test
    void emptyOrExpiredCooldownCannotBeEndedAndOtherLoginCannotReusePassword() {
        UUID server = open();
        assertCode(
                () -> endCooldown(admin, cooldowns.inspect(admin, server, id(member))),
                ApiErrorCode.STATE_CONFLICT);
        var app = submit(member, server, "reason", "cooldown-expiry-key");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        var checked = cooldowns.inspect(admin, server, id(member));
        assertCode(
                () -> endCooldown(relogin(admin), checked),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        clock.advance(86400);
        admin = relogin(admin);
        recent(admin);
        assertCode(() -> endCooldown(admin, checked), ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void missingRequiredExtensionNoticeRollsBackExtensionAndEvidence() {
        UUID server = create(true);
        Instant expiry = clock.instant().plusSeconds(100);
        var grant = direct(admin, server, member, expiry, "reason", "extend-no-row-key");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_extension_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_extension_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_ENTITLEMENT_CHANGED') EXECUTE FUNCTION laslog.fixture_skip_extension_notice()")
                .update();
        try {
            assertCode(
                    () ->
                            entitlementGovernance.extend(
                                    admin,
                                    server,
                                    grant.entitlementId(),
                                    null,
                                    "reason",
                                    true,
                                    "\"v0\"",
                                    "no-row"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_extension_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_extension_notice()").update();
        }
        assertThat(reviewMapper.entitlement(grant.entitlementId()).expiresAt()).isEqualTo(expiry);
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .isEmpty();
    }

    @Test
    void missingRequiredCooldownNoticeRollsBackWaiverAndRevisions() {
        UUID server = open();
        var app = submit(member, server, "reason", "cooldown-no-row-key");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        var checked = cooldowns.inspect(admin, server, id(member));
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_cooldown_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_cooldown_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_COOLDOWN_ENDED') EXECUTE FUNCTION laslog.fixture_skip_cooldown_notice()")
                .update();
        try {
            assertCode(
                    () -> endCooldown(admin, checked),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_cooldown_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_cooldown_notice()").update();
        }
        assertThat(cooldowns.inspect(admin, server, id(member))).isEqualTo(checked);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_cooldown_overrides")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void extendedMemberSourceStillEndsOnDemotionTogetherWithOverlappingServerRole() {
        UUID server = create(true);
        management.assign(admin, server, id(member), null, "role", true, etag(server), "role");
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "extend-demote-key");
        entitlementGovernance.extend(
                admin, server, grant.entitlementId(), null, "indefinite", true, "\"v0\"", "extend");
        var impact = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
        accessGovernance.changeAccess(
                admin,
                id(member),
                "DEMOTE",
                "reason",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state())
                .isEqualTo("MEMBERSHIP_REMOVAL");
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .hasSize(1);
        assertThat(servers.activeFor(id(member))).isEmpty();
    }

    @Test
    void actualV25UpgradePreservesDirectAttributionAndExpiryWithoutExtensionOrOverrideSeeds()
            throws Exception {
        String database = "extension_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("25")
                    .load()
                    .migrate();
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            var fixture = JdbcClient.create(source);
            UUID principal = UUID.randomUUID(),
                    server = UUID.randomUUID(),
                    entitlement = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:subject,false)")
                    .param("id", principal)
                    .param("subject", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved',now(),now())")
                    .param("id", server)
                    .update();
            new org.springframework.transaction.support.TransactionTemplate(
                            new org.springframework.jdbc.support.JdbcTransactionManager(source))
                    .execute(
                            status -> {
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_entitlements VALUES(:id,:principal,:server,null,'DIRECT_GRANT','MEMBER',now(),now()+interval '1 hour','ACTIVE',0,null)")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_direct_grants VALUES(:id,:principal,:server,:principal,'Preserved source',true,now())")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                return null;
                            });
            var before =
                    fixture.sql("SELECT row_to_json(e)::text FROM laslog.whitelist_entitlements e")
                            .query(String.class)
                            .single();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("26")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT row_to_json(e)::text FROM laslog.whitelist_entitlements e")
                                    .query(String.class)
                                    .single())
                    .isEqualTo(before);
            assertThat(
                            fixture.sql("SELECT reason FROM laslog.whitelist_direct_grants")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("Preserved source");
            for (String table :
                    List.of(
                            "whitelist_entitlement_extensions",
                            "whitelist_cooldown_overrides",
                            "whitelist_cooldown_override_sources",
                            "visitor_resource_domains"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void extensionRoleAndTargetSsoDeadlinesDuringFinalSqlRollBack() throws Exception {
        UUID server = create(true);
        management.assign(
                admin,
                server,
                id(other),
                clock.instant().plusSeconds(1),
                "scope",
                true,
                etag(server),
                "role");
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "extension-role-wait-key");
        waitDuringGovernance(
                () ->
                        entitlementGovernance.extend(
                                other,
                                server,
                                grant.entitlementId(),
                                null,
                                "reason",
                                true,
                                "\"v0\"",
                                "role-wait"),
                1);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isZero();
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .isEmpty();
        waitDuringGovernance(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                grant.entitlementId(),
                                null,
                                "reason",
                                true,
                                "\"v0\"",
                                "sso-wait"),
                61);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isZero();
    }

    @Test
    void cooldownFinalSqlCrossingPasswordDeadlineRollsBackWaiver() throws Exception {
        UUID server = open();
        var app = submit(member, server, "reason", "cooldown-password-wait-key");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        var checked = cooldowns.inspect(admin, server, id(member));
        clock.advance(898);
        waitDuringCooldown(() -> endCooldown(admin, checked), 2);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_cooldown_override_sources")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(applications.own(member, server).cooldownUntil())
                .isEqualTo(checked.cooldownUntil());
    }

    @Test
    void cooldownFinalSqlCrossingSourceExpiryRollsBackWaiver() throws Exception {
        UUID server = open();
        var app = submit(member, server, "reason", "cooldown-source-wait-key");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        clock.advance(86399);
        admin = relogin(admin);
        member = relogin(member);
        recent(admin);
        var checked = cooldowns.inspect(admin, server, id(member));
        waitDuringCooldown(() -> endCooldown(admin, checked), 1);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_cooldown_overrides")
                                .query(Long.class)
                                .single())
                .isZero();
        assertThat(applications.own(member, server).cooldownUntil()).isNull();
    }

    @Test
    void concurrentCooldownEndingCannotDoubleWaiveAndSourceHistoryRemainsImmutable()
            throws Exception {
        UUID server = open();
        var app = submit(member, server, "reason", "cooldown-race-key");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        var checked = cooldowns.inspect(admin, server, id(member));
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> command =
                    () -> {
                        start.await();
                        try {
                            endCooldown(admin, checked);
                            return true;
                        } catch (ApiException denied) {
                            return false;
                        }
                    };
            var a = executor.submit(command);
            var b = executor.submit(command);
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_cooldown_override_sources")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.whitelist_cooldown_override_sources SET kind='REJECTION'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void extensionHistoryKeepsEveryVersionAndWorkerHonorsLatestExpiry() {
        UUID server = create(true);
        Instant first = clock.instant().plusSeconds(1),
                second = clock.instant().plusSeconds(2),
                third = clock.instant().plusSeconds(3);
        var grant = direct(admin, server, member, first, "reason", "extension-sequence-key");
        entitlementGovernance.extend(
                admin, server, grant.entitlementId(), second, "second", true, "\"v0\"", "second");
        entitlementGovernance.extend(
                admin, server, grant.entitlementId(), third, "third", true, "\"v1\"", "third");
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .extracting(EntitlementGovernanceService.Extension::revision)
                .containsExactly("2", "1");
        clock.advance(1);
        assertThat(entitlementLifecycle.expireBatch(10)).isZero();
        clock.advance(2);
        assertThat(entitlementLifecycle.expireBatch(10)).isOne();
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("EXPIRED");
    }

    @Test
    void cooldownSourceOwnershipAndRequiredEvidenceCannotBeForged() {
        UUID server = open();
        var app = submit(member, server, "reason", "cooldown-forged-key");
        applications.withdraw(member, server, app.applicationId(), true, "\"v0\"", "withdraw");
        assertThatThrownBy(
                        () ->
                                entitlementGovernanceMapper.insertOverride(
                                        UUID.randomUUID(),
                                        id(member),
                                        server,
                                        id(admin),
                                        "a".repeat(64),
                                        "reason",
                                        clock.instant()))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        var source = cooldowns.inspect(admin, server, id(member)).sources().getFirst();
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactions);
        assertThatThrownBy(
                        () ->
                                tx.execute(
                                        status -> {
                                            UUID event = UUID.randomUUID();
                                            entitlementGovernanceMapper.insertOverride(
                                                    event,
                                                    id(other),
                                                    server,
                                                    id(admin),
                                                    "a".repeat(64),
                                                    "reason",
                                                    clock.instant());
                                            entitlementGovernanceMapper.insertOverrideSources(
                                                    event, id(other), server, List.of(source));
                                            return null;
                                        }))
                .hasRootCauseInstanceOf(java.sql.SQLException.class);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.whitelist_cooldown_override_sources")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void renewalWindowOpensAtExactlyThirtyAbsoluteDaysAndRequiresCurrentRulesIntakeAndVersion() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(30 * 86400L + 1),
                        "reason",
                        "renew-window-key");
        assertCode(
                () -> renew(member, server, grant.entitlementId(), "early", "renew-too-early"),
                ApiErrorCode.STATE_CONFLICT);
        clock.advance(1);
        var candidate = applications.own(member, server).renewalCandidates().getFirst();
        assertThat(candidate.windowOpensAt()).isEqualTo(clock.instant());
        var result =
                renew(member, server, grant.entitlementId(), "renew statement", "renew-exact-key");
        assertThat(
                        applications
                                .detail(member, server, result.applicationId())
                                .renewal()
                                .entitlementId())
                .isEqualTo(grant.entitlementId());
        assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isZero();
        assertCode(
                () ->
                        renew(
                                member,
                                server,
                                grant.entitlementId(),
                                "duplicate",
                                "renew-duplicate-key"),
                ApiErrorCode.APPLICATION_ALREADY_PENDING);
    }

    @Test
    void renewalBeforeExpiryExtendsOriginalDirectSourceAndRecordsImmutableOutcome() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "original reason",
                        "renew-direct-key");
        var app = renew(member, server, grant.entitlementId(), "renew", "renew-direct-app");
        var result = reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null);
        assertThat(result.application().renewalOutcome().mode()).isEqualTo("EXTENDED");
        assertThat(result.application().review().entitlementId()).isEqualTo(grant.entitlementId());
        assertThat(reviewMapper.entitlement(grant.entitlementId()).source())
                .isEqualTo("DIRECT_GRANT");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).expiresAt()).isNull();
        assertThat(
                        entitlementGovernance
                                .own(member, server, grant.entitlementId())
                                .grant()
                                .reason())
                .isEqualTo("original reason");
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .hasSize(1);
    }

    @Test
    void renewalAfterNaturalExpiryCreatesNewEntitlementAndNeverRevivesOldRecord() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "renew-expired-key");
        var app = renew(member, server, grant.entitlementId(), "renew", "renew-expired-app");
        clock.advance(1);
        var result = reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null);
        assertThat(result.application().renewalOutcome().mode()).isEqualTo("REPLACED");
        UUID replacement = result.application().review().entitlementId();
        assertThat(replacement).isNotEqualTo(grant.entitlementId());
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("EXPIRED");
        assertThat(reviewMapper.entitlement(replacement).source())
                .isEqualTo("APPLICATION_APPROVAL");
        assertThat(reviewMapper.entitlement(replacement).applicationId())
                .isEqualTo(app.applicationId());
        assertThat(reviewMapper.own(id(member), server)).hasSize(2);
    }

    @Test
    void renewalRejectAndWithdrawDoNotShortenExistingExpiryAndShareCooldownWaiver() {
        UUID server = open();
        Instant expiry = clock.instant().plusSeconds(1000);
        var grant = direct(admin, server, member, expiry, "reason", "renew-cooldown-key");
        var first = renew(member, server, grant.entitlementId(), "renew", "renew-withdraw-key");
        applications.withdraw(member, server, first.applicationId(), true, "\"v0\"", "withdraw");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).expiresAt()).isEqualTo(expiry);
        assertCode(
                () ->
                        renew(
                                member,
                                server,
                                grant.entitlementId(),
                                "blocked",
                                "renew-withdraw-blocked"),
                ApiErrorCode.APPLICATION_COOLDOWN);
        endCooldown(admin, cooldowns.inspect(admin, server, id(member)));
        var second = renew(member, server, grant.entitlementId(), "renew", "renew-reject-key");
        reviewRenewal(admin, server, second.applicationId(), "REJECT", "not ready", null);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).expiresAt()).isEqualTo(expiry);
        assertThat(applications.own(member, server).cooldownUntil())
                .isEqualTo(clock.instant().plusSeconds(7 * 86400L));
    }

    @Test
    void administrativeRemovalAndVoluntarySurrenderClosePendingRenewalsAtomically() {
        UUID server = open();
        var first =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-remove-key");
        var app = renew(member, server, first.entitlementId(), "renew", "renew-remove-app");
        entitlementGovernance.remove(
                admin, server, first.entitlementId(), "reason", true, "\"v0\"", "remove");
        assertThat(applicationMapper.get(app.applicationId()).endReason())
                .isEqualTo("ENTITLEMENT_ENDED");
        assertThat(applications.own(member, server).cooldownUntil())
                .isEqualTo(clock.instant().plusSeconds(7 * 86400L));
        endCooldown(admin, cooldowns.inspect(admin, server, id(member)));
        var next =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-surrender-key");
        var second = renew(member, server, next.entitlementId(), "renew", "renew-surrender-app");
        entitlementGovernance.surrender(
                member, server, next.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(applicationMapper.get(second.applicationId()).state()).isEqualTo("CLOSED");
        assertThat(applications.own(member, server).cooldownUntil()).isNull();
        assertThat(applicationMapper.renewalOutcome(second.applicationId())).isNull();
    }

    @Test
    void failedRenewalClosureRollsBackEntitlementEndingAndEndingEvidence() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-close-rollback");
        var app = renew(member, server, grant.entitlementId(), "renew", "renew-close-rollback-app");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_renewal_close CHECK(kind<>'WHITELIST_APPLICATION_ENDED') NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            entitlementGovernance.surrender(
                                    member,
                                    server,
                                    grant.entitlementId(),
                                    true,
                                    "\"v0\"",
                                    "surrender"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_renewal_close")
                    .update();
        }
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(entitlementGovernanceMapper.ending(grant.entitlementId())).isNull();
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
    }

    @Test
    void directExtensionChangesRenewalReviewVersionAndCannotBeSilentlyOverwritten() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-extension-key");
        var app = renew(member, server, grant.entitlementId(), "renew", "renew-extension-app");
        entitlementGovernance.extend(
                admin,
                server,
                grant.entitlementId(),
                clock.instant().plusSeconds(200),
                "direct",
                true,
                "\"v0\"",
                "extend");
        assertCode(
                () ->
                        reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                null,
                                null,
                                true,
                                "\"v0\"",
                                "0",
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertCode(
                () ->
                        reviewRenewal(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                null,
                                clock.instant().plusSeconds(150)),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(
                        reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null)
                                .application()
                                .renewalOutcome()
                                .revision())
                .isEqualTo("2");
    }

    @Test
    void renewalReceiptIsHistoricalAfterApprovalAndCannotCollideWithInitialSubmission() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-replay-grant");
        var app = renew(member, server, grant.entitlementId(), "renew", "renew-replay-key");
        reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null);
        var rule = servers.get(server);
        var replay =
                applications.renew(
                        member,
                        server,
                        grant.entitlementId(),
                        "renew",
                        rule.rulesId(),
                        Long.toString(rule.rulesVersion()),
                        "0",
                        true,
                        etag(server),
                        "renew-replay-key",
                        "replay");
        assertThat(replay.applicationId()).isEqualTo(app.applicationId());
        assertThat(replay.repeated()).isTrue();
        assertCode(
                () -> submit(member, server, "renew", "renew-replay-key"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .hasSize(1);
    }

    @Test
    void renewalSubmissionRefusesForeignIndefinitePausedUnacceptedAndExpiredSources() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "renew-validation-key");
        assertCode(
                () -> renew(other, server, grant.entitlementId(), "foreign", "renew-foreign-key"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        management.intake(admin, server, "PAUSED", "pause", true, etag(server), "pause");
        assertCode(
                () -> renew(member, server, grant.entitlementId(), "paused", "renew-paused-key"),
                ApiErrorCode.APPLICATION_INTAKE_PAUSED);
        management.intake(admin, server, "OPEN", "open", true, etag(server), "open");
        management.rules(admin, server, "new rule", true, etag(server), "new-rule");
        assertCode(
                () -> renew(member, server, grant.entitlementId(), "rule", "renew-rule-key"),
                ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
        accept(member, server);
        clock.advance(1);
        assertCode(
                () -> renew(member, server, grant.entitlementId(), "expired", "renew-late-key"),
                ApiErrorCode.STATE_CONFLICT);
        var indefinite = direct(admin, server, other, null, "reason", "renew-indefinite-key");
        accept(other, server);
        assertCode(
                () ->
                        renew(
                                other,
                                server,
                                indefinite.entitlementId(),
                                "indefinite",
                                "renew-indefinite-app"),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void renewalBeforeExpiryCrossingOriginalDeadlineInFinalSqlRollsBack() throws Exception {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "renew-final-expiry-key");
        var app = renew(member, server, grant.entitlementId(), "renew", "renew-final-expiry-app");
        waitDuringReview(admin, server, app.applicationId(), 1, ApiException.class);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(applicationMapper.renewalOutcome(app.applicationId())).isNull();
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .isEmpty();
    }

    @Test
    void renewalDemotionClosesPendingAndEndsOverlappingEntitlementAndServerRole() {
        UUID server = open();
        management.assign(admin, server, id(member), null, "role", true, etag(server), "role");
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-demote-key");
        var app = renew(member, server, grant.entitlementId(), "renew", "renew-demote-app");
        var impact = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
        accessGovernance.changeAccess(
                admin,
                id(member),
                "DEMOTE",
                "reason",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        assertThat(applicationMapper.get(app.applicationId()).endReason())
                .isEqualTo("MEMBERSHIP_REMOVAL");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state())
                .isEqualTo("MEMBERSHIP_REMOVAL");
        assertThat(servers.activeFor(id(member))).isEmpty();
    }

    @Test
    void
            renewalAfterWorkerExpiryRequiresCurrentOriginalVersionAndKeepsOriginalApplicationOutcome() {
        UUID server = open();
        var initial = submit(member, server, "initial", "renew-approved-initial");
        reviews.decide(
                admin,
                server,
                initial.applicationId(),
                "APPROVE",
                null,
                clock.instant().plusSeconds(1),
                true,
                "\"v0\"",
                "approve");
        UUID original = reviewMapper.review(initial.applicationId()).entitlementId();
        var app = renew(member, server, original, "renew", "renew-approved-next");
        clock.advance(1);
        entitlementLifecycle.expireBatch(10);
        assertCode(
                () ->
                        reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                null,
                                null,
                                true,
                                "\"v0\"",
                                "0",
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(
                        reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null)
                                .application()
                                .renewalOutcome()
                                .mode())
                .isEqualTo("REPLACED");
        assertThat(applicationMapper.get(initial.applicationId()).state()).isEqualTo("APPROVED");
    }

    @Test
    void concurrentRenewalSubmissionsShareOnePendingRecordAndHistoricalReceipt() throws Exception {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-submit-race-grant");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<WhitelistApplicationService.Submitted> work =
                    () -> {
                        start.await();
                        return renew(
                                member,
                                server,
                                grant.entitlementId(),
                                "reason",
                                "renew-shared-key");
                    };
            var a = executor.submit(work);
            var b = executor.submit(work);
            start.countDown();
            assertThat(a.get(15, TimeUnit.SECONDS).applicationId())
                    .isEqualTo(b.get(15, TimeUnit.SECONDS).applicationId());
        }
        assertThat(applicationMapper.own(id(member), server)).hasSize(1);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isZero();
    }

    @Test
    void concurrentRenewalApproveRejectAndWithdrawalHaveOneImmutableWinner() throws Exception {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-terminal-race-grant");
        var app = renew(member, server, grant.entitlementId(), "reason", "renew-terminal-race-app");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(3)) {
            var a =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    return reviewRenewal(
                                                    admin,
                                                    server,
                                                    app.applicationId(),
                                                    "APPROVE",
                                                    null,
                                                    null)
                                            .application()
                                            .state();
                                } catch (ApiException conflict) {
                                    return "CONFLICT";
                                }
                            });
            var b =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    return reviewRenewal(
                                                    admin,
                                                    server,
                                                    app.applicationId(),
                                                    "REJECT",
                                                    "reason",
                                                    null)
                                            .application()
                                            .state();
                                } catch (ApiException conflict) {
                                    return "CONFLICT";
                                }
                            });
            var c =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    return applications
                                            .withdraw(
                                                    member,
                                                    server,
                                                    app.applicationId(),
                                                    true,
                                                    "\"v0\"",
                                                    "withdraw")
                                            .state();
                                } catch (ApiException conflict) {
                                    return "CONFLICT";
                                }
                            });
            start.countDown();
            a.get(15, TimeUnit.SECONDS);
            b.get(15, TimeUnit.SECONDS);
            c.get(15, TimeUnit.SECONDS);
        }
        var row = applicationMapper.get(app.applicationId());
        assertThat(row.state()).isIn("APPROVED", "REJECTED", "WITHDRAWN");
        assertThat(row.revision()).isOne();
        if (row.state().equals("APPROVED")) {
            assertThat(applicationMapper.renewalOutcome(app.applicationId()).mode())
                    .isEqualTo("EXTENDED");
            assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isOne();
        } else {
            assertThat(applicationMapper.renewalOutcome(app.applicationId())).isNull();
            assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isZero();
        }
    }

    @Test
    void renewalApprovalRequiredNoticeNoRowRollsBackApplicationOutcomeAndExtension() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-no-row-grant");
        var app =
                renew(member, server, grant.entitlementId(), "private renewal", "renew-no-row-app");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_renewal_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_renewal_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_APPLICATION_REVIEWED') EXECUTE FUNCTION laslog.fixture_skip_renewal_notice()")
                .update();
        try {
            assertCode(
                    () ->
                            reviewRenewal(
                                    admin,
                                    server,
                                    app.applicationId(),
                                    "APPROVE",
                                    "private review",
                                    null),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_renewal_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_renewal_notice()").update();
        }
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(applicationMapper.renewalOutcome(app.applicationId())).isNull();
        assertThat(reviewMapper.review(app.applicationId())).isNull();
        assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isZero();
        assertThat(entitlementGovernance.extensions(member, server, grant.entitlementId(), true))
                .isEmpty();
    }

    @Test
    void renewalReplacementRequiredNoticeFailureRollsBackExpiryAndNewEntitlement() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "renew-replacement-rollback-grant");
        var app =
                renew(
                        member,
                        server,
                        grant.entitlementId(),
                        "reason",
                        "renew-replacement-rollback-app");
        clock.advance(1);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_renewal_approval CHECK(kind<>'WHITELIST_APPLICATION_REVIEWED') NOT VALID")
                .update();
        try {
            assertCode(
                    () -> reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_renewal_approval")
                    .update();
        }
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(reviewMapper.own(id(member), server)).hasSize(1);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(applicationMapper.renewalOutcome(app.applicationId())).isNull();
    }

    @Test
    void renewalSubmissionCrossingOriginalExpiryDuringFinalNoticeRollsBackReceipt()
            throws Exception {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "renew-submit-deadline-grant");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_renewal_submit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170027); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_renewal_submit AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_APPLICATION_SUBMITTED') EXECUTE FUNCTION laslog.fixture_wait_renewal_submit()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170027)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var result =
                        executor.submit(
                                () ->
                                        renew(
                                                member,
                                                server,
                                                grant.entitlementId(),
                                                "reason",
                                                "renew-submit-deadline-app"));
                try {
                    waitFor("%INSERT INTO laslog.platform_notification_outbox%");
                    clock.advance(1);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> result.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_wait_renewal_submit ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_renewal_submit()").update();
        }
        assertThat(applicationMapper.own(id(member), server)).isEmpty();
        assertThat(applicationMapper.receipt(id(member), server, "renew-submit-deadline-app"))
                .isNull();
    }

    @Test
    void renewalApprovalCrossingScopedRoleOrSsoFreshnessRollsBack() throws Exception {
        UUID server = open();
        management.assign(
                admin,
                server,
                id(other),
                clock.instant().plusSeconds(1),
                "scope",
                true,
                etag(server),
                "scope");
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1000),
                        "reason",
                        "renew-role-deadline-grant");
        var app = renew(member, server, grant.entitlementId(), "reason", "renew-role-deadline-app");
        waitDuringReview(other, server, app.applicationId(), 1, ApiException.class);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        waitDuringReview(
                admin, server, app.applicationId(), 61, SsoStateUnavailableException.class);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(applicationMapper.renewalOutcome(app.applicationId())).isNull();
    }

    @Test
    void renewalOutcomeRequiresItsOwnExtensionAndAppendOnlyEvidence() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "reason",
                        "renew-integrity-grant");
        var app = renew(member, server, grant.entitlementId(), "reason", "renew-integrity-app");
        assertThatThrownBy(
                        () ->
                                applicationMapper.insertRenewalOutcome(
                                        new WhitelistApplicationMapper.RenewalOutcome(
                                                app.applicationId(),
                                                id(member),
                                                server,
                                                grant.entitlementId(),
                                                grant.entitlementId(),
                                                "EXTENDED",
                                                1,
                                                null)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.whitelist_renewal_outcomes SET mode='REPLACED'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(
                        jdbc.sql(
                                        "SELECT renewal_application_id FROM laslog.whitelist_entitlement_extensions")
                                .query(UUID.class)
                                .single())
                .isEqualTo(app.applicationId());
    }

    @Test
    void selfRenewalRequiresApprovalReasonAndTerminalReplayDoesNotExtendAgain() {
        UUID server = open();
        accept(admin, server);
        var grant =
                direct(
                        admin,
                        server,
                        admin,
                        clock.instant().plusSeconds(100),
                        "self grant",
                        "renew-self-grant");
        var app = renew(admin, server, grant.entitlementId(), "reason", "renew-self-app");
        assertCode(
                () -> reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null),
                ApiErrorCode.INVALID_REQUEST);
        var first =
                reviewRenewal(admin, server, app.applicationId(), "APPROVE", "self renewal", null);
        var repeated =
                reviewRenewal(
                        admin, server, app.applicationId(), "APPROVE", "must not overwrite", null);
        assertThat(repeated.alreadyProcessed()).isTrue();
        assertThat(repeated.application()).isEqualTo(first.application());
        assertThat(entitlementGovernance.extensions(admin, server, grant.entitlementId(), true))
                .hasSize(1);
    }

    @Test
    void actualV26UpgradePreservesPendingInitialAndDirectSourceWithoutRenewalSeeds()
            throws Exception {
        String database = "renewal_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("26")
                    .load()
                    .migrate();
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            var fixture = JdbcClient.create(source);
            UUID principal = UUID.randomUUID(),
                    server = UUID.randomUUID(),
                    rules = UUID.randomUUID(),
                    ack = UUID.randomUUID(),
                    app = UUID.randomUUID(),
                    entitlement = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:sub,false)")
                    .param("id", principal)
                    .param("sub", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved',now(),now())")
                    .param("id", server)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_revisions VALUES(:id,:server,1,'Preserved rules',:principal,now())")
                    .param("id", rules)
                    .param("server", server)
                    .param("principal", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_acceptances VALUES(:ack,:principal,:server,:rules,1,now(),'SELF_CONFIRMED')")
                    .param("ack", ack)
                    .param("principal", principal)
                    .param("server", server)
                    .param("rules", rules)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.whitelist_applications(application_id,principal_id,server_id,acceptance_id,rules_id,rules_version,statement,source,submitted_at,state) VALUES(:app,:principal,:server,:ack,:rules,1,'Preserved initial','MEMBER_SELF',now(),'SUBMITTED')")
                    .param("app", app)
                    .param("principal", principal)
                    .param("server", server)
                    .param("ack", ack)
                    .param("rules", rules)
                    .update();
            new org.springframework.transaction.support.TransactionTemplate(
                            new org.springframework.jdbc.support.JdbcTransactionManager(source))
                    .execute(
                            status -> {
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_entitlements VALUES(:id,:principal,:server,null,'DIRECT_GRANT','MEMBER',now(),now()+interval '1 hour','ACTIVE',0,null)")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_direct_grants VALUES(:id,:principal,:server,:principal,'Preserved direct',true,now())")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                return null;
                            });
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("27")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT statement FROM laslog.whitelist_applications")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("Preserved initial");
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM laslog.whitelist_applications WHERE renewal_entitlement_id IS NOT NULL OR submitted_expires_at IS NOT NULL")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT source FROM laslog.whitelist_entitlements")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("DIRECT_GRANT");
            for (String table :
                    List.of(
                            "whitelist_renewal_outcomes",
                            "whitelist_entitlement_extensions",
                            "visitor_resource_domains"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void crossServerQueueViewsHonorCurrentScopeVisibilityAndEffectiveUnion() {
        var sql = new ArrayList<String>();
        var queues = queueService(sql);
        UUID server = open(), foreign = open();
        management.assign(
                admin,
                server,
                id(member),
                clock.instant().plusSeconds(30),
                "manage one server",
                true,
                etag(server),
                "scoped");
        var finite =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(12),
                        "scheduled",
                        "queue-finite");
        var permanent = direct(admin, server, member, null, "permanent", "queue-permanent");
        var renewal =
                renew(member, server, finite.entitlementId(), "private statement", "queue-renew");
        accept(other, server);
        var initial = submit(other, server, "first application", "queue-first");
        accept(other, foreign);
        submit(other, foreign, "outside scope", "queue-foreign");
        var work =
                queues.records(
                        member,
                        ServerQueueService.View.APPLICATIONS,
                        queueFilter(server, null, null, null, 1, null));
        assertThat(work.items()).hasSize(1);
        System.out.println(
                "Scoped nonempty application page statements (excluding existing login/entry): "
                        + sql);
        sql.clear();
        assertThat(work.nextCursor()).isNotBlank();
        var continuation =
                queues.records(
                        member,
                        ServerQueueService.View.APPLICATIONS,
                        queueFilter(server, null, null, null, 1, work.nextCursor()));
        assertThat(List.of(work.items().getFirst().id(), continuation.items().getFirst().id()))
                .containsExactlyInAnyOrder(renewal.applicationId(), initial.applicationId());
        var filtered =
                queues.records(
                        member,
                        ServerQueueService.View.APPLICATIONS,
                        queueFilter(server, id(member), null, "RENEWAL", 20, null));
        assertThat(filtered.items())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.relatedId()).isEqualTo(finite.entitlementId());
                            assertThat(row.self()).isTrue();
                        });
        assertCode(
                () ->
                        queues.records(
                                member,
                                ServerQueueService.View.APPLICATIONS,
                                queueFilter(server, null, null, "RENEWAL", 1, work.nextCursor())),
                ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () -> queues.summary(member, queueFilter(foreign, null, null, null, 20, null)),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        queues.records(
                                member,
                                ServerQueueService.View.ADMINISTRATORS,
                                queueFilter(null, null, null, null, 20, null)),
                ApiErrorCode.ACCESS_DENIED);
        var appointment =
                queues.records(
                        admin,
                        ServerQueueService.View.ADMINISTRATORS,
                        queueFilter(server, id(member), null, null, 20, null));
        assertThat(appointment.items())
                .extracting(ServerQueueService.Record::principalId)
                .containsExactly(id(member));
        assertThat(queues.ledger(member, queueFilter(null, null, null, null, 20, null)).items())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.sourceCount()).isEqualTo(2);
                            assertThat(row.effectiveUntil()).isNull();
                        });
        UUID ban =
                ban(
                        admin,
                        server,
                        other,
                        clock.instant().plusSeconds(10),
                        "private ban reason",
                        "queue-ban");
        var appeal =
                banService.submitAppeal(
                        other,
                        server,
                        ban,
                        "private appeal reason",
                        true,
                        "\"v0\"",
                        "queue-appeal");
        sql.clear();
        assertThat(queues.summary(member, queueFilter(null, null, null, null, 20, null)).items())
                .containsExactly(
                        new ServerQueueService.Summary(
                                server, servers.get(server).name(), "ACTIVE", "OPEN", 1, 1, 1));
        System.out.println(
                "Scoped nonempty overview statements (excluding existing login/entry): " + sql);
        sql.clear();
        assertThat(queues.summary(admin, queueFilter(null, null, null, null, 1, null)).items())
                .hasSize(1);
        System.out.println(
                "Platform paged overview statements (including lookahead locks): " + sql);
        assertThat(
                        queues.records(
                                        member,
                                        ServerQueueService.View.APPEALS,
                                        queueFilter(null, null, null, null, 20, null))
                                .items())
                .extracting(ServerQueueService.Record::id)
                .containsExactly(appeal.id());
        var overview = queues.inspectManagement(member, true, true, true);
        assertThat(overview.platform()).isFalse();
        assertThat(overview.serverCount()).isEqualTo(1);
        assertThat(overview.pending()).isEqualTo(new ServerQueueService.Pending(1, 1));
        assertThat(queues.inspectManagement(admin, true, true, false).pending())
                .isEqualTo(new ServerQueueService.Pending(2, 1));
        queues.verifyManagement(member, overview.proof(), null);
        clock.advance(10);
        assertCode(
                () -> queues.verifyManagement(member, overview.proof(), null),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var fresh = queues.inspectManagement(member, true, true, true);
        assertThat(fresh.pending()).isEqualTo(new ServerQueueService.Pending(1, 0));
        assertThat(
                        queues.records(
                                        member,
                                        ServerQueueService.View.APPEALS,
                                        queueFilter(null, null, null, null, 20, null))
                                .items())
                .isEmpty();
        assertThat(
                        queues.records(
                                        member,
                                        ServerQueueService.View.BANS,
                                        queueFilter(null, null, "HISTORY", null, 20, null))
                                .items())
                .extracting(ServerQueueService.Record::state)
                .containsExactly("EXPIRED");
        assertThat(
                        queues.records(
                                        member,
                                        ServerQueueService.View.APPEALS,
                                        queueFilter(null, null, "MOOT", null, 20, null))
                                .items())
                .extracting(ServerQueueService.Record::id)
                .containsExactly(appeal.id());
        jdbc.sql(
                        """
                INSERT INTO laslog.project_trusted_deleted_subjects (issuer,subject,deleted_at,first_eligible_at,audit_id)
                VALUES (:issuer,:subject,:time,:time,gen_random_uuid())
                """)
                .param("issuer", other.issuer())
                .param("subject", other.subject())
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        assertThat(
                        queues.records(
                                        member,
                                        ServerQueueService.View.BANS,
                                        queueFilter(null, null, "ALL", null, 20, null))
                                .items())
                .isEmpty();
        assertThat(
                        queues.records(
                                        member,
                                        ServerQueueService.View.APPEALS,
                                        queueFilter(null, null, "ALL", null, 20, null))
                                .items())
                .isEmpty();
        clock.advance(2);
        assertThat(queues.ledger(member, queueFilter(null, null, null, null, 20, null)).items())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.sourceCount()).isOne();
                            assertThat(row.effectiveUntil()).isNull();
                        });
        assertThat(entitlementGovernance.ownSupport(member, server).sourceIds())
                .containsExactly(permanent.entitlementId());
        var suppressedHolder = actor(true, true);
        direct(admin, server, suppressedHolder, null, "suppressed", "queue-hidden-grant");
        accept(suppressedHolder, foreign);
        submit(suppressedHolder, foreign, "hidden app", "queue-hidden-application");
        assertThat(queues.inspectManagement(admin, false, true, false).pending())
                .isEqualTo(new ServerQueueService.Pending(2, 0));
        jdbc.sql(
                        """
                INSERT INTO laslog.personal_work_suppression_roots
                    (principal_id,ledger_id,sequence,deleted_at,scope_version,audit_id,execution_id)
                VALUES (?,gen_random_uuid(),1,?,1,gen_random_uuid(),gen_random_uuid())
                """)
                .param(id(suppressedHolder))
                .param(clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        assertThat(
                        queues.ledger(
                                        admin,
                                        queueFilter(
                                                server, id(suppressedHolder), null, null, 20, null))
                                .items())
                .isEmpty();
        assertThat(queues.inspectManagement(admin, false, true, false).pending())
                .isEqualTo(new ServerQueueService.Pending(1, 0));
        clock.advance(18);
        assertCode(
                () -> queues.verifyManagement(member, fresh.proof(), null),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(
                        queues.records(
                                        admin,
                                        ServerQueueService.View.ADMINISTRATORS,
                                        queueFilter(server, id(member), null, null, 20, null))
                                .items())
                .isEmpty();
        assertCode(
                () -> queues.summary(member, queueFilter(null, null, null, null, 20, null)),
                ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void crossServerQueuePlansOnRepresentativeAuthorizedAndForeignData() throws Exception {
        var scope = new ArrayList<UUID>();
        for (int i = 0; i < 12; i++) {
            UUID server = open();
            if (i < 6) scope.add(server);
        }
        // Subjects and bans are local fixture facts. No login or remote calls per holder.
        jdbc.sql(
                        """
                INSERT INTO laslog.platform_principals (principal_id,issuer,subject)
                SELECT gen_random_uuid(),'https://auth.example',gen_random_uuid() FROM generate_series(1,400)
                """)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.platform_profiles (principal_id,member,entered_at)
                SELECT p.principal_id,true,:time FROM laslog.platform_principals p
                LEFT JOIN laslog.platform_profiles f USING(principal_id) WHERE f.principal_id IS NULL
                """)
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.server_bans (ban_id,principal_id,server_id,creator_id,reason,created_at,state,email_status)
                SELECT gen_random_uuid(),p.principal_id,s.server_id,:actor,'local fixture',:time,'ACTIVE','CHANNEL_UNAVAILABLE'
                FROM laslog.managed_servers s CROSS JOIN laslog.platform_principals p
                WHERE p.principal_id<>:actor
                """)
                .param("actor", id(admin))
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.server_ban_appeals (appeal_id,ban_id,principal_id,server_id,statement,submitted_at,state)
                SELECT gen_random_uuid(),ban_id,principal_id,server_id,'local fixture',created_at,'SUBMITTED'
                FROM (SELECT *,row_number() OVER(ORDER BY server_id,principal_id) AS n FROM laslog.server_bans) b
                WHERE n % 8 = 0
                """)
                .update();
        jdbc.sql("ANALYZE laslog.server_bans").update();
        jdbc.sql("ANALYZE laslog.server_ban_appeals").update();
        for (var pair :
                List.of(
                        Map.entry("summary", ServerQueueService.View.SUMMARY),
                        Map.entry("records", ServerQueueService.View.APPEALS),
                        Map.entry("records", ServerQueueService.View.BANS))) {
            var window =
                    new org.las.log.server.infrastructure.ServerQueueMapper.Window(
                            scope,
                            admin.issuer(),
                            clock.instant(),
                            null,
                            null,
                            pair.getValue() == ServerQueueService.View.BANS
                                    ? "ACTIVE"
                                    : pair.getValue() == ServerQueueService.View.APPEALS
                                            ? "SUBMITTED"
                                            : null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            21);
            var mapped =
                    queueSessions
                            .getConfiguration()
                            .getMappedStatement(
                                    org.las.log.server.infrastructure.ServerQueueMapper.class
                                                    .getName()
                                            + "."
                                            + pair.getKey());
            var args = Map.of("w", window, "view", pair.getValue());
            var bound = mapped.getBoundSql(args);
            try (var connection = queueData.getConnection();
                    var statement =
                            connection.prepareStatement(
                                    "EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) " + bound.getSql())) {
                new org.apache.ibatis.scripting.defaults.DefaultParameterHandler(
                                mapped, args, bound)
                        .setParameters(statement);
                var json = new tools.jackson.databind.json.JsonMapper();
                for (int run = 0; run < 4; run++) {
                    try (var results = statement.executeQuery()) {
                        assertThat(results.next()).isTrue();
                        var plan = json.readTree(results.getString(1)).get(0);
                        var root = plan.get("Plan");
                        assertThat(root.get("Actual Rows").asInt())
                                .isEqualTo(
                                        pair.getValue() == ServerQueueService.View.SUMMARY
                                                ? 6
                                                : 21);
                        System.out.printf(
                                "%s run=%d planning=%.3fms execution=%.3fms planCost=%.2f sharedHits=%d rows=%d%n",
                                pair.getValue(),
                                run,
                                plan.get("Planning Time").asDouble(),
                                plan.get("Execution Time").asDouble(),
                                root.get("Total Cost").asDouble(),
                                root.get("Shared Hit Blocks").asInt(),
                                root.get("Actual Rows").asInt());
                        if (run == 1) dumpQueuePlan(root, "");
                    }
                }
            }
        }
    }

    private static void dumpQueuePlan(tools.jackson.databind.JsonNode node, String indent) {
        System.out.printf(
                "%s%s %s rows=%d loops=%d filterDrops=%d blocks=%d predicate=%s%n",
                indent,
                node.path("Node Type").asString(),
                node.path("Relation Name").asString(),
                node.path("Actual Rows").asInt(),
                node.path("Actual Loops").asInt(),
                node.path("Rows Removed by Filter").asInt(),
                node.path("Shared Hit Blocks").asInt(),
                node.path("Filter").asString());
        for (var child : node.path("Plans")) dumpQueuePlan(child, indent + "  ");
    }

    private ServerQueueService queueService(List<String> sql) {
        var time = new org.las.log.time.TimeAuthority(clock, () -> clock.nanos);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        return new ServerQueueService(
                traced(ServerMapper.class, servers, sql),
                traced(ServerQueueMapper.class, queueMapper, sql),
                entry,
                facts,
                sessions,
                access,
                admin.issuer(),
                new org.las.log.platform.retention.BusinessTextProjection(metadata, time),
                new org.las.log.api.pagination.ProtectedCursor(keys, time),
                time);
    }

    private static <T> T traced(Class<T> type, T mapper, List<String> sql) {
        return type.cast(
                java.lang.reflect.Proxy.newProxyInstance(
                        type.getClassLoader(),
                        new Class<?>[] {type},
                        (proxy, method, args) -> {
                            sql.add(
                                    method.getName()
                                            + (method.getName().equals("shareScopes")
                                                    ? "(" + ((List<?>) args[0]).size() + " roots)"
                                                    : ""));
                            try {
                                return method.invoke(mapper, args);
                            } catch (java.lang.reflect.InvocationTargetException failure) {
                                throw failure.getCause();
                            }
                        }));
    }

    private static ServerQueueService.Filter queueFilter(
            UUID server, UUID principal, String state, String kind, int limit, String cursor) {
        return new ServerQueueService.Filter(
                server, principal, null, state, kind, null, null, PageParameters.of(limit, cursor));
    }

    @Test
    void banCreationNeedsNoAdditionalPasswordRejectsPendingAsSystemAndSendsOnlyBanNotice() {
        UUID server = open();
        var app = submit(member, server, "private application", "ban-pending-app");
        clearPassword(admin);
        UUID ban = ban(admin, server, member, null, "ban reason", "ban-create-key");
        var detail = applications.detail(member, server, app.applicationId());
        assertThat(detail.state()).isEqualTo("REJECTED");
        assertThat(detail.review().actorKind()).isEqualTo("SYSTEM");
        assertThat(detail.review().reviewerPrincipalId()).isNull();
        assertThat(detail.review().banId()).isEqualTo(ban);
        assertThat(detail.review().note()).isEqualTo("SERVER_BANNED");
        assertThat(applications.own(member, server).cooldownUntil())
                .isEqualTo(clock.instant().plusSeconds(604800));
        assertThat(banService.detail(admin, server, ban).emailStatus())
                .isEqualTo("CHANNEL_UNAVAILABLE");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE kind='WHITELIST_APPLICATION_REVIEWED'")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void banPreservesEntitlementAndRejectsPendingRenewalWithoutHalfReview() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1000),
                        "reason",
                        "ban-renewal-grant");
        var app = renew(member, server, grant.entitlementId(), "renew", "ban-renewal-app");
        UUID ban = ban(admin, server, member, null, "ban", "ban-renewal-key");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("REJECTED");
        assertThat(reviewMapper.review(app.applicationId()).banId()).isEqualTo(ban);
        assertThat(applicationMapper.renewalOutcome(app.applicationId())).isNull();
    }

    @Test
    void effectiveBanBlocksInitialRenewalGrantExtensionAndHistoricalGrantReplay() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1000),
                        "reason",
                        "ban-barrier-grant");
        ban(admin, server, member, null, "ban", "ban-barrier-key");
        assertCode(
                () -> submit(member, server, "reason", "ban-block-initial"),
                ApiErrorCode.SERVER_BANNED);
        assertCode(
                () -> renew(member, server, grant.entitlementId(), "reason", "ban-block-renewal"),
                ApiErrorCode.SERVER_BANNED);
        assertCode(
                () -> direct(admin, server, member, null, "reason", "ban-new-grant"),
                ApiErrorCode.SERVER_BANNED);
        assertCode(
                () ->
                        direct(
                                admin,
                                server,
                                member,
                                clock.instant().plusSeconds(1000),
                                "reason",
                                "ban-barrier-grant"),
                ApiErrorCode.SERVER_BANNED);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                grant.entitlementId(),
                                null,
                                "reason",
                                true,
                                "\"v0\"",
                                "extend"),
                ApiErrorCode.SERVER_BANNED);
    }

    @Test
    void reviewQueueExpiryWinsWaitingReviewAndCommitsExactlyOnce() throws Exception {
        UUID server = create(true);
        management.assign(admin, server, id(other), null, "scope", true, etag(server), "scope");
        UUID ban =
                ban(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "fixture ban",
                        "queue-race-ban");
        UUID appeal =
                banService
                        .submitAppeal(
                                member,
                                server,
                                ban,
                                "queued statement",
                                true,
                                "\"v0\"",
                                "queue-race-appeal")
                        .id();
        record Race(
                Future<List<BanService.AppealDetail>> queue,
                Future<BanService.AppealDetail> review) {}
        try (var executor = Executors.newFixedThreadPool(2)) {
            var transaction =
                    new org.springframework.transaction.support.TransactionTemplate(transactions);
            var race =
                    transaction.execute(
                            status -> {
                                banMapper.lockBan(ban);
                                var queue = executor.submit(() -> banService.queue(other, server));
                                waitFor(
                                        "SELECT * FROM laslog.server_bans WHERE ban_id=% FOR UPDATE%");
                                var review =
                                        executor.submit(
                                                () ->
                                                        banService.review(
                                                                admin,
                                                                server,
                                                                appeal,
                                                                "REJECT",
                                                                "too late",
                                                                "0",
                                                                true,
                                                                "\"v0\""));
                                waitFor(
                                        "SELECT singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE%");
                                clock.advance(1);
                                return new Race(queue, review);
                            });
            assertThat(race.queue().get(10, TimeUnit.SECONDS)).isEmpty();
            var terminal = race.review().get(10, TimeUnit.SECONDS);
            assertThat(terminal.state()).isEqualTo("MOOT");
            assertThat(terminal.revision()).isEqualTo("1");
            assertThat(terminal.reviewerId()).isNull();
            assertThat(terminal.note()).isNull();
        }
        var endedBan = banMapper.ban(ban);
        assertThat(endedBan.state()).isEqualTo("EXPIRED");
        assertThat(endedBan.revision()).isOne();
        assertThat(banMapper.appeal(appeal).revision()).isOne();

        record Audit(UUID id, String action, String actor, String reason) {}
        var audit =
                jdbc.sql(
                                """
                                SELECT event_id, action, actor_kind, reason
                                FROM laslog.platform_audit_events
                                WHERE (target_id=:appeal AND action IN ('BAN_APPEAL_MOOT', 'BAN_APPEAL_REVIEWED'))
                                   OR (target_id=:ban AND action='SERVER_BAN_ENDED')
                                """)
                        .param("appeal", appeal)
                        .param("ban", ban)
                        .query(
                                (rs, n) ->
                                        new Audit(
                                                rs.getObject("event_id", UUID.class),
                                                rs.getString("action"),
                                                rs.getString("actor_kind"),
                                                rs.getString("reason")))
                        .list();
        assertThat(audit)
                .extracting(Audit::action, Audit::actor, Audit::reason)
                .containsExactlyInAnyOrder(
                        tuple("BAN_APPEAL_MOOT", "SYSTEM", "BAN_ENDED"),
                        tuple("SERVER_BAN_ENDED", "SYSTEM", "EXPIRED"));
        for (var event : audit) {
            String kind =
                    event.action().equals("BAN_APPEAL_MOOT")
                            ? "SERVER_BAN_APPEAL_CHANGED"
                            : "SERVER_BAN_CHANGED";
            assertThat(
                            jdbc.sql(
                                            """
                                            SELECT recipient_id, kind, state FROM laslog.platform_notification_outbox
                                            WHERE event_id=:event
                                            """)
                                    .param("event", event.id())
                                    .query(
                                            (rs, n) ->
                                                    tuple(
                                                            rs.getObject(
                                                                    "recipient_id", UUID.class),
                                                            rs.getString("kind"),
                                                            rs.getString("state")))
                                    .list())
                    .containsExactlyInAnyOrder(
                            tuple(id(member), kind, "PENDING"), tuple(id(other), kind, "PENDING"));
        }
    }

    @Test
    void selfBanLiftAndOwnAppealReviewAreDeniedEvenWithPlatformInheritance() {
        UUID server = create(true);
        assertCode(
                () -> ban(admin, server, admin, null, "self", "ban-self-key"),
                ApiErrorCode.ACCESS_DENIED);
        management.assign(admin, server, id(other), null, "scope", true, etag(server), "scope");
        UUID ban = ban(other, server, admin, null, "ban admin", "ban-admin-key");
        var app =
                banService.submitAppeal(
                        admin, server, ban, "appeal", true, "\"v0\"", "ban-admin-appeal");
        assertCode(
                () -> banService.lift(admin, server, ban, "self lift", true, "\"v0\""),
                ApiErrorCode.ACCESS_DENIED);
        assertCode(
                () ->
                        banService.review(
                                admin, server, app.id(), "ACCEPT", null, "0", true, "\"v0\""),
                ApiErrorCode.ACCESS_DENIED);
        assertThat(banService.queue(admin, server)).isEmpty();
    }

    @Test
    void manualLiftNeedsOriginalLoginPasswordPreservesEntitlementAndMootsPendingAppeal() {
        UUID server = open();
        var grant = direct(admin, server, member, null, "reason", "ban-lift-grant");
        Instant beforeBan = clock.instant();
        clock.time = beforeBan.plusSeconds(4);
        UUID ban = ban(admin, server, member, null, "ban", "ban-lift-key");
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "ban-lift-appeal");
        clock.time = beforeBan;
        clearPassword(admin);
        assertCode(
                () -> banService.lift(admin, server, ban, "lift", true, "\"v0\""),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        assertCode(
                () -> banService.lift(relogin(admin), server, ban, "lift", true, "\"v0\""),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        var result = banService.lift(admin, server, ban, "lift reason", true, "\"v0\"");
        assertThat(result.state()).isEqualTo("LIFTED");
        assertThat(result.endedAt()).isEqualTo(beforeBan).isBefore(result.createdAt());
        assertThat(banService.appealDetail(member, server, app.id(), true).state())
                .isEqualTo("MOOT");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        clock.time = beforeBan.plusSeconds(5);
        assertThat(
                        banService
                                .lift(admin, server, ban, "must not rewrite", true, "\"v1\"")
                                .endedAt())
                .isEqualTo(result.endedAt());
    }

    @Test
    void imposingAdministratorMayRejectAppealWithoutPasswordButAcceptRequiresPassword() {
        UUID server = create(true);
        UUID ban = ban(admin, server, member, null, "reason", "ban-review-key");
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "ban-review-appeal");
        clearPassword(admin);
        assertCode(
                () ->
                        banService.review(
                                admin, server, app.id(), "REJECT", null, "0", true, "\"v0\""),
                ApiErrorCode.INVALID_REQUEST);
        assertThat(
                        banService
                                .review(
                                        admin,
                                        server,
                                        app.id(),
                                        "REJECT",
                                        "not ready",
                                        "0",
                                        true,
                                        "\"v0\"")
                                .state())
                .isEqualTo("REJECTED");
        assertCode(
                () ->
                        banService.submitAppeal(
                                member, server, ban, "again", true, "\"v0\"", "ban-review-again"),
                ApiErrorCode.BAN_APPEAL_COOLDOWN);
        clock.advance(604800);
        admin = relogin(admin);
        member = relogin(member);
        var next =
                banService.submitAppeal(
                        member, server, ban, "new appeal", true, "\"v0\"", "ban-review-next");
        assertCode(
                () ->
                        banService.review(
                                admin, server, next.id(), "ACCEPT", null, "0", true, "\"v0\""),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        assertThat(
                        banService
                                .review(
                                        admin, server, next.id(), "ACCEPT", null, "0", true,
                                        "\"v0\"")
                                .state())
                .isEqualTo("ACCEPTED");
        assertThat(banService.detail(admin, server, ban).state()).isEqualTo("APPEAL_ACCEPTED");
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
    }

    @Test
    void appealWithdrawalIsOwnerOnlyAndSevenDayBoundaryIsExact() {
        UUID server = create(true);
        UUID ban = ban(admin, server, member, null, "reason", "ban-withdraw-key");
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "ban-withdraw-appeal");
        assertCode(
                () -> banService.withdraw(other, server, app.id(), true, "\"v0\""),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var ended = banService.withdraw(member, server, app.id(), true, "\"v0\"");
        assertThat(banService.withdraw(member, server, app.id(), true, "\"v1\"").endedAt())
                .isEqualTo(ended.endedAt());
        clock.advance(604799);
        member = relogin(member);
        assertCode(
                () ->
                        banService.submitAppeal(
                                member,
                                server,
                                ban,
                                "again",
                                true,
                                "\"v0\"",
                                "ban-withdraw-before"),
                ApiErrorCode.BAN_APPEAL_COOLDOWN);
        clock.advance(1);
        assertThat(
                        banService
                                .submitAppeal(
                                        member,
                                        server,
                                        ban,
                                        "again",
                                        true,
                                        "\"v0\"",
                                        "ban-withdraw-exact")
                                .repeated())
                .isFalse();
    }

    @Test
    void naturalBanExpiryDirectlyStopsRestrictionAndWorkerMootsAppealWithoutCooldown() {
        UUID server = open();
        UUID ban =
                ban(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "ban-expire-key");
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "ban-expire-appeal");
        clock.advance(1);
        assertThat(banPolicy.effective(banMapper.ban(ban))).isFalse();
        assertThat(banLifecycle.expireBatch(1)).isOne();
        assertThat(banMapper.ban(ban).state()).isEqualTo("EXPIRED");
        assertThat(banMapper.appeal(app.id()).state()).isEqualTo("MOOT");
        assertThat(banService.ownAppeals(member, server, ban).cooldownUntil()).isNull();
        submit(member, server, "new", "ban-expire-initial");
    }

    @Test
    void banAndAppealReceiptsAreHistoricalAndConflictingBodyDoesNotReplay() {
        UUID server = create(true);
        UUID ban = ban(admin, server, member, null, "reason", "ban-receipt-key");
        assertThat(
                        banService
                                .create(
                                        admin,
                                        server,
                                        id(member),
                                        "reason",
                                        null,
                                        true,
                                        etag(server),
                                        "ban-receipt-key")
                                .repeated())
                .isTrue();
        assertCode(
                () -> ban(admin, server, member, null, "different", "ban-receipt-key"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "appeal-receipt-key");
        banService.withdraw(member, server, app.id(), true, "\"v0\"");
        assertThat(
                        banService
                                .submitAppeal(
                                        member,
                                        server,
                                        ban,
                                        "appeal",
                                        true,
                                        "\"v0\"",
                                        "appeal-receipt-key")
                                .id())
                .isEqualTo(app.id());
        assertCode(
                () ->
                        banService.submitAppeal(
                                member,
                                server,
                                ban,
                                "different",
                                true,
                                "\"v0\"",
                                "appeal-receipt-key"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(banMapper.appeals(ban)).hasSize(1);
    }

    @Test
    void requiredBanNoticeFailureRollsBackBanAndSystemApplicationRejection() {
        UUID server = open();
        var app = submit(member, server, "reason", "ban-rollback-app");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_ban_notice CHECK(kind<>'SERVER_BAN_CHANGED') NOT VALID")
                .update();
        try {
            assertCode(
                    () -> ban(admin, server, member, null, "reason", "ban-rollback-key"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_ban_notice")
                    .update();
        }
        assertThat(banMapper.history(id(member), server)).isEmpty();
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(reviewMapper.review(app.applicationId())).isNull();
    }

    @Test
    void requiredAcceptNoticeFailureRollsBackBanAndAppealTerminalStates() {
        UUID server = create(true);
        UUID ban = ban(admin, server, member, null, "reason", "ban-accept-rollback");
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "ban-accept-rollback-app");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_appeal_notice CHECK(kind<>'SERVER_BAN_APPEAL_CHANGED') NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            banService.review(
                                    admin, server, app.id(), "ACCEPT", null, "0", true, "\"v0\""),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_appeal_notice")
                    .update();
        }
        assertThat(banMapper.ban(ban).state()).isEqualTo("ACTIVE");
        assertThat(banMapper.appeal(app.id()).state()).isEqualTo("SUBMITTED");
    }

    @Test
    void banScopePrivacyAndWrongVersionsNeverAuthorizeAnotherServerOrHolder() {
        UUID server = create(true), foreign = create(true);
        management.assign(admin, server, id(other), null, "scope", true, etag(server), "scope");
        UUID ban = ban(other, server, member, null, "reason", "ban-scope-key");
        assertCode(
                () -> ban(other, foreign, member, null, "reason", "ban-wrong-scope"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(() -> banService.detail(other, foreign, ban), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> banService.ownAppeals(other, server, ban), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> banService.lift(admin, server, ban, "reason", true, "\"v1\""),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(banService.own(member, server)).hasSize(1);
        assertThat(banService.own(other, server)).isEmpty();
    }

    @Test
    void banSurvivesMemberDemotionAndNeverEndsOrRewritesApprovedHistory() {
        UUID server = open();
        var app = submit(member, server, "reason", "ban-demote-app");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                null,
                null,
                true,
                "\"v0\"",
                "approve");
        UUID ban = ban(admin, server, member, null, "reason", "ban-demote-key");
        var impact = accessGovernance.accessImpact(admin, id(member), "DEMOTE");
        accessGovernance.changeAccess(
                admin,
                id(member),
                "DEMOTE",
                "reason",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        assertThat(banMapper.ban(ban).state()).isEqualTo("ACTIVE");
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("APPROVED");
        assertThat(
                        banService
                                .submitAppeal(
                                        member,
                                        server,
                                        ban,
                                        "former member appeal",
                                        true,
                                        "\"v0\"",
                                        "ban-demote-appeal")
                                .repeated())
                .isFalse();
    }

    @Test
    void concurrentBanCreationAndAppealAcceptanceHaveOneStateWinner() throws Exception {
        UUID server = create(true);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<UUID> work =
                    () -> {
                        start.await();
                        return ban(admin, server, member, null, "reason", "ban-race-key");
                    };
            var a = executor.submit(work);
            var b = executor.submit(work);
            start.countDown();
            assertThat(a.get(15, TimeUnit.SECONDS)).isEqualTo(b.get(15, TimeUnit.SECONDS));
        }
        UUID ban = banMapper.history(id(member), server).getFirst().banId();
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "ban-race-appeal");
        var go = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a =
                    executor.submit(
                            () -> {
                                go.await();
                                return banService
                                        .review(
                                                admin, server, app.id(), "ACCEPT", null, "0", true,
                                                "\"v0\"")
                                        .state();
                            });
            var b =
                    executor.submit(
                            () -> {
                                go.await();
                                try {
                                    return banService
                                            .withdraw(member, server, app.id(), true, "\"v0\"")
                                            .state();
                                } catch (ApiException conflict) {
                                    return "CONFLICT";
                                }
                            });
            go.countDown();
            a.get(15, TimeUnit.SECONDS);
            b.get(15, TimeUnit.SECONDS);
        }
        assertThat(banMapper.appeal(app.id()).state()).isIn("ACCEPTED", "WITHDRAWN");
        assertThat(banMapper.appeal(app.id()).revision()).isOne();
    }

    @Test
    void banTerminalAndAppealStatementEvidenceAreImmutableAndPrivate() {
        UUID server = create(true);
        UUID ban = ban(admin, server, member, null, "private ban reason", "ban-immutable-key");
        var app =
                banService.submitAppeal(
                        member,
                        server,
                        ban,
                        "private appeal statement",
                        true,
                        "\"v0\"",
                        "ban-immutable-appeal");
        banService.review(
                admin, server, app.id(), "ACCEPT", "private review note", "0", true, "\"v0\"");
        assertThatThrownBy(() -> jdbc.sql("UPDATE laslog.server_bans SET reason='tamper'").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.sql("UPDATE laslog.server_ban_appeals SET statement='tamper'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(
                        jdbc.sql(
                                        "SELECT string_agg(row_to_json(a)::text,'') FROM laslog.platform_audit_events a")
                                .query(String.class)
                                .single())
                .doesNotContain(
                        "private ban reason", "private appeal statement", "private review note");
    }

    @Test
    void exactBanExpiryWinsManualLiftAndPendingAppealBecomesMoot() {
        UUID server = create(true);
        UUID ban =
                ban(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "ban-exact-lift");
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "appeal-exact-lift");
        clock.advance(1);
        var result = banService.lift(admin, server, ban, "too late to lift", true, "\"v0\"");
        assertThat(result.state()).isEqualTo("EXPIRED");
        assertThat(result.endingActorId()).isNull();
        assertThat(banMapper.appeal(app.id()).state()).isEqualTo("MOOT");
        assertThat(banMapper.ban(ban).revision()).isOne();
    }

    @Test
    void banCreationCrossingRoleOrSsoDeadlineDuringFinalSqlRollsBack() throws Exception {
        UUID server = create(true);
        management.assign(
                admin,
                server,
                id(other),
                clock.instant().plusSeconds(1),
                "scope",
                true,
                etag(server),
                "role");
        waitDuringBan(
                () -> ban(other, server, member, null, "reason", "ban-role-wait"),
                1,
                "SERVER_BAN_CHANGED");
        assertThat(banMapper.history(id(member), server)).isEmpty();
        waitDuringBan(
                () -> ban(admin, server, member, null, "reason", "ban-sso-wait"),
                61,
                "SERVER_BAN_CHANGED");
        assertThat(banMapper.history(id(member), server)).isEmpty();
    }

    @Test
    void appealAcceptanceCrossingPasswordOrOriginalBanExpiryRollsBack() throws Exception {
        UUID server = create(true);
        UUID ban = ban(admin, server, member, null, "reason", "ban-password-wait");
        var app =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "appeal-password-wait");
        clock.advance(898);
        waitDuringBan(
                () ->
                        banService.review(
                                admin, server, app.id(), "ACCEPT", null, "0", true, "\"v0\""),
                2,
                "SERVER_BAN_APPEAL_CHANGED");
        assertThat(banMapper.ban(ban).state()).isEqualTo("ACTIVE");
        assertThat(banMapper.appeal(app.id()).state()).isEqualTo("SUBMITTED");
        recent(admin);
        banService.lift(admin, server, ban, "lift", true, "\"v0\"");
        UUID next =
                ban(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "ban-expiry-review-wait");
        var second =
                banService.submitAppeal(
                        member,
                        server,
                        next,
                        "appeal",
                        true,
                        "\"v0\"",
                        "appeal-expiry-review-wait");
        waitDuringBan(
                () ->
                        banService.review(
                                admin, server, second.id(), "ACCEPT", null, "0", true, "\"v0\""),
                1,
                "SERVER_BAN_APPEAL_CHANGED");
        assertThat(banMapper.ban(next).state()).isEqualTo("ACTIVE");
        assertThat(banMapper.appeal(second.id()).state()).isEqualTo("SUBMITTED");
    }

    @Test
    void independentBanExpiryWorkerIsBoundedAndRequiredNoRowNoticeRollsBack() {
        UUID server = create(true);
        UUID first =
                ban(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "reason",
                        "ban-expiry-worker-one");
        ban(
                admin,
                server,
                other,
                clock.instant().plusSeconds(1),
                "reason",
                "ban-expiry-worker-two");
        clock.advance(1);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_ban_expiry() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_ban_expiry BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='SERVER_BAN_CHANGED') EXECUTE FUNCTION laslog.fixture_skip_ban_expiry()")
                .update();
        try {
            assertCode(
                    () -> banLifecycle.expireBatch(1),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_ban_expiry ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_ban_expiry()").update();
        }
        assertThat(banMapper.ban(first).state()).isEqualTo("ACTIVE");
        assertThat(banLifecycle.expireBatch(1)).isOne();
        assertThat(banLifecycle.expireBatch(1)).isOne();
        assertThat(banLifecycle.expireBatch(1)).isZero();
    }

    @Test
    void appealStatementUnicodeLimitAndReceiptTwentyFourHourDeadlineAreExact() {
        UUID server = create(true);
        UUID ban = ban(admin, server, member, null, "reason", "ban-receipt-expiry");
        assertCode(
                () ->
                        banService.submitAppeal(
                                member,
                                server,
                                ban,
                                "😀".repeat(2001),
                                true,
                                "\"v0\"",
                                "appeal-too-long"),
                ApiErrorCode.INVALID_REQUEST);
        var app =
                banService.submitAppeal(
                        member,
                        server,
                        ban,
                        "😀".repeat(2000),
                        true,
                        "\"v0\"",
                        "appeal-receipt-expiry");
        assertThat(
                        banMapper
                                .appeal(app.id())
                                .statement()
                                .codePointCount(0, banMapper.appeal(app.id()).statement().length()))
                .isEqualTo(2000);
        clock.advance(86400);
        admin = relogin(admin);
        member = relogin(member);
        assertCode(
                () -> ban(admin, server, member, null, "reason", "ban-receipt-expiry"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertCode(
                () ->
                        banService.submitAppeal(
                                member,
                                server,
                                ban,
                                "😀".repeat(2000),
                                true,
                                "\"v0\"",
                                "appeal-receipt-expiry"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(banMapper.appeals(ban)).hasSize(1);
    }

    @Test
    void silentlySkippedBanCreateOrAppealSubmitNotificationNeverCommitsPartialFacts() {
        UUID server = create(true);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_ban_intent() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_ban_intent BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind IN ('SERVER_BAN_CHANGED','SERVER_BAN_APPEAL_CHANGED')) EXECUTE FUNCTION laslog.fixture_skip_ban_intent()")
                .update();
        try {
            assertCode(
                    () -> ban(admin, server, member, null, "reason", "ban-no-row-key"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_ban_intent ON laslog.platform_notification_outbox")
                    .update();
        }
        assertThat(banMapper.history(id(member), server)).isEmpty();
        UUID ban = ban(admin, server, member, null, "reason", "ban-no-row-appeal-source");
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_ban_intent BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='SERVER_BAN_APPEAL_CHANGED') EXECUTE FUNCTION laslog.fixture_skip_ban_intent()")
                .update();
        try {
            assertCode(
                    () ->
                            banService.submitAppeal(
                                    member,
                                    server,
                                    ban,
                                    "reason",
                                    true,
                                    "\"v0\"",
                                    "appeal-no-row-key"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_ban_intent ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_ban_intent()").update();
        }
        assertThat(banMapper.appeals(ban)).isEmpty();
        assertThat(banMapper.appealReceipt(id(member), ban, "appeal-no-row-key")).isNull();
    }

    @Test
    void systemBanRejectionCooldownWaiverNeverOverridesCurrentBan() {
        UUID server = open();
        var app = submit(member, server, "reason", "ban-waiver-app");
        UUID ban = ban(admin, server, member, null, "reason", "ban-waiver-key");
        var impact = cooldowns.inspect(admin, server, id(member));
        assertThat(impact.sources())
                .extracting(WhitelistCooldown.CooldownSource::sourceId)
                .containsExactly(app.applicationId());
        endCooldown(admin, impact);
        assertThat(applications.own(member, server).cooldownUntil()).isNull();
        assertCode(
                () -> submit(member, server, "reason", "ban-waiver-blocked"),
                ApiErrorCode.SERVER_BANNED);
        banService.lift(admin, server, ban, "reason", true, "\"v0\"");
        submit(member, server, "new application", "ban-waiver-after-lift");
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("REJECTED");
    }

    @Test
    void actualV27UpgradePreservesHumanReviewAndEntitlementWithoutBanOrAppealSeeds()
            throws Exception {
        String database = "ban_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("27")
                    .load()
                    .migrate();
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            var fixture = JdbcClient.create(source);
            UUID principal = UUID.randomUUID(),
                    server = UUID.randomUUID(),
                    rules = UUID.randomUUID(),
                    ack = UUID.randomUUID(),
                    app = UUID.randomUUID(),
                    entitlement = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:sub,false)")
                    .param("id", principal)
                    .param("sub", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved',now(),now())")
                    .param("id", server)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_revisions VALUES(:id,:server,1,'Rules',:principal,now())")
                    .param("id", rules)
                    .param("server", server)
                    .param("principal", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.server_rule_acceptances VALUES(:ack,:principal,:server,:rules,1,now(),'SELF_CONFIRMED')")
                    .param("ack", ack)
                    .param("principal", principal)
                    .param("server", server)
                    .param("rules", rules)
                    .update();
            new org.springframework.transaction.support.TransactionTemplate(
                            new org.springframework.jdbc.support.JdbcTransactionManager(source))
                    .execute(
                            status -> {
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_applications(application_id,principal_id,server_id,acceptance_id,rules_id,rules_version,statement,source,submitted_at,state,revision,ended_at,end_reason) VALUES(:app,:principal,:server,:ack,:rules,1,'Preserved statement','MEMBER_SELF',now(),'APPROVED',1,now(),'APPLICATION_APPROVED')")
                                        .param("app", app)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .param("ack", ack)
                                        .param("rules", rules)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_entitlements VALUES(:id,:principal,:server,:app,'APPLICATION_APPROVAL','MEMBER',now(),null,'ACTIVE',0,null)")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .param("app", app)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_application_reviews VALUES(:app,:principal,:server,'APPROVE',:principal,now(),'Preserved review',true,:id)")
                                        .param("app", app)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .param("id", entitlement)
                                        .update();
                                return null;
                            });
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT actor_kind FROM laslog.whitelist_application_reviews")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("HUMAN");
            assertThat(
                            fixture.sql("SELECT note FROM laslog.whitelist_application_reviews")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("Preserved review");
            assertThat(
                            fixture.sql("SELECT state FROM laslog.whitelist_entitlements")
                                    .query(String.class)
                                    .single())
                    .isEqualTo("ACTIVE");
            for (String table :
                    List.of(
                            "server_bans",
                            "server_ban_appeals",
                            "server_ban_receipts",
                            "server_appeal_receipts"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void actualOwnerEnablesOnlyQualificationForExistingServer() {
        UUID server = create(true);
        var catalog = assignments.catalog(admin);
        assertThat(
                        catalog.stream()
                                .filter(c -> c.key().equals("server.access.qualify"))
                                .findFirst()
                                .orElseThrow()
                                .ownerAvailable())
                .isTrue();
        assertThat(
                        catalog.stream()
                                .filter(c -> c.key().equals("server.content.read"))
                                .findFirst()
                                .orElseThrow()
                                .ownerAvailable())
                .isFalse();
        assertCode(
                () -> qualify(visitor, UUID.randomUUID(), null), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        assignments.create(
                                admin,
                                id(visitor),
                                "server.content.read",
                                server,
                                null,
                                "content",
                                true,
                                platformRevision(),
                                "content"),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        qualify(visitor, server, null);
        assertThat(service.available(visitor).items())
                .extracting(ServerRulesAcceptanceService.Item::serverId)
                .containsExactly(server);
        assertThat(applications.own(visitor, server).items()).isEmpty();
        assertThat(reviewMapper.own(id(visitor), server)).isEmpty();
        assertThat(entry.profile(id(visitor)).member()).isFalse();
    }

    @Test
    void visitorInitialApprovalRecordsIndependentOriginAndLastSupportEndsIt() {
        UUID server = open();
        var support = qualify(visitor, server, null);
        accept(visitor, server);
        var app = submit(visitor, server, "visitor request", "visitor-approval-key");
        assertThat(applicationMapper.get(app.applicationId()).source()).isEqualTo("VISITOR_SELF");
        reviews.decide(
                admin,
                server,
                app.applicationId(),
                "APPROVE",
                null,
                null,
                true,
                "\"v0\"",
                "approve");
        var entitlement =
                reviewMapper.entitlement(reviewMapper.review(app.applicationId()).entitlementId());
        assertThat(entitlement.eligibility()).isEqualTo("VISITOR");
        revoke(support.id());
        assertThat(reviewMapper.entitlement(entitlement.id()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("APPROVED");
        qualify(visitor, server, null);
        assertThat(reviewMapper.entitlement(entitlement.id()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(applications.own(visitor, server).cooldownUntil()).isNull();
    }

    @Test
    void overlappingSupportPreservesEntitlementAndRenewalUntilLastRemoval() {
        UUID server = open();
        var a = qualify(visitor, server, null);
        var b = qualify(visitor, server, clock.instant().plusSeconds(100));
        accept(visitor, server);
        var grant =
                direct(
                        admin,
                        server,
                        visitor,
                        clock.instant().plusSeconds(1000),
                        "visitor",
                        "visitor-direct-renew");
        var renewal = renew(visitor, server, grant.entitlementId(), "renew", "visitor-renew-key");
        revoke(a.id());
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(applicationMapper.get(renewal.applicationId()).state()).isEqualTo("SUBMITTED");
        revoke(b.id());
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(applicationMapper.get(renewal.applicationId()).endReason())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(applications.own(visitor, server).cooldownUntil()).isNull();
    }

    @Test
    void qualificationExpiryDeniesBeforeWorkerAndNewGrantCannotReviveOldWork() {
        UUID server = open();
        qualify(visitor, server, clock.instant().plusSeconds(1));
        accept(visitor, server);
        var app = submit(visitor, server, "request", "visitor-expiry-key");
        clock.advance(1);
        assertCode(() -> accept(visitor, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                null,
                                null,
                                true,
                                "\"v0\"",
                                "late"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        qualify(visitor, server, null);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("CLOSED");
        assertThat(applicationMapper.get(app.applicationId()).endReason())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(submit(visitor, server, "new", "visitor-new-key").applicationId())
                .isNotEqualTo(app.applicationId());
    }

    @Test
    void naturalLastSupportExpiryEndsDirectEntitlementWithSystemEvidence() {
        UUID server = create(true);
        qualify(visitor, server, clock.instant().plusSeconds(1));
        var grant = direct(admin, server, visitor, null, "visitor", "visitor-expiry-direct");
        clock.advance(1);
        assertThat(assignments.reconcileExpiredBatch(1)).isOne();
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(
                        jdbc.sql(
                                        "SELECT actor_kind||':'||reason FROM laslog.platform_audit_events WHERE target_id=:id AND action='WHITELIST_ENTITLEMENT_ENDED'")
                                .param("id", grant.entitlementId())
                                .query(String.class)
                                .single())
                .isEqualTo("SYSTEM:VISITOR_ACCESS_ENDED");
    }

    @Test
    void promotionNeverConvertsVisitorEntitlementOrRenewalDependency() {
        UUID server = open();
        var support = qualify(visitor, server, null);
        accept(visitor, server);
        var grant =
                direct(
                        admin,
                        server,
                        visitor,
                        clock.instant().plusSeconds(1000),
                        "visitor",
                        "visitor-promotion-key");
        entry.promote(id(visitor));
        org.las.log.test.PeopleFixtures.ready(jdbc, id(visitor));
        var renewal =
                renew(visitor, server, grant.entitlementId(), "renew", "visitor-promoted-renew");
        assertThat(applicationMapper.get(renewal.applicationId()).source())
                .isEqualTo("VISITOR_SELF");
        reviewRenewal(admin, server, renewal.applicationId(), "APPROVE", null, null);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).eligibility())
                .isEqualTo("VISITOR");
        revoke(support.id());
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        var next = direct(admin, server, visitor, null, "new member source", "promoted-member-key");
        assertThat(reviewMapper.entitlement(next.entitlementId()).eligibility())
                .isEqualTo("MEMBER");
    }

    @Test
    void demotionPreservesVisitorEntitlementButEndsMemberSourceAndKeepsBan() {
        UUID one = create(true), two = create(true);
        qualify(visitor, one, null);
        var old = direct(admin, one, visitor, null, "visitor", "demote-visitor-old");
        entry.promote(id(visitor));
        org.las.log.test.PeopleFixtures.ready(jdbc, id(visitor));
        qualify(visitor, two, null);
        var memberSource = direct(admin, two, visitor, null, "member", "demote-member-source");
        UUID ban = ban(admin, one, visitor, null, "ban", "demote-visitor-ban");
        var impact = accessGovernance.accessImpact(admin, id(visitor), "DEMOTE");
        accessGovernance.changeAccess(
                admin,
                id(visitor),
                "DEMOTE",
                "demote",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        assertThat(reviewMapper.entitlement(old.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(reviewMapper.entitlement(memberSource.entitlementId()).state())
                .isEqualTo("MEMBERSHIP_REMOVAL");
        assertThat(banMapper.ban(ban).state()).isEqualTo("ACTIVE");
        assertThat(visitorMapper.list(id(visitor))).hasSize(2);
        assertCode(
                () -> direct(admin, one, visitor, null, "blocked", "demote-ban-block"),
                ApiErrorCode.SERVER_BANNED);
    }

    @Test
    void requiredReductionNoticeFailureRollsBackSupportEntitlementAndPendingRenewal() {
        UUID server = open();
        var support = qualify(visitor, server, null);
        accept(visitor, server);
        var grant =
                direct(
                        admin,
                        server,
                        visitor,
                        clock.instant().plusSeconds(1000),
                        "visitor",
                        "visitor-rollback-direct");
        var renewal =
                renew(visitor, server, grant.entitlementId(), "renew", "visitor-rollback-renew");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_visitor_reduction CHECK(kind<>'WHITELIST_APPLICATION_ENDED') NOT VALID")
                .update();
        try {
            assertCode(() -> revoke(support.id()), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_visitor_reduction")
                    .update();
        }
        assertThat(visitorMapper.find(support.id()).state()).isEqualTo("ACTIVE");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(applicationMapper.get(renewal.applicationId()).state()).isEqualTo("SUBMITTED");
    }

    @Test
    void visitorQualificationDeadlineDuringFinalReviewSqlRollsBackApproval() throws Exception {
        UUID server = open();
        qualify(visitor, server, clock.instant().plusSeconds(1));
        accept(visitor, server);
        var app = submit(visitor, server, "request", "visitor-final-review");
        waitDuringReview(admin, server, app.applicationId(), 1, ApiException.class);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(reviewMapper.own(id(visitor), server)).isEmpty();
    }

    @Test
    void visitorQualificationDeadlineDuringDirectGrantAndExtensionRollsBack() throws Exception {
        UUID server = create(true);
        var support = qualify(visitor, server, clock.instant().plusSeconds(1));
        waitDuringGovernance(
                () -> direct(admin, server, visitor, null, "visitor", "visitor-final-grant"), 1);
        assertThat(reviewMapper.own(id(visitor), server)).isEmpty();
        qualify(visitor, server, clock.instant().plusSeconds(1));
        var grant =
                direct(
                        admin,
                        server,
                        visitor,
                        clock.instant().plusSeconds(1000),
                        "visitor",
                        "visitor-final-extend-source");
        waitDuringGovernance(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                grant.entitlementId(),
                                null,
                                "extend",
                                true,
                                "\"v0\"",
                                "extend"),
                1);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).revision()).isZero();
        assertThat(visitorMapper.find(support.id()).state()).isEqualTo("EXPIRED");
    }

    private String platformRevision() {
        return Long.toString(governance.lockGate().revision());
    }

    @Test
    void archiveClosesAllMemberVisitorInitialAndRenewalWithoutCooldownAndKeepsSources() {
        UUID server = open();
        var initial = submit(member, server, "member", "archive-member-initial");
        qualify(visitor, server, null);
        accept(visitor, server);
        var visitorApp = submit(visitor, server, "visitor", "archive-visitor-initial");
        accept(other, server);
        var grant =
                direct(
                        admin,
                        server,
                        other,
                        clock.instant().plusSeconds(1000),
                        "renewal source",
                        "archive-renew-source");
        var renewal = renew(other, server, grant.entitlementId(), "renew", "archive-renew-app");
        var before = reviewMapper.entitlement(grant.entitlementId());
        UUID ban = ban(admin, server, actor(true, true), null, "restriction", "archive-other-ban");
        var result = archive(server);
        assertThat(result.changed()).isTrue();
        assertThat(result.closedApplications()).isEqualTo(3);
        assertThat(result.state()).isEqualTo("ARCHIVED");
        assertThat(result.intake()).isEqualTo("PAUSED");
        assertThat(result.emailStatus()).isEqualTo("CHANNEL_UNAVAILABLE");
        for (UUID id :
                List.of(
                        initial.applicationId(),
                        visitorApp.applicationId(),
                        renewal.applicationId())) {
            assertThat(applicationMapper.get(id).state()).isEqualTo("CLOSED");
            assertThat(applicationMapper.get(id).endReason()).isEqualTo("SERVER_ARCHIVED");
            assertThat(reviewMapper.review(id)).isNull();
        }
        for (var user : List.of(member, visitor, other))
            assertThat(applications.own(user, server).cooldownUntil()).isNull();
        assertThat(reviewMapper.entitlement(grant.entitlementId())).isEqualTo(before);
        assertThat(banMapper.ban(ban).state()).isEqualTo("ACTIVE");
        assertThat(visitorMapper.list(id(visitor))).hasSize(1);
        assertThat(lifecycleMapper.history(server)).hasSize(1);
    }

    @Test
    void impactReadsCurrentSupportAndPendingWorkWithoutChangingTheirRecords() {
        UUID server = open();
        var expiring =
                direct(
                        admin,
                        server,
                        other,
                        clock.instant().plusSeconds(1),
                        "expires",
                        "impact-short-source");
        var retained = direct(admin, server, other, null, "retained", "impact-retained-source");
        var pending = submit(member, server, "private application", "impact-application");
        var removal = entitlementGovernance.removalImpact(admin, server, retained.entitlementId());
        assertThat(removal.effects())
                .contains(
                        OperationImpact.preserved("OTHER_ENTITLEMENT_SUPPORT", 1),
                        OperationImpact.unknown("GAME_EXECUTION"));
        assertThat(removal.recheckAt()).isEqualTo(clock.instant().plusSeconds(1));
        assertThat(serverLifecycle.archiveImpact(admin, server).effects())
                .contains(OperationImpact.change("CLOSE_APPLICATIONS", 1));
        assertThat(banService.createImpact(admin, server, id(member)).effects())
                .contains(OperationImpact.change("REJECT_TARGET_APPLICATION", 1));
        assertThat(applicationMapper.get(pending.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(lifecycleMapper.history(server)).isEmpty();

        clock.advance(1);
        assertCode(() -> removal.current(clock.instant()), ApiErrorCode.STATE_CONFLICT);
        assertThat(
                        entitlementGovernance
                                .removalImpact(admin, server, retained.entitlementId())
                                .effects())
                .contains(OperationImpact.preserved("OTHER_ENTITLEMENT_SUPPORT", 0));
        assertCode(
                () -> entitlementGovernance.removalImpact(admin, server, expiring.entitlementId()),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(reviewMapper.entitlement(expiring.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(archive(server).closedApplications()).isEqualTo(1);
        assertCode(() -> serverLifecycle.archiveImpact(admin, server), ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void visitorImpactDistinguishesAlternativeExpiryFromACompetingGrantAndHidesSuppressedTargets() {
        UUID server = open();
        var chosen = qualify(visitor, server, null);
        var due = qualify(visitor, server, clock.instant().plusSeconds(1));
        qualify(visitor, create(true), null);
        var initial = assignments.revokeImpact(admin, chosen.id());
        assertThat(initial.effects())
                .contains(OperationImpact.preserved("OTHER_VISITOR_SUPPORT", 1));
        assertThat(initial.effects())
                .doesNotContain(OperationImpact.change("LAST_SERVER_VISITOR_SOURCE"));
        assertThat(initial.recheckAt()).isEqualTo(clock.instant().plusSeconds(1));
        clock.advance(1);
        assertCode(() -> initial.current(clock.instant()), ApiErrorCode.STATE_CONFLICT);
        var sole = assignments.revokeImpact(admin, chosen.id());
        assertThat(sole.effects())
                .contains(
                        OperationImpact.preserved("OTHER_VISITOR_SUPPORT", 0),
                        OperationImpact.change("LAST_SERVER_VISITOR_SOURCE"),
                        OperationImpact.unknown("VISITOR_DEPENDENT_SERVER_TOTALS"));
        assertThat(visitorMapper.find(due.id()).state()).isEqualTo("ACTIVE");

        qualify(visitor, server, null);
        assertCode(
                () ->
                        assignments.revoke(
                                admin,
                                chosen.id(),
                                "old overlap",
                                true,
                                sole.versions().getFirst(),
                                "stale-revoke-impact"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(visitorMapper.find(chosen.id()).state()).isEqualTo("ACTIVE");
        assertThat(assignments.revokeImpact(admin, chosen.id()).effects())
                .contains(OperationImpact.preserved("OTHER_VISITOR_SUPPORT", 1));

        jdbc.sql(
                        """
                INSERT INTO laslog.project_trusted_deleted_subjects
                    (issuer,subject,deleted_at,first_eligible_at,audit_id)
                    SELECT issuer,subject,now(),now(),:event
                    FROM laslog.platform_principals WHERE principal_id=:principal
                """)
                .param("event", UUID.randomUUID())
                .param("principal", id(visitor))
                .update();
        assertCode(
                () -> assignments.revokeImpact(admin, chosen.id()),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> banService.createImpact(admin, server, id(visitor)),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void restoreNeverReopensApplicationsOrIntakeAndAllowsLaterExplicitOpen() {
        UUID server = open();
        var app = submit(member, server, "request", "archive-restore-pending");
        archive(server);
        var result = restore(server);
        assertThat(result.state()).isEqualTo("ACTIVE");
        assertThat(result.intake()).isEqualTo("PAUSED");
        assertThat(result.closedApplications()).isZero();
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("CLOSED");
        assertCode(
                () -> submit(member, server, "new", "restore-paused-app"),
                ApiErrorCode.APPLICATION_INTAKE_PAUSED);
        management.intake(
                admin,
                server,
                "OPEN",
                "checked current rules and running state",
                true,
                etag(server),
                "open");
        assertThat(submit(member, server, "new", "restore-open-app").applicationId())
                .isNotEqualTo(app.applicationId());
    }

    @Test
    void lifecycleBothDirectionsRequireInitiatingLoginPasswordAndPlatformAuthority() {
        UUID server = create(true);
        management.assign(admin, server, id(member), null, "scope", true, etag(server), "assign");
        recent(member);
        assertCode(
                () ->
                        serverLifecycle.change(
                                member, server, "ARCHIVE", "reason", true, etag(server), "archive"),
                ApiErrorCode.ACCESS_DENIED);
        clearPassword(admin);
        assertCode(() -> archive(server), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        var another = relogin(admin);
        assertCode(
                () ->
                        serverLifecycle.change(
                                another,
                                server,
                                "ARCHIVE",
                                "reason",
                                true,
                                etag(server),
                                "archive"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        archive(server);
        clearPassword(admin);
        assertCode(() -> restore(server), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        restore(server);
    }

    @Test
    void lifecycleExactVersionNoopAndStaleOppositeRequestNeverReplay() {
        UUID server = create(true);
        String first = etag(server);
        assertCode(
                () ->
                        serverLifecycle.change(
                                admin, server, "ARCHIVE", "reason", true, null, "missing"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        archive(server);
        long revision = servers.get(server).revision();
        var noop = archive(server);
        assertThat(noop.changed()).isFalse();
        assertThat(servers.get(server).revision()).isEqualTo(revision);
        assertThat(lifecycleMapper.history(server)).hasSize(1);
        restore(server);
        assertCode(
                () -> serverLifecycle.change(admin, server, "ARCHIVE", "old", true, first, "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(servers.get(server).state()).isEqualTo("ACTIVE");
        assertThat(restore(server).changed()).isFalse();
        assertThat(lifecycleMapper.history(server)).hasSize(2);
    }

    @Test
    void archivedServerDeniesEstablishmentExtensionRuleConsentAndOrdinaryWrites() {
        UUID server = open();
        var grant =
                direct(
                        admin,
                        server,
                        other,
                        clock.instant().plusSeconds(1000),
                        "source",
                        "archived-source");
        var app = submit(member, server, "pending", "archived-review-app");
        archive(server);
        assertCode(
                () -> submit(member, server, "request", "archived-submit"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> direct(admin, server, member, null, "new", "archived-grant"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                grant.entitlementId(),
                                null,
                                "extend",
                                true,
                                "\"v0\"",
                                "extend"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> renew(other, server, grant.entitlementId(), "renew", "archived-renew"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        reviews.decide(
                                admin,
                                server,
                                app.applicationId(),
                                "APPROVE",
                                null,
                                null,
                                true,
                                "\"v1\"",
                                "approve"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(() -> accept(member, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(() -> qualify(visitor, server, null), ApiErrorCode.STATE_CONFLICT);
        assertCode(
                () -> management.intake(admin, server, "OPEN", "open", true, etag(server), "open"),
                ApiErrorCode.STATE_CONFLICT);
        assertCode(
                () -> management.rules(admin, server, "new", true, etag(server), "rules"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(service.available(member).items()).isEmpty();
    }

    @Test
    void archivedBanAndAppealGovernanceUsesExistingScopePasswordAndSelfConflict() {
        UUID server = create(true);
        management.assign(admin, server, id(member), null, "scope", true, etag(server), "assign");
        archive(server);
        UUID ban = ban(member, server, other, null, "ban while archived", "archived-ban-create");
        var appeal =
                banService.submitAppeal(
                        other, server, ban, "appeal", true, "\"v0\"", "archived-appeal");
        assertCode(
                () -> ban(member, server, member, null, "self", "archived-self-ban"),
                ApiErrorCode.ACCESS_DENIED);
        assertCode(
                () -> ban(other, server, visitor, null, "wrong scope", "archived-wrong-ban"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        banService.review(
                                member, server, appeal.id(), "ACCEPT", null, "0", true, "\"v0\""),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(member);
        assertThat(
                        banService
                                .review(
                                        member,
                                        server,
                                        appeal.id(),
                                        "ACCEPT",
                                        null,
                                        "0",
                                        true,
                                        "\"v0\"")
                                .state())
                .isEqualTo("ACCEPTED");
        assertThat(servers.get(server).state()).isEqualTo("ARCHIVED");
        assertThat(service.available(other).items()).isEmpty();
        assertThat(reviewMapper.own(id(other), server)).isEmpty();
    }

    @Test
    void archivedBanLiftAndPendingAppealExpiryNeverRestoreServerOrEntitlement() {
        UUID server = create(true);
        UUID ban =
                ban(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "ban",
                        "archive-expiring-ban");
        var appeal =
                banService.submitAppeal(
                        member, server, ban, "appeal", true, "\"v0\"", "archive-expiring-appeal");
        archive(server);
        clock.advance(1);
        assertThat(banLifecycle.expireBatch(10)).isOne();
        assertThat(banMapper.appeal(appeal.id()).state()).isEqualTo("MOOT");
        UUID next = ban(admin, server, member, null, "new ban", "archive-lift-ban");
        assertThat(banService.lift(admin, server, next, "lift", true, "\"v0\"").state())
                .isEqualTo("LIFTED");
        assertThat(servers.get(server).state()).isEqualTo("ARCHIVED");
    }

    @Test
    void entitlementAndVisitorSupportDeadlinesContinueWhileArchived() {
        UUID server = create(true);
        qualify(visitor, server, clock.instant().plusSeconds(1));
        var visitorEntitlement =
                direct(admin, server, visitor, null, "visitor", "archive-visitor-entitlement");
        var memberEntitlement =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "member",
                        "archive-member-entitlement");
        archive(server);
        clock.advance(1);
        assignments.reconcileExpiredBatch(10);
        entitlementLifecycle.expireBatch(10);
        restore(server);
        assertThat(reviewMapper.entitlement(visitorEntitlement.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(reviewMapper.entitlement(memberEntitlement.entitlementId()).state())
                .isEqualTo("EXPIRED");
        assertThat(servers.get(server).intake()).isEqualTo("PAUSED");
    }

    @Test
    void archiveDoesNotChangeStillEffectiveEntitlementOrRuleAcceptance() {
        UUID server = create(true);
        var grant = direct(admin, server, member, null, "member", "archive-preserve-entitlement");
        var accepted = accept(member, server);
        var before = reviewMapper.entitlement(grant.entitlementId());
        archive(server);
        restore(server);
        assertThat(reviewMapper.entitlement(grant.entitlementId())).isEqualTo(before);
        assertThat(service.own(member, server)).isEqualTo(accepted);
        assertThat(reviews.ownEntitlements(member, server).getFirst().state()).isEqualTo("ACTIVE");
    }

    @Test
    void lifecycleHistoryAndArchivedConfigurationAreScopedPrivateImmutableAndCanonical() {
        UUID server = create(true), foreign = create(true);
        management.assign(admin, server, id(member), null, "scope", true, etag(server), "scope");
        serverLifecycle.change(
                admin,
                server,
                "ARCHIVE",
                "  private archive reason  ",
                true,
                etag(server),
                "archive");
        assertThat(serverLifecycle.history(member, server).getFirst().reason())
                .isEqualTo("private archive reason");
        assertThat(management.detail(member, server).state()).isEqualTo("ARCHIVED");
        assertThat(management.managed(member).items())
                .extracting(ServerManagementService.Item::serverId)
                .containsExactly(server);
        assertCode(() -> serverLifecycle.history(other, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(() -> serverLifecycle.history(member, foreign), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.server_lifecycle_changes SET reason='tamper'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.server_lifecycle_changes").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void missingRequiredLifecycleNoticeRollsBackArchiveClosuresHistoryAndRevisions() {
        UUID server = open();
        var app = submit(member, server, "pending", "archive-rollback-app");
        var before = servers.get(server);
        String revision = platformRevision();
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_archive_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_archive_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='SERVER_ARCHIVED') EXECUTE FUNCTION laslog.fixture_skip_archive_notice()")
                .update();
        try {
            assertCode(() -> archive(server), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_archive_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_archive_notice()").update();
        }
        assertThat(servers.get(server)).isEqualTo(before);
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(lifecycleMapper.history(server)).isEmpty();
        assertThat(platformRevision()).isEqualTo(revision);
    }

    @Test
    void failedApplicationClosureAndRestoreAuditRollBackWholeLifecycle() {
        UUID server = open();
        var app = submit(member, server, "pending", "archive-closure-failure");
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_reject_archive_close CHECK(kind<>'WHITELIST_APPLICATION_ENDED') NOT VALID")
                .update();
        try {
            assertCode(() -> archive(server), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_reject_archive_close")
                    .update();
        }
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        archive(server);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT fixture_reject_restore CHECK(action<>'SERVER_RESTORED') NOT VALID")
                .update();
        try {
            assertCode(() -> restore(server), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_audit_events DROP CONSTRAINT fixture_reject_restore")
                    .update();
        }
        assertThat(servers.get(server).state()).isEqualTo("ARCHIVED");
        assertThat(lifecycleMapper.history(server)).hasSize(1);
    }

    @Test
    void lifecycleFinalSqlRechecksSsoAndOriginalPasswordDeadline() throws Exception {
        UUID one = create(true);
        waitDuringBan(() -> archive(one), 61, "SERVER_ARCHIVED");
        assertThat(servers.get(one).state()).isEqualTo("ACTIVE");
        recent(admin);
        clock.advance(899);
        UUID two = create(true);
        waitDuringBan(() -> archive(two), 2, "SERVER_ARCHIVED");
        assertThat(servers.get(two).state()).isEqualTo("ACTIVE");
        assertThat(lifecycleMapper.history(two)).isEmpty();
    }

    @Test
    void archiveAndSubmitSerializeWithoutLeavingPendingOnArchivedServer() throws Exception {
        UUID server = open();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var submit =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    ServerRulesAcceptanceIntegrationTest.this.submit(
                                            member, server, "race", "archive-submit-race");
                                } catch (ApiException denied) {
                                    assertThat(denied.code())
                                            .isIn(
                                                    ApiErrorCode.RESOURCE_NOT_FOUND,
                                                    ApiErrorCode.PRECONDITION_FAILED);
                                }
                                return null;
                            });
            var archive =
                    executor.submit(
                            () -> {
                                start.await();
                                return archive(server);
                            });
            start.countDown();
            submit.get(15, TimeUnit.SECONDS);
            archive.get(15, TimeUnit.SECONDS);
        }
        assertThat(servers.get(server).state()).isEqualTo("ARCHIVED");
        assertThat(applicationMapper.pending(id(member), server)).isNull();
        assertThat(applicationMapper.own(id(member), server))
                .allMatch(a -> a.state().equals("CLOSED"));
    }

    @Test
    void simultaneousArchiveHasOneVersionWinnerAndOneHistory() throws Exception {
        UUID server = create(true);
        String expected = etag(server);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> change =
                    () -> {
                        start.await();
                        try {
                            serverLifecycle.change(
                                    admin, server, "ARCHIVE", "reason", true, expected, "race");
                            return true;
                        } catch (ApiException stale) {
                            assertThat(stale.code()).isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                            return false;
                        }
                    };
            var a = executor.submit(change);
            var b = executor.submit(change);
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(lifecycleMapper.history(server)).hasSize(1);
    }

    private ServerLifecycleService.Result archive(UUID server) {
        return serverLifecycle.change(
                admin, server, "ARCHIVE", "archive reason", true, etag(server), "archive");
    }

    @Test
    void independentSourcesAggregateUnionAndRemovalFallsBackWithoutEditingShortSource() {
        UUID server = create(true);
        Instant shortExpiry = clock.instant().plusSeconds(100),
                longExpiry = clock.instant().plusSeconds(1000);
        var a = direct(admin, server, member, shortExpiry, "short", "multiple-short-key");
        var original = reviewMapper.entitlement(a.entitlementId());
        var b = direct(admin, server, member, longExpiry, "long", "multiple-long-key");
        var before = entitlementGovernance.ownSupport(member, server);
        assertThat(before.sourceIds())
                .containsExactlyInAnyOrder(a.entitlementId(), b.entitlementId());
        assertThat(before.effectiveUntil()).isEqualTo(longExpiry);
        assertThat(before.nextRecheckAt()).isEqualTo(shortExpiry);
        entitlementGovernance.remove(
                admin, server, b.entitlementId(), "remove exact source", true, "\"v0\"", "remove");
        var after = entitlementGovernance.ownSupport(member, server);
        assertThat(after.sourceIds()).containsExactly(a.entitlementId());
        assertThat(after.effectiveUntil()).isEqualTo(shortExpiry);
        assertThat(reviewMapper.entitlement(a.entitlementId())).isEqualTo(original);
        assertThat(after.revision()).isNotEqualTo(before.revision());
    }

    @Test
    void indefiniteSourceDominatesButExpiryReadDoesNotWaitForWorkerOrStoredRevision() {
        UUID server = create(true);
        var expiry = clock.instant().plusSeconds(1);
        var a = direct(admin, server, member, expiry, "short", "multiple-time-short");
        var b = direct(admin, server, member, null, "unbounded", "multiple-time-long");
        var before = entitlementGovernance.ownSupport(member, server);
        assertThat(before.effectiveUntil()).isNull();
        clock.advance(1);
        var after = entitlementGovernance.ownSupport(member, server);
        assertThat(after.sourceIds()).containsExactly(b.entitlementId());
        assertThat(after.revision()).isEqualTo(before.revision());
        assertThat(reviewMapper.entitlement(a.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(after.nextRecheckAt()).isNull();
    }

    @Test
    void visitorSupportCapsEachSourceAndLastLossPreservesIndependentMemberSources() {
        UUID server = create(true);
        var supportExpiry = clock.instant().plusSeconds(20);
        var qualification = qualify(visitor, server, supportExpiry);
        var a = direct(admin, server, visitor, null, "visitor indefinite", "multiple-visitor-a");
        var b =
                direct(
                        admin,
                        server,
                        visitor,
                        clock.instant().plusSeconds(10),
                        "visitor short",
                        "multiple-visitor-b");
        var visitorSupport = entitlementGovernance.ownSupport(visitor, server);
        assertThat(visitorSupport.effectiveUntil()).isEqualTo(supportExpiry);
        assertThat(visitorSupport.nextRecheckAt()).isEqualTo(clock.instant().plusSeconds(10));
        entry.promote(id(visitor));
        org.las.log.test.PeopleFixtures.ready(jdbc, id(visitor));
        var c = direct(admin, server, visitor, null, "member", "multiple-member-c");
        revoke(qualification.id());
        assertThat(entitlementGovernance.ownSupport(visitor, server).sourceIds())
                .containsExactly(c.entitlementId());
        assertThat(reviewMapper.entitlement(a.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(reviewMapper.entitlement(b.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(reviewMapper.entitlement(c.entitlementId()).state()).isEqualTo("ACTIVE");
    }

    @Test
    void demotionEndsAllMemberSourcesAndKeepsSupportedVisitorSourceForSameServer() {
        UUID server = create(true);
        qualify(visitor, server, null);
        var visitorSource =
                direct(admin, server, visitor, null, "visitor", "multiple-demote-visitor");
        entry.promote(id(visitor));
        org.las.log.test.PeopleFixtures.ready(jdbc, id(visitor));
        var a = direct(admin, server, visitor, null, "member a", "multiple-demote-a");
        var b = direct(admin, server, visitor, null, "member b", "multiple-demote-b");
        var impact = accessGovernance.accessImpact(admin, id(visitor), "DEMOTE");
        assertThat(impact.impacts().stream().filter(i -> i.domain().equals("server-entitlements")))
                .hasSize(2);
        accessGovernance.changeAccess(
                admin,
                id(visitor),
                "DEMOTE",
                "demote",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        assertThat(entitlementGovernance.ownSupport(visitor, server).sourceIds())
                .containsExactly(visitorSource.entitlementId());
        for (var id : List.of(a.entitlementId(), b.entitlementId()))
            assertThat(reviewMapper.entitlement(id).state()).isEqualTo("MEMBERSHIP_REMOVAL");
    }

    @Test
    void renewalTargetsOneSourceAndExpiryReplacementCanCoexistWithOtherSource() {
        UUID server = open();
        var a =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "renew source",
                        "multiple-renew-a");
        var b =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "other source",
                        "multiple-renew-b");
        assertThat(applications.own(member, server).renewalCandidates()).hasSize(2);
        var renewal = renew(member, server, a.entitlementId(), "renew a", "multiple-renew-app");
        clock.advance(1);
        var result = reviewRenewal(admin, server, renewal.applicationId(), "APPROVE", null, null);
        var replacement = result.application().renewalOutcome().entitlementId();
        assertThat(result.application().renewalOutcome().mode()).isEqualTo("REPLACED");
        assertThat(entitlementGovernance.ownSupport(member, server).sourceIds())
                .containsExactlyInAnyOrder(b.entitlementId(), replacement);
        assertThat(reviewMapper.entitlement(a.entitlementId()).state()).isEqualTo("EXPIRED");
        assertThat(reviewMapper.entitlement(b.entitlementId()).revision()).isZero();
    }

    @Test
    void surrenderOneSourceKeepsOtherSupportAndOnlyClosesAttachedRenewal() {
        UUID server = open();
        var a =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(100),
                        "a",
                        "multiple-surrender-a");
        var b =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1000),
                        "b",
                        "multiple-surrender-b");
        var renewal =
                renew(member, server, b.entitlementId(), "renew b", "multiple-surrender-renew");
        entitlementGovernance.surrender(
                member, server, a.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(applicationMapper.get(renewal.applicationId()).state()).isEqualTo("SUBMITTED");
        assertThat(entitlementGovernance.ownSupport(member, server).sourceIds())
                .containsExactly(b.entitlementId());
        entitlementGovernance.surrender(
                member, server, b.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(applicationMapper.get(renewal.applicationId()).endReason())
                .isEqualTo("ENTITLEMENT_ENDED");
        assertThat(entitlementGovernance.ownSupport(member, server).sourceIds()).isEmpty();
    }

    @Test
    void bansAndArchiveStayIndependentFromPositiveAggregatedSupport() {
        UUID server = create(true);
        var a = direct(admin, server, member, null, "a", "multiple-restriction-a");
        var b = direct(admin, server, member, null, "b", "multiple-restriction-b");
        UUID ban = ban(admin, server, member, null, "ban", "multiple-restriction-ban");
        archive(server);
        assertThat(entitlementGovernance.ownSupport(member, server).sourceIds())
                .containsExactlyInAnyOrder(a.entitlementId(), b.entitlementId());
        assertThat(banMapper.ban(ban).state()).isEqualTo("ACTIVE");
        restore(server);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                a.entitlementId(),
                                null,
                                "blocked",
                                true,
                                "\"v0\"",
                                "extend"),
                ApiErrorCode.SERVER_BANNED);
    }

    @Test
    void projectionFailureAndZeroRowWriteRollBackGrantAndReceipt() {
        UUID server = create(true);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_support_source() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_support_source BEFORE INSERT ON laslog.whitelist_support_sources FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_support_source()")
                .update();
        try {
            assertCode(
                    () -> direct(admin, server, member, null, "source", "multiple-zero-row"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_support_source ON laslog.whitelist_support_sources")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_support_source()").update();
        }
        assertThat(reviewMapper.own(id(member), server)).isEmpty();
        assertThat(entitlementGovernance.ownSupport(member, server).sourceIds()).isEmpty();
        assertThat(entitlementGovernanceMapper.receipt(id(admin), server, "multiple-zero-row"))
                .isNull();
    }

    @Test
    void projectionRollbackRestoresRemovedSourceAndAggregateAtomically() {
        UUID server = create(true);
        var a = direct(admin, server, member, null, "a", "multiple-rollback-a");
        var b = direct(admin, server, member, null, "b", "multiple-rollback-b");
        var before = entitlementGovernance.ownSupport(member, server);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_multi_notice CHECK(kind<>'WHITELIST_ENTITLEMENT_CHANGED') NOT VALID")
                .update();
        try {
            assertCode(
                    () ->
                            entitlementGovernance.remove(
                                    admin,
                                    server,
                                    a.entitlementId(),
                                    "remove",
                                    true,
                                    "\"v0\"",
                                    "remove"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_multi_notice")
                    .update();
        }
        assertThat(entitlementGovernance.ownSupport(member, server)).isEqualTo(before);
        assertThat(reviewMapper.entitlement(a.entitlementId()).state()).isEqualTo("ACTIVE");
        assertThat(reviewMapper.entitlement(b.entitlementId()).state()).isEqualTo("ACTIVE");
    }

    @Test
    void lifecycleNotifiesDistinctAffectedPrincipalsWithoutCopyingPrivateReason() {
        UUID server = open();
        management.assign(admin, server, id(member), null, "role", true, etag(server), "role");
        submit(member, server, "pending", "archive-notify-pending");
        direct(admin, server, other, null, "holder", "archive-notify-holder");
        ban(admin, server, visitor, null, "restriction", "archive-notify-ban");
        serverLifecycle.change(
                admin,
                server,
                "ARCHIVE",
                "private lifecycle reason",
                true,
                etag(server),
                "archive");
        UUID event = lifecycleMapper.history(server).getFirst().eventId();
        assertThat(
                        jdbc.sql(
                                        "SELECT recipient_id FROM laslog.platform_notification_outbox WHERE event_id=:event AND kind='SERVER_ARCHIVED'")
                                .param("event", event)
                                .query(UUID.class)
                                .list())
                .containsExactlyInAnyOrder(id(admin), id(member), id(other), id(visitor));
        assertThat(
                        jdbc.sql(
                                        "SELECT row_to_json(o)::text FROM laslog.platform_notification_outbox o WHERE event_id=:event LIMIT 1")
                                .param("event", event)
                                .query(String.class)
                                .single())
                .doesNotContain("private lifecycle reason");
    }

    @Test
    void archivedIntakeDatabaseConstraintAndLifecycleInputCannotBeBypassed() {
        UUID server = create(true);
        for (String reason : List.of("", "x".repeat(513), "bad\nreason"))
            assertCode(
                    () ->
                            serverLifecycle.change(
                                    admin,
                                    server,
                                    "ARCHIVE",
                                    reason,
                                    true,
                                    etag(server),
                                    "invalid"),
                    ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () ->
                        serverLifecycle.change(
                                admin,
                                server,
                                "ARCHIVE",
                                "reason",
                                false,
                                etag(server),
                                "unconfirmed"),
                ApiErrorCode.INVALID_REQUEST);
        archive(server);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.managed_servers SET application_intake='OPEN' WHERE server_id=:id")
                                        .param("id", server)
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        governance.accessState(id(admin), true, true);
        assertCode(() -> restore(server), ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    @Test
    void actualV29UpgradePreservesActiveConfigurationAndStartsNoLifecycleOrDeletion()
            throws Exception {
        String database = "archive_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("29")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID server = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved server',now(),now())")
                    .param("id", server)
                    .update();
            String legacyConfiguration =
                    """
                    SELECT server_id, name, summary, state, application_intake, revision,
                           current_rules_id, rules_version, created_at, updated_at
                    FROM laslog.managed_servers
                    """;
            var before = fixture.sql(legacyConfiguration).query().singleRow();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(fixture.sql(legacyConfiguration).query().singleRow()).isEqualTo(before);
            assertThat(
                            fixture.sql(
                                            "SELECT connection_address_override, CAST(display_fields AS text) AS fields FROM laslog.managed_servers")
                                    .query()
                                    .singleRow())
                    .containsEntry("connection_address_override", null)
                    .containsEntry("fields", "[]");
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.server_lifecycle_changes")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.server_deletion_requests")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.whitelist_applications")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private ServerLifecycleService.Result restore(UUID server) {
        return serverLifecycle.change(
                admin, server, "RESTORE", "restore reason", true, etag(server), "restore");
    }

    @Test
    void attachedMemberInvitationPromotesAndAddsSourcesWithoutOverwritingVisitorSource() {
        prepareReadyPromotion(visitor);
        UUID one = create(true), two = create(true);
        var qualification = qualify(visitor, one, null);
        var old =
                direct(
                        admin,
                        one,
                        visitor,
                        clock.instant().plusSeconds(100),
                        "visitor old",
                        "member-invite-old-source");
        var before = reviewMapper.entitlement(old.entitlementId());
        assertCode(() -> service.preview(visitor, two), ApiErrorCode.RESOURCE_NOT_FOUND);
        var invitation =
                attached(
                        List.of(memberGrant(one, null), memberGrant(two, null)),
                        id(visitor),
                        "member-invite-sources");
        var inspection = invitations.inspect(visitor, invitation.token(), "inspect");
        assertThat(inspection.memberServers())
                .hasSize(2)
                .allMatch(org.las.log.platform.entry.MemberInvitationOwner.Offer::usable);
        var result =
                invitations.redeem(
                        visitor, invitation.token(), true, memberConsents(inspection), "redeem");
        assertThat(result.entitlementIds()).hasSize(2);
        assertThat(entry.profile(id(visitor)).member()).isTrue();
        assertThat(reviewMapper.entitlement(old.entitlementId())).isEqualTo(before);
        assertThat(entitlementGovernance.ownSupport(visitor, one).sourceIds()).hasSize(2);
        for (UUID source : result.entitlementIds()) {
            var row = reviewMapper.entitlement(source);
            assertThat(row.source()).isEqualTo("MEMBER_INVITATION");
            assertThat(row.eligibility()).isEqualTo("MEMBER");
            assertThat(row.applicationId()).isNull();
            var detail = entitlementGovernance.own(visitor, row.serverId(), source);
            assertThat(detail.invitation().issuerPrincipalId()).isEqualTo(id(admin));
            assertThat(detail.invitation().invitationId()).isEqualTo(invitation.invitationId());
            assertThat(detail.grant()).isNull();
        }
        revoke(qualification.id());
        assertThat(reviewMapper.entitlement(old.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(entitlementGovernance.ownSupport(visitor, one).sourceIds()).hasSize(1);
    }

    @Test
    void unenteredProspectReadsOnlyInvitationRulesAndDefersTheIndependentSource() {
        UUID server = create(true);
        var prospect = actor(false, false);
        assertCode(() -> service.preview(prospect, server), ApiErrorCode.ACCESS_DENIED);
        var expiry = clock.instant().plusSeconds(40 * 86400L);
        var invitation =
                attached(List.of(memberGrant(server, expiry)), null, "member-invite-unentered");
        var inspection = invitations.inspect(prospect, invitation.token(), "inspect");
        assertThat(inspection.memberServers().getFirst().rules()).isEqualTo("First rules");
        assertThat(entry.findPrincipal(prospect.issuer(), prospect.subject())).isNull();
        var result =
                invitations.redeem(
                        prospect, invitation.token(), true, memberConsents(inspection), "redeem");
        assertThat(result.relationship()).isEqualTo("MEMBER");
        assertThat(result.deferredState()).isEqualTo("PENDING");
        assertThat(result.entitlementIds()).isEmpty();
        assertThat(reviewMapper.own(id(prospect), server)).isEmpty();
        org.las.log.test.PeopleFixtures.ready(jdbc, id(prospect));
        invitations.activateDeferred(prospect, id(prospect), "post-commit-wake");
        var bundle = invitations.ownBundle(prospect, invitation.invitationId(), "own");
        assertThat(bundle.state()).isEqualTo("APPLIED");
        assertThat(reviewMapper.entitlement(bundle.entitlementIds().getFirst()).expiresAt())
                .isEqualTo(expiry);
        assertThat(mapper.find(id(prospect), server, servers.get(server).rulesId())).isNotNull();
        assertThat(entry.invitation(invitation.invitationId()).state()).isEqualTo("EXHAUSTED");
    }

    @Test
    void attachedSigningNeedsInitiatingPasswordReasonCanonicalScopesAndCurrentServerVersions() {
        UUID server = create(true);
        clearPassword(admin);
        assertCode(
                () ->
                        attached(
                                List.of(memberGrant(server, null)),
                                null,
                                "member-invite-no-password"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        var another = relogin(admin);
        var command =
                new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                        "MEMBER_INVITATION",
                        null,
                        1,
                        7,
                        List.of(),
                        List.of(memberGrant(server, null)),
                        "reason");
        assertCode(
                () -> invitations.issue(another, command, "member-invite-other-login", "issue"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        assertCode(
                () ->
                        attached(
                                List.of(memberGrant(server, null), memberGrant(server, null)),
                                null,
                                "member-invite-duplicate"),
                ApiErrorCode.INVALID_REQUEST);
        var old = memberGrant(server, null);
        management.profile(admin, server, "Changed", null, true, etag(server), "edit");
        assertCode(
                () -> attached(List.of(old), null, "member-invite-stale-sign"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertCode(
                () ->
                        attached(
                                List.of(memberGrant(create(false), null)),
                                null,
                                "member-invite-no-rules"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
    }

    @Test
    void changedRulesOrMissingConsentRollsBackMembershipAndAllAttachedSources() {
        prepareReadyPromotion(visitor);
        UUID one = create(true), two = create(true);
        var invitation =
                attached(
                        List.of(memberGrant(one, null), memberGrant(two, null)),
                        id(visitor),
                        "member-invite-rules");
        var inspection = invitations.inspect(visitor, invitation.token(), "inspect");
        assertCode(
                () ->
                        invitations.redeem(
                                visitor, invitation.token(), true, List.of(), "missing-consents"),
                ApiErrorCode.CURRENT_RULES_ACCEPTANCE_REQUIRED);
        management.rules(admin, two, "New current rules", true, etag(two), "publish");
        assertCode(
                () ->
                        invitations.redeem(
                                visitor,
                                invitation.token(),
                                true,
                                memberConsents(inspection),
                                "old-consent"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(entry.profile(id(visitor)).member()).isFalse();
        assertThat(entry.invitation(invitation.invitationId()).redeemed()).isZero();
        assertThat(reviewMapper.own(id(visitor), one)).isEmpty();
        assertThat(mapper.find(id(visitor), one, servers.get(one).rulesId())).isNull();
        var fresh = invitations.inspect(visitor, invitation.token(), "fresh");
        assertThat(
                        invitations
                                .redeem(
                                        visitor,
                                        invitation.token(),
                                        true,
                                        memberConsents(fresh),
                                        "redeem")
                                .entitlementIds())
                .hasSize(2);
    }

    @Test
    void banOrPendingApplicationPreventsWholeAttachedRedemptionWithoutConsuming() {
        UUID one = create(true), two = open();
        qualify(visitor, two, null);
        accept(visitor, two);
        var invitation =
                attached(
                        List.of(memberGrant(one, null), memberGrant(two, null)),
                        id(visitor),
                        "member-invite-blocked");
        var inspection = invitations.inspect(visitor, invitation.token(), "inspect");
        submit(visitor, two, "pending", "member-invite-pending-app");
        assertCode(
                () ->
                        invitations.redeem(
                                visitor,
                                invitation.token(),
                                true,
                                memberConsents(inspection),
                                "redeem"),
                ApiErrorCode.APPLICATION_ALREADY_PENDING);
        UUID ban = ban(admin, two, visitor, null, "ban", "member-invite-ban");
        var fresh = invitations.inspect(visitor, invitation.token(), "fresh");
        assertCode(
                () ->
                        invitations.redeem(
                                visitor, invitation.token(), true, memberConsents(fresh), "redeem"),
                ApiErrorCode.SERVER_BANNED);
        assertThat(entry.profile(id(visitor)).member()).isFalse();
        assertThat(entry.invitation(invitation.invitationId()).redeemed()).isZero();
        assertThat(reviewMapper.own(id(visitor), one)).isEmpty();
        assertThat(banMapper.ban(ban).state()).isEqualTo("ACTIVE");
    }

    @Test
    void archivedOrExpiredAttachedScopeShowsSafeUnavailableAndCannotPartiallyRedeem() {
        UUID server = create(true);
        var invitation =
                attached(List.of(memberGrant(server, null)), id(visitor), "member-invite-archived");
        archive(server);
        var inspected = invitations.inspect(visitor, invitation.token(), "inspect");
        var offer = inspected.memberServers().getFirst();
        assertThat(offer.usable()).isFalse();
        assertThat(offer.rules()).isNull();
        assertThat(offer.name()).isNull();
        assertCode(
                () ->
                        invitations.redeem(
                                visitor,
                                invitation.token(),
                                true,
                                List.of(
                                        new org.las.log.platform.entry.MemberInvitationOwner
                                                .Consent(server, UUID.randomUUID(), "1", "1")),
                                "redeem"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        restore(server);
        var shortInvite =
                attached(
                        List.of(memberGrant(server, clock.instant().plusSeconds(1))),
                        id(visitor),
                        "member-invite-expiry");
        var consent = memberConsents(invitations.inspect(visitor, shortInvite.token(), "inspect"));
        clock.advance(1);
        assertCode(
                () -> invitations.redeem(visitor, shortInvite.token(), true, consent, "redeem"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        assertThat(entry.profile(id(visitor)).member()).isFalse();
    }

    @Test
    void repeatedAttachedRedemptionNeverRevivesSourceOrMembershipAndAlreadyMemberConsumesNothing() {
        prepareReadyPromotion(visitor);
        UUID server = create(true);
        var invitation =
                attached(List.of(memberGrant(server, null)), id(visitor), "member-invite-replay");
        var first =
                invitations.redeem(
                        visitor,
                        invitation.token(),
                        true,
                        memberConsents(invitations.inspect(visitor, invitation.token(), "inspect")),
                        "redeem");
        UUID source = first.entitlementIds().getFirst();
        entitlementGovernance.surrender(visitor, server, source, true, "\"v0\"", "surrender");
        var impact = accessGovernance.accessImpact(admin, id(visitor), "DEMOTE");
        accessGovernance.changeAccess(
                admin,
                id(visitor),
                "DEMOTE",
                "demote",
                true,
                impact.revision(),
                impact.impactDigest(),
                "demote");
        var repeated = invitations.redeem(visitor, invitation.token(), true, "repeat");
        assertThat(repeated.repeated()).isTrue();
        assertThat(repeated.entitlementIds()).containsExactly(source);
        assertThat(entry.profile(id(visitor)).member()).isFalse();
        assertThat(reviewMapper.entitlement(source).state()).isEqualTo("VOLUNTARY_SURRENDER");
        var another =
                attached(
                        List.of(memberGrant(server, null)),
                        id(member),
                        "member-invite-already-member");
        assertThat(
                        invitations
                                .redeem(member, another.token(), true, "already-member")
                                .entitlementIds())
                .isEmpty();
        assertThat(entry.invitation(another.invitationId()).redeemed()).isZero();
    }

    @Test
    void targetMismatchMissingOwnerAndRequiredSourceNoticeFailClosedWithoutHalfPromotion() {
        prepareReadyPromotion(visitor);
        UUID server = create(true);
        var invitation =
                attached(
                        List.of(memberGrant(server, null)), id(visitor), "member-invite-integrity");
        assertCode(
                () -> invitations.inspect(other, invitation.token(), "wrong-target"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        var legacy =
                new org.las.log.platform.entry.PlatformEntryService(
                        entry,
                        access,
                        sessions,
                        new org.las.log.platform.entry.InvitationSecrets(
                                new SecurityStateProperties(
                                        true,
                                        "fixture",
                                        Map.of(
                                                "fixture",
                                                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="))),
                        clock,
                        transactions);
        assertCode(
                () -> legacy.redeem(visitor, invitation.token(), true, List.of(), "missing-owner"),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var consents = memberConsents(invitations.inspect(visitor, invitation.token(), "inspect"));
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_invite_notice CHECK(kind<>'WHITELIST_ENTITLEMENT_CHANGED') NOT VALID")
                .update();
        try {
            assertCode(
                    () -> invitations.redeem(visitor, invitation.token(), true, consents, "redeem"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_invite_notice")
                    .update();
        }
        assertThat(entry.profile(id(visitor)).member()).isFalse();
        assertThat(entry.invitation(invitation.invitationId()).redeemed()).isZero();
        assertThat(entry.redemption(invitation.invitationId(), id(visitor))).isNull();
        assertThat(reviewMapper.own(id(visitor), server)).isEmpty();
    }

    @Test
    void attachedDeadlineDuringFinalSqlRollsBackRulesMembershipSourcesAndCapacity()
            throws Exception {
        prepareReadyPromotion(visitor);
        UUID server = create(true);
        var invitation =
                attached(
                        List.of(memberGrant(server, clock.instant().plusSeconds(1))),
                        id(visitor),
                        "member-invite-final-deadline");
        var consents = memberConsents(invitations.inspect(visitor, invitation.token(), "inspect"));
        waitDuringBan(
                () -> invitations.redeem(visitor, invitation.token(), true, consents, "redeem"),
                1,
                "WHITELIST_ENTITLEMENT_CHANGED");
        assertThat(entry.profile(id(visitor)).member()).isFalse();
        assertThat(entry.invitation(invitation.invitationId()).redeemed()).isZero();
        assertThat(reviewMapper.own(id(visitor), server)).isEmpty();
        assertThat(mapper.find(id(visitor), server, servers.get(server).rulesId())).isNull();
    }

    @Test
    void attachedSnapshotAndSourceEvidenceAreImmutableAndSourceCannotBeForged() {
        UUID server = create(true);
        var invitation =
                attached(
                        List.of(memberGrant(server, null)), id(visitor), "member-invite-immutable");
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.member_invitation_servers SET expires_at=now()")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.member_invitation_seals SET reason='changed'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(
                        () ->
                                reviewMapper.insertEntitlement(
                                        new WhitelistReviewMapper.Entitlement(
                                                UUID.randomUUID(),
                                                id(member),
                                                server,
                                                null,
                                                "MEMBER_INVITATION",
                                                "MEMBER",
                                                clock.instant(),
                                                null,
                                                "ACTIVE",
                                                0,
                                                null)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(entry.invitation(invitation.invitationId()).redeemed()).isZero();
    }

    private void prepareReadyPromotion(EntryActor actor) {
        UUID principal = id(actor);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        jdbc.sql(
                        "INSERT INTO laslog.profile_contacts(principal_id,qq) VALUES(:id,'54321') ON CONFLICT DO NOTHING")
                .param("id", principal)
                .update();
    }

    private org.las.log.platform.entry.MemberInvitationOwner.Grant memberGrant(
            UUID server, Instant expiry) {
        return new org.las.log.platform.entry.MemberInvitationOwner.Grant(
                server, expiry, Long.toString(servers.get(server).revision()));
    }

    @Test
    void attachedSigningFinalAuditRechecksEntitlementExpiryAndPasswordEvidence() {
        UUID server = create(true);
        var command =
                new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                        "MEMBER_INVITATION",
                        null,
                        1,
                        7,
                        List.of(),
                        List.of(memberGrant(server, clock.instant().plusSeconds(1))),
                        "reason");
        assertCode(
                () ->
                        lateMemberSigning(1)
                                .issue(admin, command, "attached-sign-final-expiry", "sign"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.member_invitation_seals")
                                .query(Long.class)
                                .single())
                .isZero();
        recent(admin);
        clock.advance(899);
        var indefinite =
                new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                        "MEMBER_INVITATION",
                        null,
                        1,
                        7,
                        List.of(),
                        List.of(memberGrant(server, null)),
                        "reason");
        assertCode(
                () ->
                        lateMemberSigning(2)
                                .issue(admin, indefinite, "attached-sign-final-pwd", "sign"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.member_invitation_seals")
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void attachedSourceZeroRowWriteRollsBackWholeRedemption() {
        prepareReadyPromotion(visitor);
        UUID server = create(true);
        var invitation =
                attached(List.of(memberGrant(server, null)), id(visitor), "attached-zero-source");
        var consents = memberConsents(invitations.inspect(visitor, invitation.token(), "inspect"));
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_member_source() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_member_source BEFORE INSERT ON laslog.member_invitation_entitlements FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_member_source()")
                .update();
        try {
            assertCode(
                    () -> invitations.redeem(visitor, invitation.token(), true, consents, "redeem"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_member_source ON laslog.member_invitation_entitlements")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_member_source()").update();
        }
        assertThat(entry.profile(id(visitor)).member()).isFalse();
        assertThat(entry.invitation(invitation.invitationId()).redeemed()).isZero();
        assertThat(reviewMapper.own(id(visitor), server)).isEmpty();
    }

    @Test
    void attachedFinalPlaceHasOneMemberAndOneCompleteIndependentSource() throws Exception {
        prepareReadyPromotion(visitor);
        UUID server = create(true);
        var second = actor(false, true);
        prepareReadyPromotion(second);
        var invitation = attached(List.of(memberGrant(server, null)), null, "attached-final-place");
        var consents = memberConsents(invitations.inspect(visitor, invitation.token(), "inspect"));
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> first =
                    () -> {
                        start.await();
                        try {
                            invitations.redeem(
                                    visitor, invitation.token(), true, consents, "redeem");
                            return true;
                        } catch (ApiException denied) {
                            assertThat(denied.code())
                                    .isEqualTo(ApiErrorCode.INVITATION_UNAVAILABLE);
                            return false;
                        }
                    };
            Callable<Boolean> other =
                    () -> {
                        start.await();
                        try {
                            invitations.redeem(
                                    second, invitation.token(), true, consents, "redeem");
                            return true;
                        } catch (ApiException denied) {
                            assertThat(denied.code())
                                    .isEqualTo(ApiErrorCode.INVITATION_UNAVAILABLE);
                            return false;
                        }
                    };
            var a = executor.submit(first);
            var b = executor.submit(other);
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(entry.invitation(invitation.invitationId()).redeemed()).isOne();
        assertThat(
                        jdbc.sql("SELECT count(*) FROM laslog.member_invitation_entitlements")
                                .query(Long.class)
                                .single())
                .isOne();
        assertThat(List.of(entry.profile(id(visitor)).member(), entry.profile(id(second)).member()))
                .containsExactlyInAnyOrder(true, false);
    }

    @Test
    void actualV31UpgradeAddsNoMemberOfferOrSourceAndPreservesInvitationRows() throws Exception {
        String database = "member_invite_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            org.flywaydb.core.Flyway.configure().dataSource(source).target("31").load().migrate();
            var fixture = JdbcClient.create(source);
            UUID principal = UUID.randomUUID(), invitation = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:sub,false)")
                    .param("id", principal)
                    .param("sub", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.onboarding_invitations(invitation_id,issuer_principal_id,kind,max_redemptions,created_at,expires_at,key_id,token_digest) VALUES(:id,:issuer,'MEMBER_INVITATION',1,now(),now()+interval '7 days','fixture',:digest)")
                    .param("id", invitation)
                    .param("issuer", principal)
                    .param("digest", "a".repeat(64))
                    .update();
            var before =
                    fixture.sql("SELECT * FROM laslog.onboarding_invitations").query().singleRow();

            org.flywaydb.core.Flyway.configure().dataSource(source).load().migrate();

            assertThat(
                            fixture.sql("SELECT * FROM laslog.onboarding_invitations")
                                    .query()
                                    .singleRow())
                    .containsAllEntriesOf(before)
                    .containsEntry("attachments_revoked_at", null);
            for (String table :
                    List.of(
                            "member_invitation_seals",
                            "member_invitation_servers",
                            "member_invitation_entitlements",
                            "invitation_deferred_bundles"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .as(table)
                        .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private org.las.log.platform.entry.PlatformEntryService lateMemberSigning(long seconds) {
        var delayed =
                (EntryMapper)
                        java.lang.reflect.Proxy.newProxyInstance(
                                EntryMapper.class.getClassLoader(),
                                new Class<?>[] {EntryMapper.class},
                                (proxy, method, args) -> {
                                    Object result;
                                    try {
                                        result = method.invoke(entry, args);
                                    } catch (java.lang.reflect.InvocationTargetException failure) {
                                        throw failure.getCause();
                                    }
                                    if (method.getName().equals("audit")
                                            && args[0] instanceof PlatformJournal.Audit event
                                            && event.action().equals("INVITATION_ISSUE")
                                            && event.outcome().equals("SUCCEEDED"))
                                        clock.advance(seconds);
                                    return result;
                                });
        return new org.las.log.platform.entry.PlatformEntryService(
                delayed,
                access,
                sessions,
                new org.las.log.platform.entry.InvitationSecrets(
                        new SecurityStateProperties(
                                true,
                                "fixture",
                                Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="))),
                clock,
                transactions,
                null,
                passwords,
                new MemberInvitationEntitlementOwner(
                        memberInvitationMapper,
                        entry,
                        servers,
                        mapper,
                        applicationMapper,
                        reviewMapper,
                        entitlementLifecycle,
                        banPolicy,
                        clock));
    }

    private org.las.log.platform.entry.PlatformEntryService.Issued attached(
            List<org.las.log.platform.entry.MemberInvitationOwner.Grant> grants,
            UUID target,
            String key) {
        return invitations.issue(
                admin,
                new org.las.log.platform.entry.PlatformEntryService.IssueCommand(
                        "MEMBER_INVITATION",
                        target,
                        1,
                        7,
                        List.of(),
                        grants,
                        "member invitation reason"),
                key,
                "issue");
    }

    private List<org.las.log.platform.entry.MemberInvitationOwner.Consent> memberConsents(
            org.las.log.platform.entry.PlatformEntryService.Inspect inspect) {
        return inspect.memberServers().stream()
                .map(
                        s ->
                                new org.las.log.platform.entry.MemberInvitationOwner.Consent(
                                        s.serverId(),
                                        s.rulesId(),
                                        s.rulesVersion(),
                                        s.serverRevision()))
                .toList();
    }

    @Test
    void projectionCannotOverrideOriginalExpiryAndReadRecheckCatchesBoundary() {
        UUID server = create(true);
        var grant =
                direct(
                        admin,
                        server,
                        member,
                        clock.instant().plusSeconds(1),
                        "short",
                        "multiple-original-expiry");
        jdbc.sql(
                        "UPDATE laslog.whitelist_support_sources SET supported_until=NULL WHERE entitlement_id=:id")
                .param("id", grant.entitlementId())
                .update();
        var before = entitlementGovernance.ownSupport(member, server);
        clock.advance(1);
        assertThat(entitlementGovernance.ownSupport(member, server).sourceIds()).isEmpty();
        new org.springframework.transaction.support.TransactionTemplate(transactions)
                .execute(
                        status -> {
                            assertCode(() -> supports.recheck(before), ApiErrorCode.STATE_CONFLICT);
                            return null;
                        });
    }

    @Test
    void sourceCapacityIsBoundedAndFailedExtraGrantKeepsEveryExistingSource() {
        UUID server = create(true);
        for (int i = 0; i < 100; i++)
            direct(
                    admin,
                    server,
                    member,
                    null,
                    "independent source " + i,
                    "multiple-capacity-" + i);
        var before = entitlementGovernance.ownSupport(member, server);
        assertThat(before.sourceIds()).hasSize(100);
        assertCode(
                () -> direct(admin, server, member, null, "overflow", "multiple-capacity-overflow"),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assertThat(entitlementGovernance.ownSupport(member, server)).isEqualTo(before);
    }

    @Test
    void actualV30UpgradePreservesSourceAndBackfillsOnlyDerivedSupport() throws Exception {
        String database = "multiple_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("30")
                    .load()
                    .migrate();
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            var fixture = JdbcClient.create(source);
            UUID principal = UUID.randomUUID(),
                    server = UUID.randomUUID(),
                    entitlement = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:sub,false)")
                    .param("id", principal)
                    .param("sub", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved',now(),now())")
                    .param("id", server)
                    .update();
            new org.springframework.transaction.support.TransactionTemplate(
                            new org.springframework.jdbc.support.JdbcTransactionManager(source))
                    .execute(
                            status -> {
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_entitlements VALUES(:id,:principal,:server,null,'DIRECT_GRANT','MEMBER',now(),null,'ACTIVE',0,null)")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_direct_grants VALUES(:id,:principal,:server,:principal,'Preserved',true,now())")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                return null;
                            });
            String before =
                    fixture.sql("SELECT row_to_json(e)::text FROM laslog.whitelist_entitlements e")
                            .query(String.class)
                            .single();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT row_to_json(e)::text FROM laslog.whitelist_entitlements e")
                                    .query(String.class)
                                    .single())
                    .isEqualTo(before);
            assertThat(
                            fixture.sql(
                                            "SELECT entitlement_id FROM laslog.whitelist_support_sources")
                                    .query(UUID.class)
                                    .single())
                    .isEqualTo(entitlement);
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.whitelist_entitlements")
                                    .query(Long.class)
                                    .single())
                    .isOne();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM pg_indexes WHERE schemaname='laslog' AND indexname='whitelist_one_active_entitlement'")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void newSupportReconcilesExpiredEntitlementBeforeAnotherVisitorGrant() {
        UUID server = create(true);
        qualify(visitor, server, clock.instant().plusSeconds(1));
        var first = direct(admin, server, visitor, null, "first", "visitor-regrant-old");
        clock.advance(1);
        qualify(visitor, server, null);
        assertThat(reviewMapper.entitlement(first.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        var next = direct(admin, server, visitor, null, "new", "visitor-regrant-new");
        assertThat(next.entitlementId()).isNotEqualTo(first.entitlementId());
        assertThat(reviewMapper.entitlement(first.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
    }

    @Test
    void visitorRenewalAfterOwnNaturalExpiryCreatesNewVisitorSource() {
        UUID server = open();
        qualify(visitor, server, null);
        accept(visitor, server);
        var first =
                direct(
                        admin,
                        server,
                        visitor,
                        clock.instant().plusSeconds(1),
                        "first",
                        "visitor-renew-expiry");
        var app = renew(visitor, server, first.entitlementId(), "renew", "visitor-replace-key");
        clock.advance(1);
        var result = reviewRenewal(admin, server, app.applicationId(), "APPROVE", null, null);
        assertThat(result.application().renewalOutcome().mode()).isEqualTo("REPLACED");
        assertThat(reviewMapper.entitlement(first.entitlementId()).state()).isEqualTo("EXPIRED");
        assertThat(
                        reviewMapper
                                .entitlement(result.application().renewalOutcome().entitlementId())
                                .eligibility())
                .isEqualTo("VISITOR");
    }

    @Test
    void promotedHolderCannotReplayVisitorGrantOrExtendAfterSupportEnds() {
        UUID server = create(true);
        var support = qualify(visitor, server, null);
        var grant =
                direct(
                        admin,
                        server,
                        visitor,
                        clock.instant().plusSeconds(100),
                        "visitor",
                        "visitor-historical-key");
        entry.promote(id(visitor));
        revoke(support.id());
        assertCode(
                () ->
                        direct(
                                admin,
                                server,
                                visitor,
                                clock.instant().plusSeconds(100),
                                "visitor",
                                "visitor-historical-key"),
                ApiErrorCode.STATE_CONFLICT);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                server,
                                grant.entitlementId(),
                                null,
                                "extend",
                                true,
                                "\"v1\"",
                                "extend"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state())
                .isEqualTo("VISITOR_ACCESS_ENDED");
    }

    @Test
    void visitorBansBlockInitialRenewalGrantAndExtensionWithoutDeletingEntitlement() {
        UUID one = open(), two = open();
        qualify(visitor, one, null);
        qualify(visitor, two, null);
        accept(visitor, one);
        accept(visitor, two);
        var grant =
                direct(
                        admin,
                        one,
                        visitor,
                        clock.instant().plusSeconds(1000),
                        "visitor",
                        "visitor-ban-source");
        ban(admin, one, visitor, null, "ban", "visitor-ban-one");
        ban(admin, two, visitor, null, "ban", "visitor-ban-two");
        assertCode(
                () -> renew(visitor, one, grant.entitlementId(), "renew", "visitor-ban-renew"),
                ApiErrorCode.SERVER_BANNED);
        assertCode(
                () -> submit(visitor, two, "request", "visitor-ban-initial"),
                ApiErrorCode.SERVER_BANNED);
        assertCode(
                () -> direct(admin, two, visitor, null, "grant", "visitor-ban-grant"),
                ApiErrorCode.SERVER_BANNED);
        assertCode(
                () ->
                        entitlementGovernance.extend(
                                admin,
                                one,
                                grant.entitlementId(),
                                null,
                                "extend",
                                true,
                                "\"v0\"",
                                "extend"),
                ApiErrorCode.SERVER_BANNED);
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
    }

    @Test
    void shorteningSupportKeepsUnionAndExactDeadlineEndsPendingWithoutNewCooldown() {
        UUID server = open();
        var a = qualify(visitor, server, null);
        var b = qualify(visitor, server, clock.instant().plusSeconds(10));
        accept(visitor, server);
        var app = submit(visitor, server, "request", "visitor-shortened-app");
        assignments.changeExpiry(
                admin,
                a.id(),
                clock.instant().plusSeconds(1),
                "shorten",
                true,
                platformRevision(),
                "shorten");
        clock.advance(1);
        assertThat(assignments.reconcileExpiredBatch(100)).isOne();
        assertThat(applicationMapper.get(app.applicationId()).state()).isEqualTo("SUBMITTED");
        clock.advance(9);
        assertThat(assignments.reconcileExpiredBatch(100)).isOne();
        assertThat(applicationMapper.get(app.applicationId()).endReason())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(applications.own(visitor, server).cooldownUntil()).isNull();
        assertThat(visitorMapper.find(b.id()).state()).isEqualTo("EXPIRED");
    }

    @Test
    void simultaneousReviewAndSupportRemovalRequiresFreshInspectionOnRevisionConflict()
            throws Exception {
        UUID server = open();
        var support = qualify(visitor, server, null);
        accept(visitor, server);
        var app = submit(visitor, server, "request", "visitor-review-race");
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var review =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    reviews.decide(
                                            admin,
                                            server,
                                            app.applicationId(),
                                            "APPROVE",
                                            null,
                                            null,
                                            true,
                                            "\"v0\"",
                                            "race");
                                } catch (ApiException expected) {
                                    assertThat(expected.code())
                                            .isIn(
                                                    ApiErrorCode.PRECONDITION_FAILED,
                                                    ApiErrorCode.STATE_CONFLICT,
                                                    ApiErrorCode.RESOURCE_NOT_FOUND);
                                }
                                return null;
                            });
            var removal =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    revoke(support.id());
                                    return true;
                                } catch (ApiException conflict) {
                                    assertThat(conflict.code())
                                            .isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                                    return false;
                                }
                            });
            start.countDown();
            review.get(15, TimeUnit.SECONDS);
            if (!removal.get(15, TimeUnit.SECONDS)) {
                assertThat(visitorMapper.find(support.id()).state()).isEqualTo("ACTIVE");
                revoke(support.id());
            }
        }
        assertThat(applicationMapper.get(app.applicationId()).state()).isIn("APPROVED", "CLOSED");
        assertThat(reviewMapper.own(id(visitor), server))
                .noneMatch(e -> e.state().equals("ACTIVE"));
    }

    @Test
    void zeroRowEntitlementNoticeRollsBackLastSupportRemoval() {
        UUID server = create(true);
        var support = qualify(visitor, server, null);
        var grant = direct(admin, server, visitor, null, "visitor", "visitor-no-row-source");
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_visitor_end() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_visitor_end BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_ENTITLEMENT_CHANGED') EXECUTE FUNCTION laslog.fixture_skip_visitor_end()")
                .update();
        try {
            assertCode(() -> revoke(support.id()), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_visitor_end ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_visitor_end()").update();
        }
        assertThat(visitorMapper.find(support.id()).state()).isEqualTo("ACTIVE");
        assertThat(reviewMapper.entitlement(grant.entitlementId()).state()).isEqualTo("ACTIVE");
    }

    @Test
    void actualV28UpgradeRegistersQualificationWithoutChangingExistingMemberFacts()
            throws Exception {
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
                    .target("28")
                    .load()
                    .migrate();
            var source =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(
                            url, POSTGRES.getUsername(), POSTGRES.getPassword());
            var fixture = JdbcClient.create(source);
            UUID principal = UUID.randomUUID(),
                    server = UUID.randomUUID(),
                    entitlement = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:sub,false)")
                    .param("id", principal)
                    .param("sub", UUID.randomUUID())
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)")
                    .param("id", principal)
                    .update();
            fixture.sql(
                            "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:id,'Preserved',now(),now())")
                    .param("id", server)
                    .update();
            new org.springframework.transaction.support.TransactionTemplate(
                            new org.springframework.jdbc.support.JdbcTransactionManager(source))
                    .execute(
                            status -> {
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_entitlements VALUES(:id,:principal,:server,null,'DIRECT_GRANT','MEMBER',now(),null,'ACTIVE',0,null)")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                fixture.sql(
                                                "INSERT INTO laslog.whitelist_direct_grants VALUES(:id,:principal,:server,:principal,'Preserved',true,now())")
                                        .param("id", entitlement)
                                        .param("principal", principal)
                                        .param("server", server)
                                        .update();
                                return null;
                            });
            String before =
                    fixture.sql("SELECT row_to_json(e)::text FROM laslog.whitelist_entitlements e")
                            .query(String.class)
                            .single();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("29")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT row_to_json(e)::text FROM laslog.whitelist_entitlements e")
                                    .query(String.class)
                                    .single())
                    .isEqualTo(before);
            assertThat(
                            fixture.sql("SELECT scope_type FROM laslog.visitor_resource_domains")
                                    .query(String.class)
                                    .list())
                    .containsExactly("SERVER");
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.visitor_access_assignments")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private VisitorAssignment qualify(EntryActor target, UUID server, Instant expiry) {
        return assignments.create(
                admin,
                id(target),
                "server.access.qualify",
                server,
                expiry,
                "independent eligibility",
                true,
                platformRevision(),
                "qualify");
    }

    @Test
    void withdrawalBeforeWorkerReturnsActualVisitorClosureWithoutCooldown() {
        UUID server = open();
        qualify(visitor, server, clock.instant().plusSeconds(1));
        accept(visitor, server);
        var app = submit(visitor, server, "request", "visitor-withdraw-due");
        clock.advance(1);
        var result =
                applications.withdraw(
                        visitor, server, app.applicationId(), true, "\"v0\"", "withdraw");
        assertThat(result.state()).isEqualTo("CLOSED");
        assertThat(result.endReason()).isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(applications.own(visitor, server).cooldownUntil()).isNull();
    }

    @Test
    void administrativeRemovalBeforeWorkerReturnsVisitorEndWithoutManualCooldown() {
        UUID server = create(true);
        qualify(visitor, server, clock.instant().plusSeconds(1));
        var grant = direct(admin, server, visitor, null, "visitor", "visitor-remove-due");
        clock.advance(1);
        var result =
                entitlementGovernance.remove(
                        admin, server, grant.entitlementId(), "remove", true, "\"v0\"", "remove");
        assertThat(result.state()).isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(result.ending()).isNull();
        assertThat(reviewMapper.removalCooldown(id(visitor), server)).isNull();
    }

    @Test
    void surrenderBeforeWorkerCommitsVisitorReductionAndClosesRenewal() {
        UUID server = open();
        qualify(visitor, server, clock.instant().plusSeconds(1));
        accept(visitor, server);
        var grant =
                direct(
                        admin,
                        server,
                        visitor,
                        clock.instant().plusSeconds(1000),
                        "visitor",
                        "visitor-surrender-due");
        var app = renew(visitor, server, grant.entitlementId(), "renew", "visitor-surrender-renew");
        clock.advance(1);
        var result =
                entitlementGovernance.surrender(
                        visitor, server, grant.entitlementId(), true, "\"v0\"", "surrender");
        assertThat(result.state()).isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(result.ending()).isNull();
        assertThat(applicationMapper.get(app.applicationId()).endReason())
                .isEqualTo("VISITOR_ACCESS_ENDED");
        assertThat(applications.own(visitor, server).cooldownUntil()).isNull();
    }

    private void revoke(UUID id) {
        assignments.revoke(admin, id, "end support", true, platformRevision(), "revoke");
    }

    private void waitDuringBan(java.util.concurrent.Callable<?> work, long seconds, String kind)
            throws Exception {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_ban_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170028); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_ban_notice AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='"
                                + kind
                                + "') EXECUTE FUNCTION laslog.fixture_wait_ban_notice()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170028)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command = executor.submit(work);
                try {
                    waitFor("%INSERT INTO laslog.platform_notification_outbox%");
                    clock.advance(seconds);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .isInstanceOf(ExecutionException.class);
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_wait_ban_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_ban_notice()").update();
        }
    }

    private UUID seedBan(UUID server, Instant end, String reason, String ending) {
        var banId = UUID.randomUUID();
        var row =
                new BanMapper.Ban(
                        banId,
                        id(member),
                        server,
                        id(admin),
                        reason,
                        end.minusSeconds(1),
                        null,
                        "LIFTED",
                        1,
                        end,
                        id(admin),
                        ending,
                        "CHANNEL_UNAVAILABLE");
        assertThat(banMapper.insertBan(row)).isOne();
        return banId;
    }

    @Test
    void banHistoryHidesOnlyExpiredReasonsWithoutShiftingRowsOrDroppingEvents() {
        var server = create(true);
        var boundary = clock.instant().atZone(ZoneOffset.UTC).minusYears(2).toInstant();
        var older = seedBan(server, boundary, "expired cause", "expired decision");
        var newer = seedBan(server, boundary.plusSeconds(1), "current cause", "current decision");

        var rows = banService.own(member, server);
        assertThat(rows).extracting(BanService.BanDetail::banId).containsExactly(newer, older);
        assertThat(rows.getFirst().reason()).isEqualTo("current cause");
        assertThat(rows.getFirst().endingReason()).isEqualTo("current decision");
        assertThat(rows.getLast().reason()).isNull();
        assertThat(rows.getLast().endingReason()).isNull();
        assertThat(rows.getLast().expiredTextFields()).containsExactly("endingReason", "reason");
        assertThat(banService.own(other, server)).isEmpty();

        clock.advance(1);
        var expired = banService.own(member, server);
        assertThat(expired).extracting(BanService.BanDetail::banId).containsExactly(newer, older);
        assertThat(expired)
                .allSatisfy(
                        row -> {
                            assertThat(row.reason()).isNull();
                            assertThat(row.endingReason()).isNull();
                            assertThat(row.state()).isEqualTo("LIFTED");
                        });
    }

    private UUID ban(
            EntryActor actor,
            UUID server,
            EntryActor target,
            Instant expiry,
            String reason,
            String key) {
        return banService
                .create(actor, server, id(target), reason, expiry, true, etag(server), key)
                .id();
    }

    private WhitelistApplicationService.Submitted renew(
            EntryActor actor, UUID server, UUID entitlement, String statement, String key) {
        var rule = servers.get(server);
        return applications.renew(
                actor,
                server,
                entitlement,
                statement,
                rule.rulesId(),
                Long.toString(rule.rulesVersion()),
                Long.toString(reviewMapper.entitlement(entitlement).revision()),
                true,
                etag(server),
                key,
                "renew");
    }

    private WhitelistReviewService.Result reviewRenewal(
            EntryActor actor,
            UUID server,
            UUID application,
            String decision,
            String note,
            Instant expiry) {
        var row = applicationMapper.get(application);
        return reviews.decide(
                actor,
                server,
                application,
                decision,
                note,
                expiry,
                true,
                new ResourceVersion(row.revision()).etag(),
                Long.toString(reviewMapper.entitlement(row.renewalEntitlementId()).revision()),
                "review-renewal");
    }

    private void waitDuringCooldown(java.util.concurrent.Callable<?> work, long seconds)
            throws Exception {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_cooldown_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170026); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_cooldown_notice AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_COOLDOWN_ENDED') EXECUTE FUNCTION laslog.fixture_wait_cooldown_notice()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170026)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command = executor.submit(work);
                try {
                    waitFor("%INSERT INTO laslog.platform_notification_outbox%");
                    clock.advance(seconds);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .isInstanceOf(ExecutionException.class);
            }
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_wait_cooldown_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_cooldown_notice()").update();
        }
    }

    private void duplicateWithdrawals(UUID source, int copies) {
        jdbc.sql(
                        """
                INSERT INTO laslog.whitelist_applications(application_id,principal_id,server_id,acceptance_id,rules_id,
                    rules_version,statement,source,submitted_at,state,revision,ended_at,end_reason)
                SELECT gen_random_uuid(),principal_id,server_id,acceptance_id,rules_id,rules_version,statement,source,
                    submitted_at,state,revision,ended_at,end_reason
                FROM laslog.whitelist_applications CROSS JOIN generate_series(1,:copies) WHERE application_id=:source
                """)
                .param("copies", copies)
                .param("source", source)
                .update();
    }

    @Test
    void exactlyOneHundredSourcesCanBeWaivedButAnOversizedImpactCannotBeTruncated() {
        UUID server = open();
        var original = submit(member, server, "reason", "cooldown-many-sources");
        applications.withdraw(member, server, original.applicationId(), true, "\"v0\"", "withdraw");
        duplicateWithdrawals(original.applicationId(), 99);
        var checked = cooldowns.inspect(admin, server, id(member));
        var result = endCooldown(admin, checked);
        assertThat(result.endedSources()).isEqualTo(100);
        assertThat(
                        jdbc.sql(
                                        "SELECT source_id FROM laslog.whitelist_cooldown_override_sources WHERE override_id=:id ORDER BY kind,source_id")
                                .param("id", result.overrideId())
                                .query(UUID.class)
                                .list())
                .containsExactlyElementsOf(
                        checked.sources().stream()
                                .map(WhitelistCooldown.CooldownSource::sourceId)
                                .toList());
        assertThat(cooldowns.inspect(admin, server, id(member)).sources()).isEmpty();
        duplicateWithdrawals(original.applicationId(), 101);
        assertCode(
                () -> cooldowns.inspect(admin, server, id(member)),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    @Test
    void incompleteSourceInsertionRollsBackTheWholeWaiver() {
        UUID server = open();
        var original = submit(member, server, "reason", "cooldown-partial-source");
        applications.withdraw(member, server, original.applicationId(), true, "\"v0\"", "withdraw");
        duplicateWithdrawals(original.applicationId(), 20);
        var checked = cooldowns.inspect(admin, server, id(member));
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_source() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        try {
            jdbc.sql(
                            "CREATE TRIGGER fixture_skip_source BEFORE INSERT ON laslog.whitelist_cooldown_override_sources FOR EACH ROW WHEN (NEW.source_id='"
                                    + checked.sources().getLast().sourceId()
                                    + "') EXECUTE FUNCTION laslog.fixture_skip_source()")
                    .update();
            assertCode(
                    () -> endCooldown(admin, checked),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER IF EXISTS fixture_skip_source ON laslog.whitelist_cooldown_override_sources")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_source()").update();
        }
        assertThat(cooldowns.inspect(admin, server, id(member))).isEqualTo(checked);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.whitelist_cooldown_overrides WHERE server_id=:id")
                                .param("id", server)
                                .query(Long.class)
                                .single())
                .isZero();
    }

    private WhitelistCooldown.CooldownEnded endCooldown(
            EntryActor actor, WhitelistCooldown.Cooldown checked) {
        return cooldowns.end(
                actor,
                checked.serverId(),
                checked.principalId(),
                "explicit reason",
                true,
                new ResourceVersion(Long.parseLong(checked.serverRevision())).etag(),
                checked.impactDigest(),
                "cooldown");
    }

    private void waitDuringGovernance(java.util.concurrent.Callable<?> work, long seconds)
            throws Exception {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_governance_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170025); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_governance_notice AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='WHITELIST_ENTITLEMENT_CHANGED') EXECUTE FUNCTION laslog.fixture_wait_governance_notice()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170025)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command = executor.submit(work);
                try {
                    waitFor("%INSERT INTO laslog.platform_notification_outbox%");
                    clock.advance(seconds);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .isInstanceOf(ExecutionException.class);
            }
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_wait_governance_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_governance_notice()").update();
        }
    }

    private void clearPassword(EntryActor actor) {
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication WHERE login_id=:id")
                .param("id", actor.login().loginId())
                .update();
    }

    private void recent(EntryActor actor) {
        var attempt = passwords.begin(actor.login(), "/servers");
        String state = UUID.randomUUID().toString();
        passwords.bind(actor.login(), attempt.id(), state);
        passwords.complete(
                actor.login(),
                attempt.id(),
                state,
                actor.issuer(),
                actor.subject(),
                "sid-" + actor.subject(),
                clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    private EntitlementGovernanceService.Granted direct(
            EntryActor actor,
            UUID server,
            EntryActor target,
            Instant deadline,
            String reason,
            String key) {
        return entitlementGovernance.grant(
                actor, server, id(target), deadline, reason, true, etag(server), key, "grant");
    }

    private UUID open() {
        UUID server = create(true);
        management.intake(
                admin, server, "OPEN", "ready for applications", true, etag(server), "open");
        accept(member, server);
        return server;
    }

    private WhitelistApplicationService.Submitted submit(
            EntryActor actor, UUID server, String text, String key) {
        var row = servers.get(server);
        return applications.submit(
                actor,
                server,
                text,
                row.rulesId(),
                Long.toString(row.rulesVersion()),
                true,
                etag(server),
                key,
                "submit");
    }

    private EntryActor relogin(EntryActor actor) {
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        actor.issuer(),
                        actor.subject(),
                        "sid-" + actor.subject(),
                        clock.instant().plusSeconds(7200),
                        clock.instant().plusSeconds(14400),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "new-fixture-access",
                                        clock.instant(),
                                        clock.instant().plusSeconds(7200)),
                                null,
                                Set.of()));
        return new EntryActor(actor.issuer(), actor.subject(), handle);
    }

    private ServerRulesAcceptanceService build(ServerParticipationPolicy policy) {
        return new ServerRulesAcceptanceService(
                servers,
                mapper,
                policy,
                entry,
                facts,
                access,
                sessions,
                "https://auth.example",
                clock,
                transactions);
    }

    private UUID create(boolean publish) {
        UUID server =
                management
                        .create(
                                admin,
                                "Participant server",
                                null,
                                true,
                                UUID.randomUUID().toString(),
                                "create")
                        .serverId();
        if (publish) management.rules(admin, server, "First rules", true, etag(server), "publish");
        return server;
    }

    private ServerRulesAcceptanceService.Acceptance accept(EntryActor actor, UUID server) {
        var row = servers.get(server);
        return service.accept(
                actor,
                server,
                row.rulesId(),
                Long.toString(row.rulesVersion()),
                true,
                etag(server),
                "accept");
    }

    private String etag(UUID server) {
        return new ResourceVersion(servers.get(server).revision()).etag();
    }

    private UUID id(EntryActor actor) {
        return entry.findPrincipal(actor.issuer(), actor.subject()).id();
    }

    private long count() {
        return jdbc.sql("SELECT count(*) FROM laslog.server_rule_acceptances")
                .query(Long.class)
                .single();
    }

    private EntryActor actor(boolean member, boolean entered) {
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
        var actor = new EntryActor("https://auth.example", subject, handle);
        if (entered) {
            UUID id = UUID.randomUUID();
            entry.ensurePrincipal(new EntryMapper.Principal(id, actor.issuer(), subject, false));
            entry.insertProfile(id, clock.instant(), member);
            org.las.log.test.PeopleFixtures.ready(jdbc, id);
        }
        return actor;
    }

    private void waitFor(String query) {
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(8))
                .until(
                        () ->
                                jdbc.sql(
                                                "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE :query)")
                                        .param("query", query)
                                        .query(Boolean.class)
                                        .single());
    }

    private static void assertCode(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode code) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(f -> assertThat(((ApiException) f).code()).isEqualTo(code));
    }

    private static final class MutableClock extends Clock {
        volatile Instant time = Instant.parse("2026-10-14T00:00:00.123456Z");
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
