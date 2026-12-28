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
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.*;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.visitor.*;
import org.las.log.platform.visitor.infrastructure.VisitorMapper;
import org.las.log.server.infrastructure.ServerMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/**
 * Actual storage/locks/required effects; explicit local identity fixtures do not bootstrap
 * production.
 */
@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class ServerManagementIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired ServerMapper mapper;
    @Autowired org.las.log.gateway.execution.GameExecutionQuery executions;
    @Autowired EntryMapper entry;
    @Autowired GovernanceMapper governanceMapper;
    @Autowired AuthorizationSubjects facts;
    @Autowired VisitorMapper visitors;
    @Autowired SessionCustodyMapper sessionMapper;
    @Autowired ServerVisitorResourceOwner visitorOwner;
    @Autowired PasswordEvidenceMapper passwordMapper;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    MutableClock clock;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody passwords;
    SsoAccessObservationService access;
    ServerAssignmentLifecycle lifecycle;
    ServerManagementService service;
    PlatformAdministratorService governance;
    AuthorizationExplanationService explanations;
    EntryActor admin, member, visitor;
    UUID memberId;
    final Map<UUID, SsoAccessState.Reason> reasons = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    org.las.log.project.ProjectAccountLifecycleMapper projectAccounts;

    @org.springframework.beans.factory.annotation.Autowired
    org.las.log.project.ProjectMembershipMapper projectMemberships;

    @Autowired org.las.log.work.WorkVisitorResourceOwner workVisitorOwner;
    @Autowired org.las.log.announcement.AnnouncementVisitorResourceOwner announcementVisitorOwner;
    @Autowired org.las.log.poll.PollVisitorResourceOwner pollVisitorOwner;

    @BeforeEach
    void setup() {
        jdbc.sql(
                        "TRUNCATE laslog.resource_references,laslog.reference_mention_state,laslog.reference_documents,laslog.project_completion_occurrences,"
                                + "laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.project_task_deadline_notices,laslog.content_like_windows,laslog.content_likes,laslog.project_posts,laslog.project_activity_events,laslog.project_media_images,laslog.project_media_documents,laslog.project_presentations,laslog.work_tag_links,laslog.work_tags,laslog.project_task_assignments,laslog.project_task_checklist,laslog.project_task_dependencies,laslog.project_tasks,laslog.project_progress_stages,laslog.project_progress,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.projects,laslog.project_memberships,laslog.project_owners,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_roles,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_member_invitations,laslog.project_changes,laslog.project_operation_keys,laslog.project_operations,laslog.project_trusted_deleted_subjects,laslog.project_owner_proposals,laslog.project_owner_responses,laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"
                                + "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"
                                + "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_assignment_changes,laslog.visitor_access_assignments,laslog.platform_access_changes,laslog.platform_responsibility_domains,laslog.platform_administrator_change_reasons,laslog.platform_administrator_changes,laslog.platform_host_security_audit,laslog.platform_recovery_operations,laslog.platform_host_claims,laslog.platform_notifications,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.invitation_issue_receipts,laslog.invitation_redemptions,laslog.onboarding_invitations,laslog.platform_administrators,laslog.platform_profiles,laslog.platform_principals,laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,laslog.oidc_session_logout_guards,laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_responsibility_domains VALUES('servers'),('projects')")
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
                                    "server-epoch",
                                    reason == SsoAccessState.Reason.ACTIVE
                                            ? SsoAccessState.Decision.ALLOWED
                                            : SsoAccessState.Decision.DENIED,
                                    reason,
                                    reason.ordinal() + 1,
                                    clock.instant());
                        },
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        admin = actor(true);
        member = actor(true);
        visitor = actor(false);
        memberId = id(member);
        recent(admin);
        jdbc.sql("INSERT INTO laslog.platform_administrators VALUES(:id,true,:time)")
                .param("id", id(admin))
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .update();
        var authority = new ServerAuthority(mapper, clock);
        lifecycle =
                new ServerAssignmentLifecycle(
                        mapper, entry, governanceMapper, facts, clock, transactions);
        service =
                new ServerManagementService(
                        mapper,
                        entry,
                        facts,
                        authority,
                        lifecycle,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        governance =
                new PlatformAdministratorService(
                        governanceMapper,
                        executions,
                        entry,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions,
                        new PlatformResponsibilityRegistry(
                                governanceMapper,
                                List.of(
                                        new ServerResponsibilityParticipant(
                                                mapper, lifecycle, clock),
                                        new org.las.log.project.ProjectResponsibilityParticipant(
                                                projectAccounts))));
        var registry =
                new VisitorResourceRegistry(
                        visitors,
                        List.of(
                                visitorOwner,
                                workVisitorOwner,
                                announcementVisitorOwner,
                                pollVisitorOwner,
                                new org.las.log.project.ProjectVisitorResourceOwner(
                                        projectMemberships,
                                        new org.las.log.time.TimeAuthority(
                                                clock, () -> clock.nanos))));
        var assignments =
                new VisitorAssignmentService(
                        visitors,
                        executions,
                        entry,
                        governanceMapper,
                        registry,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        explanations =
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
    }

    @Test
    void createIsPausedManagementOnlyAndReplayReauthorizesWithoutDuplicating() {
        var first =
                service.create(
                        admin, "  LAS Server  ", "summary", true, "server-create-key", "create");
        var row = mapper.get(first.serverId());
        assertThat(row.name()).isEqualTo("LAS Server");
        assertThat(row.state()).isEqualTo("ACTIVE");
        assertThat(row.intake()).isEqualTo("PAUSED");
        assertThat(row.rulesId()).isNull();
        assertThat(
                        service.create(
                                admin,
                                "LAS Server",
                                "summary",
                                true,
                                "server-create-key",
                                "repeat"))
                .isEqualTo(new ServerManagementService.Created(first.serverId(), true));
        assertThat(count("managed_servers")).isOne();
        assertThat(count("server_administrator_assignments")).isZero();
        assertThat(count("visitor_access_assignments")).isZero();
        assertCode(
                () ->
                        service.create(
                                admin,
                                "Different",
                                "summary",
                                true,
                                "server-create-key",
                                "conflict"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        clearPassword(admin);
        assertCode(
                () ->
                        service.create(
                                admin,
                                "LAS Server",
                                "summary",
                                true,
                                "server-create-key",
                                "no-password-replay"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
    }

    @Test
    void concurrentSameKeyCreatesExactlyOneServerAndReceipt() throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<ServerManagementService.Created> create =
                    () -> {
                        start.await();
                        return service.create(
                                admin, "Concurrent", null, true, "concurrent-server-key", "race");
                    };
            var a = executor.submit(create);
            var b = executor.submit(create);
            start.countDown();
            var one = a.get(15, TimeUnit.SECONDS);
            var two = b.get(15, TimeUnit.SECONDS);
            assertThat(one.serverId()).isEqualTo(two.serverId());
            assertThat(List.of(one.repeated(), two.repeated()))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(count("managed_servers")).isOne();
        assertThat(count("server_creation_receipts")).isOne();
    }

    @Test
    void platformInheritanceAndExactScopedRoleNeverAuthorizeOtherServerOrPlatform() {
        UUID server = create(), other = create();
        grant(server, null);
        assertThat(service.managed(admin).items()).hasSize(2);
        assertThat(service.managed(member).items())
                .extracting(ServerManagementService.Item::serverId)
                .containsExactly(server);
        assertThat(service.managed(visitor).items()).isEmpty();
        assertCode(() -> service.detail(member, other), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> service.detail(member, UUID.randomUUID()), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () -> service.create(member, "forged", null, true, "forged-server-key", "forged"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(member);
        assertCode(
                () ->
                        service.assign(
                                member,
                                server,
                                id(visitor),
                                null,
                                "peer appointment",
                                true,
                                etag(server),
                                "peer"),
                ApiErrorCode.ACCESS_DENIED);
        service.profile(member, server, "Scoped name", null, true, etag(server), "scoped-edit");
        assertThat(mapper.get(server).name()).isEqualTo("Scoped name");
        assertThat(entry.activeAdministrator(memberId)).isFalse();
        assertThat(entry.profile(memberId).member()).isTrue();
    }

    @Test
    void presentationReplacementIsScopedOrderedAndNoopUsesTheCheckedVersion() {
        UUID server = create(), other = create();
        grant(server, null);
        assertThat(service.detail(member, server).presentation())
                .isEqualTo(new ServerPresentation(null, List.of()));
        var fields =
                List.of(
                        new ServerPresentation.Field(" Version ", " 1.21 "),
                        new ServerPresentation.Field("Description", "<b>literal</b>"));
        String original = etag(server);
        assertCode(
                () -> service.presentation(member, other, null, fields, true, etag(other), "other"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var saved =
                service.presentation(
                        member, server, " mc.example.net:25566 ", fields, true, original, "save");
        assertThat(saved.presentation())
                .isEqualTo(
                        new ServerPresentation(
                                "mc.example.net:25566",
                                List.of(
                                        new ServerPresentation.Field("Version", "1.21"),
                                        fields.getLast())));
        assertCode(
                () -> service.presentation(member, server, null, fields, true, original, "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(
                        service.presentation(
                                member,
                                server,
                                "mc.example.net:25566",
                                fields,
                                true,
                                etag(server),
                                "noop"))
                .isEqualTo(saved);
        assertThat(service.detail(admin, server)).isEqualTo(saved);
        var reordered =
                service.presentation(
                        member, server, null, fields.reversed(), true, etag(server), "reorder");
        assertThat(reordered.revision()).isNotEqualTo(saved.revision());
        assertThat(reordered.presentation().connectionAddressOverride()).isNull();
        assertThat(reordered.presentation().displayFields())
                .extracting(ServerPresentation.Field::label)
                .containsExactly("Description", "Version");
        var audit =
                jdbc.sql(
                                "SELECT request_id,reason FROM laslog.platform_audit_events WHERE action = 'SERVER_PROFILE_CHANGED'")
                        .query((r, n) -> r.getString("request_id") + ":" + r.getString("reason"))
                        .list();
        assertThat(audit)
                .containsExactlyInAnyOrder(
                        "save:MANAGEMENT_CONFIRMED", "reorder:MANAGEMENT_CONFIRMED");
    }

    @Test
    void concurrentPresentationReplacementCannotOverwriteTheWinningVersion() throws Exception {
        UUID server = create();
        String expected = etag(server);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            java.util.function.Function<String, Callable<String>> write =
                    address ->
                            () -> {
                                start.await();
                                try {
                                    service.presentation(
                                            admin, server, address, List.of(), true, expected,
                                            address);
                                    return address;
                                } catch (ApiException conflict) {
                                    assertThat(conflict.code())
                                            .isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                                    return "";
                                }
                            };
            var a = executor.submit(write.apply("first.example.net"));
            var b = executor.submit(write.apply("second.example.net"));
            start.countDown();
            var winner =
                    List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)).stream()
                            .filter(result -> !result.isEmpty())
                            .toList();
            assertThat(winner)
                    .containsExactly(
                            service.detail(admin, server)
                                    .presentation()
                                    .connectionAddressOverride());
            assertThat(service.detail(admin, server).revision()).isEqualTo("1");
        }
    }

    @Test
    void ordinaryEditsNeedNoRecentPasswordButCreateAndRoleChangesDo() {
        UUID server = create();
        grant(server, null);
        clearPassword(admin);
        service.profile(admin, server, "Edited", null, true, etag(server), "profile");
        service.rules(member, server, "Published rules", true, etag(server), "rules");
        service.resources(
                member,
                server,
                List.of(new ServerLink("Documentation", "https://example.org/docs")),
                true,
                etag(server),
                "links");
        assertCode(
                () ->
                        service.assign(
                                admin,
                                server,
                                memberId,
                                null,
                                "appointment",
                                true,
                                etag(server),
                                "no-password"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        assertCode(
                () ->
                        service.revoke(
                                admin,
                                server,
                                mapper.effective(server, memberId, clock.instant()).id(),
                                "remove",
                                true,
                                etag(server),
                                "no-password"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
    }

    @Test
    void stableDetailAndCasNoopNeverRepublishOrSilentlyOverwrite() {
        UUID server = create();
        var first = service.detail(admin, server);
        assertThat(service.detail(admin, server)).isEqualTo(first);
        String expected = etag(server);
        assertThat(
                        service.profile(admin, server, first.name(), null, true, expected, "noop")
                                .revision())
                .isEqualTo(first.revision());
        service.profile(admin, server, "Changed", null, true, expected, "change");
        assertCode(
                () -> service.profile(admin, server, "Stale", null, true, expected, "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertCode(
                () -> service.rules(admin, server, "rules", true, null, "missing"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        for (String invalid : List.of("*", "W/" + etag(server)))
            assertCode(
                    () -> service.rules(admin, server, "rules", true, invalid, "weak"),
                    ApiErrorCode.PRECONDITION_FAILED);
    }

    @Test
    void publishedRulesAreImmutableVersionedAndSameNormalizedBodyIsNoop() {
        UUID server = create();
        service.rules(admin, server, "  first\r\nline  ", true, etag(server), "first");
        UUID first = mapper.get(server).rulesId();
        String version = etag(server);
        service.rules(admin, server, "first\nline", true, version, "noop");
        assertThat(etag(server)).isEqualTo(version);
        assertThat(count("server_rule_revisions")).isOne();
        service.rules(admin, server, "second", true, version, "second");
        assertThat(mapper.rules(first).body()).isEqualTo("first\nline");
        assertThat(mapper.get(server).rulesVersion()).isEqualTo(2);
        assertThatThrownBy(
                        () ->
                                jdbc.sql("UPDATE laslog.server_rule_revisions SET body='tampered'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.server_rule_revisions").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void unicodeLimitsUnsafeLinksAndConfirmationRejectBeforeMutation() {
        UUID server = create();
        String before = etag(server);
        service.profile(admin, server, "😀".repeat(64), null, true, before, "unicode");
        before = etag(server);
        final String expected = before;
        for (String name :
                List.of("x".repeat(65), "\uD800", "\uDC00", "bad\tname", "bad\u0085name", " "))
            assertCode(
                    () -> service.profile(admin, server, name, null, true, expected, "invalid"),
                    ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () -> service.rules(admin, server, "x".repeat(10001), true, expected, "long-rules"),
                ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () ->
                        service.profile(
                                admin, server, "ignored", null, false, expected, "unconfirmed"),
                ApiErrorCode.INVALID_REQUEST);
        for (String url :
                List.of(
                        "http://example.org",
                        "javascript:alert(1)",
                        "https://user:pass@example.org",
                        "https:///missing-host",
                        "https://example.org/%ZZ",
                        "https://example.org/a/../b",
                        "https://example.org/" + "中".repeat(300)))
            assertCode(
                    () ->
                            service.resources(
                                    admin,
                                    server,
                                    List.of(new ServerLink("link", url)),
                                    true,
                                    expected,
                                    "unsafe-link"),
                    ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () ->
                        service.resources(
                                admin,
                                server,
                                Collections.nCopies(
                                        21, new ServerLink("link", "https://example.org")),
                                true,
                                expected,
                                "too-many"),
                ApiErrorCode.INVALID_REQUEST);
        assertThat(etag(server)).isEqualTo(expected);
        assertThat(mapper.links(server)).isEmpty();
    }

    @Test
    void linksReplaceInOrderAndAuditDoesNotCopyProtectedBodies() {
        UUID server = create();
        var links =
                List.of(
                        new ServerLink("<private-label>", "https://example.org/private-path"),
                        new ServerLink("second", "https://example.org/second"));
        service.profile(
                admin, server, "private-name", "private-summary", true, etag(server), "profile");
        service.rules(admin, server, "private-rule-body", true, etag(server), "rules");
        service.resources(admin, server, links, true, etag(server), "links");
        String before = etag(server);
        service.resources(admin, server, links, true, before, "noop");
        assertThat(etag(server)).isEqualTo(before);
        assertThat(mapper.links(server)).containsExactlyElementsOf(links);
        service.resources(admin, server, List.of(), true, before, "clear");
        assertThat(mapper.links(server)).isEmpty();
        assertThat(
                        jdbc.sql(
                                        "SELECT string_agg(row_to_json(e)::text,'') FROM laslog.platform_audit_events e")
                                .query(String.class)
                                .single())
                .doesNotContain(
                        "private-name",
                        "private-summary",
                        "private-rule-body",
                        "private-label",
                        "private-path");
    }

    @Test
    void suspensionOverridesStoredRoleAndRestorationDoesNotRenewIt() {
        UUID server = create();
        var role = grant(server, clock.instant().plusSeconds(10));
        changeAccess("SUSPEND");
        assertCode(() -> service.detail(member, server), ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        assertThat(mapper.assignment(role.assignmentId()).state()).isEqualTo("ACTIVE");
        changeAccess("RESTORE_ACCESS");
        assertThat(service.detail(member, server).serverId()).isEqualTo(server);
        clock.advance(10);
        assertCode(() -> service.detail(member, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(service.managed(member).items()).isEmpty();
    }

    @Test
    void demotionEndsEveryServerScopeAtomicallyAndReportsActualPlatformRevision() {
        UUID one = create(), two = create();
        grant(one, null);
        grant(two, null);
        var preview = governance.accessImpact(admin, memberId, "DEMOTE");
        assertThat(preview.impacts().stream().filter(i -> i.domain().equals("servers"))).hasSize(2);
        var result =
                governance.changeAccess(
                        admin,
                        memberId,
                        "DEMOTE",
                        "remove membership",
                        true,
                        preview.revision(),
                        preview.impactDigest(),
                        "demote");
        assertThat(result.revision()).isEqualTo(governanceMapper.lockGate().revision() + "");
        assertThat(entry.profile(memberId).member()).isFalse();
        assertThat(mapper.assignments(one))
                .allSatisfy(a -> assertThat(a.state()).isEqualTo("MEMBERSHIP_REMOVAL"));
        assertThat(mapper.activeFor(memberId)).isEmpty();
        assertThat(service.managed(member).items()).isEmpty();
        entry.promote(memberId);
        assertThat(service.managed(member).items()).isEmpty();
    }

    @Test
    void demotionRequiredHistoryFailureRollsBackMembershipEveryRoleAndRevision() {
        UUID one = create(), two = create();
        grant(one, null);
        grant(two, null);
        String before = governanceMapper.lockGate().revision() + "";
        String serverVersion = etag(one);
        jdbc.sql(
                        "ALTER TABLE laslog.server_administrator_changes ADD CONSTRAINT fixture_fail_cleanup CHECK(action<>'MEMBERSHIP_REMOVAL') NOT VALID")
                .update();
        try {
            assertCode(() -> changeAccess("DEMOTE"), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.server_administrator_changes DROP CONSTRAINT fixture_fail_cleanup")
                    .update();
        }
        assertThat(entry.profile(memberId).member()).isTrue();
        assertThat(mapper.activeFor(memberId)).hasSize(2);
        assertThat(etag(one)).isEqualTo(serverVersion);
        assertThat(governanceMapper.lockGate().revision() + "").isEqualTo(before);
    }

    @Test
    void terminalRoleExpiryIsSystemAuditedAndNewGrantDoesNotReviveOldRow() {
        UUID server = create();
        var old = grant(server, clock.instant().plusSeconds(1));
        clock.advance(1);
        assertCode(() -> service.detail(member, server), ApiErrorCode.RESOURCE_NOT_FOUND);
        var fresh = grant(server, null);
        assertThat(fresh.assignmentId()).isNotEqualTo(old.assignmentId());
        assertThat(mapper.assignment(old.assignmentId()).state()).isEqualTo("EXPIRED");
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='SERVER_ADMINISTRATOR_EXPIRED' AND actor_kind='SYSTEM' AND actor_subject IS NULL AND reason='EXPIRATION'")
                                .query(Long.class)
                                .single())
                .isOne();
        service.revoke(admin, server, fresh.assignmentId(), "remove", true, etag(server), "revoke");
        String before = etag(server);
        service.revoke(admin, server, fresh.assignmentId(), "repeat", true, before, "repeat");
        assertThat(etag(server)).isEqualTo(before);
        assertThat(mapper.effective(server, memberId, clock.instant())).isNull();
        assertCode(
                () ->
                        service.revoke(
                                admin,
                                server,
                                old.assignmentId(),
                                "expired",
                                true,
                                before,
                                "expired"),
                ApiErrorCode.STATE_CONFLICT);
    }

    @Test
    void expiryBatchIsBoundedAndRequiredNotificationFailureCannotReportCompletion() {
        UUID one = create(), two = create();
        grant(one, clock.instant().plusSeconds(1));
        grant(two, clock.instant().plusSeconds(1));
        clock.advance(1);
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_fail_expiry CHECK(kind<>'SERVER_ADMINISTRATOR_CHANGED') NOT VALID")
                .update();
        try {
            assertThatThrownBy(() -> lifecycle.expireBatch(1))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_fail_expiry")
                    .update();
        }
        assertThat(mapper.activeFor(memberId)).hasSize(2);
        assertThat(lifecycle.expireBatch(1)).isOne();
        assertThat(lifecycle.expireBatch(1)).isOne();
        assertThat(lifecycle.expireBatch(1)).isZero();
    }

    @Test
    void silentlySkippedRequiredIntentRollsBackServerOrRoleAndAllRevisions() {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_server_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_server_notice BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='SERVER_CONFIGURATION_CHANGED') EXECUTE FUNCTION laslog.fixture_skip_server_notice()")
                .update();
        try {
            assertCode(() -> create(), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_server_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_server_notice()").update();
        }
        assertThat(count("managed_servers")).isZero();
        assertThat(count("server_creation_receipts")).isZero();
        UUID server = create();
        String version = etag(server);
        String platform = governanceMapper.lockGate().revision() + "";
        jdbc.sql(
                        "ALTER TABLE laslog.server_administrator_changes ADD CONSTRAINT fixture_fail_role CHECK(action<>'CREATED') NOT VALID")
                .update();
        try {
            assertCode(() -> grant(server, null), ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.server_administrator_changes DROP CONSTRAINT fixture_fail_role")
                    .update();
        }
        assertThat(mapper.assignments(server)).isEmpty();
        assertThat(etag(server)).isEqualTo(version);
        assertThat(governanceMapper.lockGate().revision() + "").isEqualTo(platform);
    }

    @Test
    void targetMustBeKnownEligibleMemberAndCurrentSsoAllowed() {
        UUID server = create();
        assertCode(
                () ->
                        service.assign(
                                admin,
                                server,
                                UUID.randomUUID(),
                                null,
                                "unknown",
                                true,
                                etag(server),
                                "unknown"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertCode(
                () ->
                        service.assign(
                                admin,
                                server,
                                id(visitor),
                                null,
                                "visitor",
                                true,
                                etag(server),
                                "visitor"),
                ApiErrorCode.STATE_CONFLICT);
        reasons.put(member.subject(), SsoAccessState.Reason.ACCOUNT_FROZEN);
        assertCode(() -> grant(server, null), ApiErrorCode.STATE_CONFLICT);
        assertThat(mapper.assignments(server)).isEmpty();
        assertThat(entry.profile(memberId).member()).isTrue();
        assertThat(sessions.isActive(admin.login())).isTrue();
    }

    @Test
    void expiryAfterRealGateWaitCannotCommitAssignment() throws Exception {
        UUID server = create();
        String expected = etag(server);
        Instant expiry = clock.instant().plusSeconds(1);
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
                                        service.assign(
                                                admin,
                                                server,
                                                memberId,
                                                expiry,
                                                "gate wait",
                                                true,
                                                expected,
                                                "wait"));
                try {
                    waitFor("%platform_authority_gate%");
                    clock.advance(1);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        }
        assertThat(mapper.assignments(server)).isEmpty();
        assertThat(etag(server)).isEqualTo(expected);
    }

    @Test
    void roleExpiryDuringFinalAuditWorkRollsBackOrdinaryEdit() throws Exception {
        UUID server = create();
        grant(server, clock.instant().plusSeconds(1));
        String before = etag(server);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_wait_server_notice() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(170021); RETURN NEW; END; $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_wait_server_notice AFTER INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='SERVER_CONFIGURATION_CHANGED') EXECUTE FUNCTION laslog.fixture_wait_server_notice()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(170021)");
            try (var executor = Executors.newSingleThreadExecutor()) {
                var command =
                        executor.submit(
                                () ->
                                        service.profile(
                                                member,
                                                server,
                                                "Too late",
                                                null,
                                                true,
                                                before,
                                                "deadline"));
                try {
                    waitFor("%INSERT INTO laslog.platform_notification_outbox%");
                    clock.advance(1);
                } finally {
                    connection.commit();
                }
                assertThatThrownBy(() -> command.get(15, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_wait_server_notice ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_wait_server_notice()").update();
        }
        assertThat(etag(server)).isEqualTo(before);
        assertThat(mapper.get(server).name()).isEqualTo("Managed");
    }

    @Test
    void concurrentCasEditCommitsOneAndCrossServerRevokeNeverChangesOtherScope() throws Exception {
        UUID server = create(), other = create();
        var role = grant(server, null);
        String expected = etag(server);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> edit =
                    () -> {
                        start.await();
                        try {
                            service.profile(
                                    admin,
                                    server,
                                    UUID.randomUUID().toString(),
                                    null,
                                    true,
                                    expected,
                                    "race");
                            return true;
                        } catch (ApiException conflict) {
                            return false;
                        }
                    };
            var a = executor.submit(edit);
            var b = executor.submit(edit);
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertCode(
                () ->
                        service.revoke(
                                admin,
                                other,
                                role.assignmentId(),
                                "wrong scope",
                                true,
                                etag(other),
                                "wrong"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(mapper.assignment(role.assignmentId()).state()).isEqualTo("ACTIVE");
    }

    @Test
    void catalogUsesActualDomainScopeAndPlatformInheritanceWithQualificationOnlyVisitorOwner() {
        UUID server = create(), other = create();
        grant(server, null);
        var request = new AuthorizationRequest("server.rules.manage", "SERVER", server);
        var scoped = explanations.own(member, request, "scoped");
        assertThat(scoped.decision()).isEqualTo("CANDIDATE");
        assertThat(scoped.sources()).containsExactly("SCOPED_ASSIGNMENT");
        assertThat(scoped.scopeId()).isEqualTo(server);
        assertThat(explanations.own(admin, request, "platform").sources())
                .containsExactly("SYSTEM_ROLE");
        assertThat(
                        explanations
                                .own(
                                        member,
                                        new AuthorizationRequest(
                                                "server.rules.manage", "SERVER", other),
                                        "wrong")
                                .decision())
                .isEqualTo("DENIED");
        assertThat(
                        explanations
                                .own(
                                        member,
                                        new AuthorizationRequest(
                                                "server.administrator.manage", "SERVER", server),
                                        "not-delegable")
                                .decision())
                .isEqualTo("DENIED");
        assertThat(
                        explanations
                                .own(
                                        admin,
                                        new AuthorizationRequest(
                                                "server.access.qualify", "SERVER", server),
                                        "visitor-unassigned")
                                .decision())
                .isEqualTo("DENIED");
        assertThat(
                        explanations
                                .own(
                                        admin,
                                        new AuthorizationRequest(
                                                "server.content.read", "SERVER", server),
                                        "content-unavailable")
                                .decision())
                .isEqualTo("UNAVAILABLE");
        var catalog = explanations.catalog(admin).capabilities();
        assertThat(catalog)
                .filteredOn(c -> c.key().equals("server.rules.manage"))
                .singleElement()
                .satisfies(c -> assertThat(c.ownerAvailable()).isTrue());
        assertThat(catalog)
                .filteredOn(c -> c.key().equals("server.session.end"))
                .singleElement()
                .satisfies(c -> assertThat(c.ownerAvailable()).isFalse());
        assertThat(
                        explanations
                                .own(
                                        admin,
                                        new AuthorizationRequest(
                                                "server.session.end", "SERVER", server),
                                        "scoped-end-unconfigured")
                                .decision())
                .isEqualTo("UNAVAILABLE");
        assertThat(
                        explanations
                                .own(
                                        admin,
                                        new AuthorizationRequest(
                                                "server.deletion.request", "SERVER", server),
                                        "deletion-unconfigured")
                                .decision())
                .isEqualTo("UNAVAILABLE");
    }

    @Test
    void missingInstalledCleanupOwnerFailsEvenWithoutHttp() {
        assertCode(
                () -> new PlatformResponsibilityRegistry(governanceMapper, List.of()),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assertThatThrownBy(
                        () ->
                                new DomainAuthorityRegistry(
                                        List.of(
                                                new ServerAuthority(mapper, clock),
                                                new ServerAuthority(mapper, clock))))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void deadlineCrossedDuringRoleReadCannotReturnProtectedListOrDetail() {
        UUID server = create();
        grant(server, clock.instant().plusSeconds(1));
        // Decorate only the timing boundary; every read still runs against the actual PG mapper.
        var late =
                (ServerMapper)
                        java.lang.reflect.Proxy.newProxyInstance(
                                ServerMapper.class.getClassLoader(),
                                new Class<?>[] {ServerMapper.class},
                                (proxy, method, args) -> {
                                    Object result;
                                    try {
                                        result = method.invoke(mapper, args);
                                    } catch (java.lang.reflect.InvocationTargetException failure) {
                                        throw failure.getCause();
                                    }
                                    boolean expiringDetail =
                                            result instanceof ServerMapper.Assignment role
                                                    && role.expiresAt() != null;
                                    boolean expiringList =
                                            result instanceof List<?> rows
                                                    && rows.stream()
                                                            .anyMatch(
                                                                    value ->
                                                                            value
                                                                                            instanceof
                                                                                            ServerMapper
                                                                                                            .ManagedServer
                                                                                                    row
                                                                                    && row
                                                                                                    .assignmentEnd()
                                                                                            != null);
                                    if (expiringDetail || expiringList) clock.advance(1);
                                    return result;
                                });
        var reader =
                new ServerManagementService(
                        late,
                        entry,
                        facts,
                        new ServerAuthority(late, clock),
                        lifecycle,
                        access,
                        sessions,
                        passwords,
                        clock,
                        "https://auth.example",
                        transactions);
        assertCode(() -> reader.managed(member), ApiErrorCode.STATE_CONFLICT);
        grant(server, clock.instant().plusSeconds(1));
        assertCode(() -> reader.detail(member, server), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void actualV20UpgradePreservesAuditAndAddsNoServerRoleOrGameSeed() throws Exception {
        String database = "server_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("20")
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
                    .target("21")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT domain_key FROM laslog.platform_responsibility_domains")
                                    .query(String.class)
                                    .list())
                    .containsExactly("servers");
            for (String table :
                    List.of(
                            "managed_servers",
                            "server_administrator_assignments",
                            "server_rule_revisions",
                            "server_resource_links",
                            "visitor_access_assignments"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
            assertThat(
                            fixture.sql("SELECT actor_subject FROM laslog.platform_audit_events")
                                    .query(UUID.class)
                                    .single())
                    .isEqualTo(subject);
            // UTC24h remains24h even if PostgreSQL's session timezone crosses a DST transition.
            try (var connection =
                            java.sql.DriverManager.getConnection(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword());
                    var statement = connection.createStatement()) {
                statement.execute("SET TIME ZONE 'Europe/Berlin'");
                UUID server = UUID.randomUUID();
                statement.execute(
                        "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES('"
                                + server
                                + "','DST fixture','2026-03-28T12:00:00Z','2026-03-28T12:00:00Z')");
                assertThat(
                                statement.executeUpdate(
                                        "INSERT INTO laslog.server_creation_receipts VALUES('"
                                                + UUID.randomUUID()
                                                + "','dst-fixture-key',repeat('a',64),'"
                                                + server
                                                + "','2026-03-28T12:00:00Z','2026-03-29T12:00:00Z')"))
                        .isOne();
            }
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void presentationMigrationPreservesPreviouslyVersionedServersWithoutBackfill()
            throws Exception {
        String database = "presentation_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
        var source =
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                        url, POSTGRES.getUsername(), POSTGRES.getPassword());
        try {
            org.flywaydb.core.Flyway.configure().dataSource(source).target("89").load().migrate();
            var fixture = JdbcClient.create(source);
            UUID server = UUID.randomUUID();
            fixture.sql(
                            """
                            INSERT INTO laslog.managed_servers(server_id,name,summary,revision,created_at,updated_at)
                            VALUES(:server,'Existing','Existing summary',7,now(),now())
                            """)
                    .param("server", server)
                    .update();
            org.flywaydb.core.Flyway.configure().dataSource(source).target("91").load().migrate();
            var retained =
                    fixture.sql(
                                    """
                                    SELECT name,summary,revision,connection_address_override,
                                           CAST(display_fields AS text) fields
                                    FROM laslog.managed_servers WHERE server_id=:server
                                    """)
                            .param("server", server)
                            .query()
                            .singleRow();
            assertThat(retained)
                    .containsEntry("name", "Existing")
                    .containsEntry("summary", "Existing summary")
                    .containsEntry("revision", 7L)
                    .containsEntry("connection_address_override", null)
                    .containsEntry("fields", "[]");
        } finally {
            try (var c = POSTGRES.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private UUID create() {
        return service.create(admin, "Managed", null, true, UUID.randomUUID().toString(), "create")
                .serverId();
    }

    private ServerManagementService.Role grant(UUID server, Instant expires) {
        return service.assign(
                admin,
                server,
                memberId,
                expires,
                "server appointment",
                true,
                etag(server),
                "grant");
    }

    private String etag(UUID server) {
        return new ResourceVersion(mapper.get(server).revision()).etag();
    }

    private void changeAccess(String action) {
        var preview = governance.accessImpact(admin, memberId, action);
        governance.changeAccess(
                admin,
                memberId,
                action,
                "fixture governance",
                true,
                preview.revision(),
                preview.impactDigest(),
                "governance");
    }

    private UUID id(EntryActor actor) {
        return entry.findPrincipal(actor.issuer(), actor.subject()).id();
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private EntryActor actor(boolean member) {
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
        UUID id = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(id, actor.issuer(), subject, false));
        entry.insertProfile(id, clock.instant(), member);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        return actor;
    }

    private void recent(EntryActor actor) {
        var pending = passwords.begin(actor.login(), "/servers");
        String state = UUID.randomUUID().toString();
        passwords.bind(actor.login(), pending.id(), state);
        assertThat(
                        passwords.complete(
                                actor.login(),
                                pending.id(),
                                state,
                                actor.issuer(),
                                actor.subject(),
                                "sid-" + actor.subject(),
                                clock.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)))
                .isEqualTo("/servers");
    }

    private void clearPassword(EntryActor actor) {
        jdbc.sql("DELETE FROM laslog.local_password_reauthentication WHERE login_id=:id")
                .param("id", actor.login().loginId())
                .update();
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
