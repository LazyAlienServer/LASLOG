package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Fixture administrator rows are tests only, not a bootstrap or runtime grant. */
@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers(disabledWithoutDocker = true)
class PlatformEntryIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper mapper;
    @Autowired SessionCustodyMapper sessionsMapper;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    final AtomicLong version = new AtomicLong(1);
    final AtomicReference<SsoAccessState.Reason> reason =
            new AtomicReference<>(SsoAccessState.Reason.ACTIVE);
    MutableClock clock;
    SessionTokenCustody sessions;
    SsoAccessObservationService access;
    PlatformEntryService service;
    EntryActor admin;
    UUID adminId;
    SecurityStateProperties keys =
            new SecurityStateProperties(
                    true,
                    "fixture",
                    Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));

    @BeforeEach
    void reset() {
        jdbc.sql(
                        "TRUNCATE laslog.resource_references,laslog.reference_mention_state,laslog.reference_documents,laslog.project_completion_occurrences,"
                                + "laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.project_task_deadline_notices,laslog.content_like_windows,laslog.content_likes,laslog.project_posts,laslog.project_activity_events,laslog.project_media_images,laslog.project_media_documents,laslog.project_presentations,laslog.work_tag_links,laslog.work_tags,laslog.project_task_assignments,laslog.project_task_checklist,laslog.project_task_dependencies,laslog.project_tasks,laslog.project_progress_stages,laslog.project_progress,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.projects,laslog.project_memberships,laslog.project_owners,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_roles,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_member_invitations,laslog.project_changes,laslog.project_operation_keys,laslog.project_operations,laslog.project_trusted_deleted_subjects,laslog.project_owner_proposals,laslog.project_owner_responses,laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"
                                + "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_assignment_changes,laslog.visitor_access_assignments,laslog.platform_notifications,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.invitation_issue_receipts,"
                                + "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"
                                + "laslog.invitation_redemptions,laslog.onboarding_invitations,laslog.platform_administrators,laslog.platform_profiles,laslog.platform_principals,"
                                + "laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,"
                                + "laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_session_logout_guards,"
                                + "laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=false,revision=0").update();
        clock = new MutableClock();
        reason.set(SsoAccessState.Reason.ACTIVE);
        version.set(1);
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
        access =
                new SsoAccessObservationService(
                        subject -> state(),
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        service =
                new PlatformEntryService(
                        mapper, access, sessions, new InvitationSecrets(keys), clock, transactions);
        admin = actor();
        adminId = fixtureProfile(admin, true, false);
        org.las.log.test.PeopleFixtures.ready(jdbc, adminId);
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,:time)")
                .param("id", adminId)
                .param("time", clock.time.atOffset(ZoneOffset.UTC))
                .update();
    }

    @Test
    void identityAndEntryInspectionCreateNoProfileRelationshipOrAdministrator() {
        var user = actor();
        long before = count("platform_profiles");
        assertThat(service.entry(user, "fixture-request").relationship()).isEqualTo("UNENTERED");
        assertThat(count("platform_profiles")).isEqualTo(before);
        assertThat(count("platform_principals")).isOne();
        assertThat(count("platform_administrators")).isOne();
    }

    @Test
    void memberEntryCommitsProfileRedemptionCapacityAuditAndNotificationTogether() {
        var invite = issue("MEMBER_INVITATION", 1, null);
        var user = actor();
        assertThat(service.inspect(user, invite.token(), "inspect").kind())
                .isEqualTo("MEMBER_INVITATION");
        assertThat(service.entry(user, "entry").relationship()).isEqualTo("UNENTERED");
        var result = service.redeem(user, invite.token(), true, java.util.List.of(), "redeem");
        assertThat(result.relationship()).isEqualTo("MEMBER");
        assertThat(invite.invitationId().version()).isEqualTo(7);
        assertThat(invite.invitationId().variant()).isEqualTo(2);
        assertThat(service.entry(user, "entry").principalId().version()).isEqualTo(7);
        assertThat(service.entry(user, "entry"))
                .extracting(PlatformEntryService.EntryState::administrator)
                .isEqualTo(false);
        assertThat(mapper.invitation(invite.invitationId()).state()).isEqualTo("EXHAUSTED");
        assertThat(count("invitation_redemptions")).isOne();
        assertThat(count("platform_notification_outbox")).isEqualTo(2);
        assertThat(
                        jdbc.sql(
                                        "SELECT after_relationship FROM laslog.platform_audit_events WHERE action='INVITATION_REDEEM' AND outcome='SUCCEEDED'")
                                .query(String.class)
                                .single())
                .isEqualTo("MEMBER");
    }

    @Test
    void basicVisitorHasNoExtraCapabilitiesAndMemberInvitationPromotesExistingProfile() {
        var user = actor();
        var basic = issue("BASIC_VISITOR", 2, null);
        service.redeem(user, basic.token(), true, "visit");
        UUID principal = service.entry(user, "read").principalId();
        var member = issue("MEMBER_INVITATION", 1, principal);
        service.redeem(user, member.token(), true, java.util.List.of(), "promote");
        assertThat(service.entry(user, "read").relationship()).isEqualTo("MEMBER");
        assertThat(service.entry(user, "read").principalId()).isEqualTo(principal);
        assertThat(count("platform_profiles")).isEqualTo(2);
        assertThat(count("platform_administrators")).isOne();
    }

    @Test
    void repeatAfterExhaustionOrRevocationReturnsOriginalReceiptWithoutRenewal() {
        var user = actor();
        var invite = issue("BASIC_VISITOR", 2, null);
        var first = service.redeem(user, invite.token(), true, "first");
        service.revoke(admin, invite.invitationId(), "revoke");
        clock.advance(10);
        var repeated = service.redeem(user, invite.token(), true, "repeat");
        assertThat(repeated.repeated()).isTrue();
        assertThat(repeated.redeemedAt()).isEqualTo(first.redeemedAt());
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isOne();
        assertThat(count("invitation_redemptions")).isOne();
    }

    @Test
    void existingMemberDoesNotConsumeMemberInvitation() {
        var member = actor();
        fixtureProfile(member, true, false);
        var invite = issue("MEMBER_INVITATION", 1, null);
        assertThat(service.redeem(member, invite.token(), true, "member").redeemedAt()).isNull();
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isZero();
        assertThat(count("invitation_redemptions")).isZero();
    }

    @Test
    void targetingUsesKnownImmutablePrincipalAndWrongAccountRevealsNoTarget() {
        var target = actor();
        UUID id = fixtureProfile(target, false, false);
        var invite = issue("MEMBER_INVITATION", 1, id);
        assertCode(
                () -> service.inspect(actor(), invite.token(), "wrong"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isZero();
        assertCode(
                () ->
                        service.issue(
                                admin,
                                new PlatformEntryService.IssueCommand(
                                        "MEMBER_INVITATION", UUID.randomUUID(), 1, 7),
                                "target-missing",
                                "issue"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void issuanceIsIdempotentButRawSecretNeverReplaysAndUnknownCapabilitiesRejected() {
        var command = new PlatformEntryService.IssueCommand("BASIC_VISITOR", null, 3, 7);
        var first = service.issue(admin, command, "once-secret-key", "first");
        var repeat = service.issue(admin, command, "once-secret-key", "repeat");
        assertThat(repeat.invitationId()).isEqualTo(first.invitationId());
        assertThat(repeat.token()).isNull();
        assertThat(repeat.repeated()).isTrue();
        assertCode(
                () ->
                        service.issue(
                                admin,
                                new PlatformEntryService.IssueCommand("BASIC_VISITOR", null, 4, 7),
                                "once-secret-key",
                                "conflict"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertCode(
                () ->
                        service.issue(
                                admin,
                                new PlatformEntryService.IssueCommand("ADMINISTRATOR", null, 1, 7),
                                "no-admin-key",
                                "invalid"),
                ApiErrorCode.INVALID_REQUEST);
        assertThat(mapper.invitation(first.invitationId()).digest()).doesNotContain(first.token());
        assertThat(mapper.invitation(first.invitationId()).digest()).hasSize(64);
    }

    @Test
    void ordinaryMemberVisitorAndRestrictedIdentityCannotIssueOrRevokeInvitations() {
        var invite = issue("BASIC_VISITOR", 1, null);
        for (boolean member : new boolean[] {true, false}) {
            var actor = actor();
            fixtureProfile(actor, member, false);
            assertCode(
                    () ->
                            service.issue(
                                    actor,
                                    new PlatformEntryService.IssueCommand(
                                            "BASIC_VISITOR", null, 1, 7),
                                    UUID.randomUUID().toString(),
                                    "issue"),
                    ApiErrorCode.ACCESS_DENIED);
            assertCode(
                    () -> service.revoke(actor, invite.invitationId(), "revoke"),
                    ApiErrorCode.ACCESS_DENIED);
        }
        assertCode(
                () ->
                        service.issue(
                                actor(),
                                new PlatformEntryService.IssueCommand("BASIC_VISITOR", null, 1, 7),
                                "unentered-key",
                                "issue"),
                ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void accountDenialOutageAndPlatformSuspensionConsumeNoPlace() {
        var invite = issue("MEMBER_INVITATION", 1, null);
        var denied = actor();
        reason.set(SsoAccessState.Reason.ACCOUNT_FROZEN);
        version.incrementAndGet();
        assertCode(
                () -> service.redeem(denied, invite.token(), true, "deny"),
                ApiErrorCode.SSO_ACCESS_DENIED);
        reason.set(SsoAccessState.Reason.ACTIVE);
        version.incrementAndGet();
        var suspended = actor();
        fixtureProfile(suspended, false, true);
        assertCode(
                () -> service.redeem(suspended, invite.token(), true, "suspend"),
                ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        var failing =
                new SsoAccessObservationService(
                        subject -> {
                            throw new SsoStateUnavailableException();
                        },
                        observations,
                        "https://auth.example",
                        new org.las.log.time.TimeAuthority(clock, () -> clock.nanos),
                        null);
        var offline =
                new PlatformEntryService(
                        mapper,
                        failing,
                        sessions,
                        new InvitationSecrets(keys),
                        clock,
                        transactions);
        assertThatThrownBy(() -> offline.redeem(actor(), invite.token(), true, "outage"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isZero();
        assertThat(count("invitation_redemptions")).isZero();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE outcome<>'SUCCEEDED'")
                                .query(Long.class)
                                .single())
                .isEqualTo(3);
    }

    @Test
    void finalPlaceConcurrentDistinctPrincipalsAdmitsExactlyOne() throws Exception {
        var invite = issue("BASIC_VISITOR", 1, null);
        var a = actor();
        var b = actor();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var x = executor.submit(() -> redeemAfter(start, a, invite.token()));
            var y = executor.submit(() -> redeemAfter(start, b, invite.token()));
            start.countDown();
            assertThat(java.util.List.of(x.get(10, TimeUnit.SECONDS), y.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(count("invitation_redemptions")).isOne();
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isOne();
    }

    @Test
    void samePrincipalConcurrentRedemptionCommitsOnceAndReturnsRepeat() throws Exception {
        var invite = issue("BASIC_VISITOR", 2, null);
        var user = actor();
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<PlatformEntryService.Redeemed> command =
                    () -> {
                        start.await();
                        return service.redeem(user, invite.token(), true, "race");
                    };
            var a = executor.submit(command);
            var b = executor.submit(command);
            start.countDown();
            assertThat(
                            java.util.List.of(
                                    a.get(10, TimeUnit.SECONDS).repeated(),
                                    b.get(10, TimeUnit.SECONDS).repeated()))
                    .containsExactlyInAnyOrder(false, true);
        }
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isOne();
        assertThat(count("platform_profiles")).isEqualTo(2);
    }

    @Test
    void auditOrOutboxFailureRollsBackProfileCapacityAndRelation() {
        var invite = issue("MEMBER_INVITATION", 1, null);
        var user = actor();
        jdbc.sql(
                        "ALTER TABLE laslog.platform_notification_outbox ADD CONSTRAINT fixture_no_notify CHECK(kind<>'INVITATION_REDEEMED')")
                .update();
        try {
            assertCode(
                    () ->
                            service.redeem(
                                    user, invite.token(), true, java.util.List.of(), "rollback"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_notification_outbox DROP CONSTRAINT fixture_no_notify")
                    .update();
        }
        assertThat(mapper.findPrincipal(user.issuer(), user.subject())).isNull();
        assertThat(count("invitation_redemptions")).isZero();
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isZero();
        assertThat(
                        service.redeem(user, invite.token(), true, java.util.List.of(), "retry")
                                .relationship())
                .isEqualTo("MEMBER");
    }

    @Test
    void exactInvitationAndObservationExpiryAfterLockWaitCannotGrant() throws Exception {
        var invite = issue("BASIC_VISITOR", 1, null);
        var user = actor();
        access.current(user.subject());
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            try (var lock =
                    connection.prepareStatement(
                            "SELECT invitation_id FROM laslog.onboarding_invitations WHERE invitation_id=? FOR UPDATE")) {
                lock.setObject(1, invite.invitationId());
                lock.executeQuery();
                try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                    var command =
                            executor.submit(
                                    () -> service.redeem(user, invite.token(), true, "late"));
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%onboarding_invitations%')")
                                                    .query(Boolean.class)
                                                    .single());
                    clock.advance(60);
                    connection.commit();
                    assertThatThrownBy(() -> command.get(10, TimeUnit.SECONDS))
                            .hasCauseInstanceOf(SsoStateUnavailableException.class);
                }
            }
        }
        assertThat(count("invitation_redemptions")).isZero();
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isZero();
    }

    @Test
    void revokedExpiredTamperedOrUnconfirmedLinkCreatesNoEntry() {
        var invite = issue("BASIC_VISITOR", 1, null);
        var user = actor();
        assertCode(
                () -> service.redeem(user, invite.token(), false, "no-confirm"),
                ApiErrorCode.INVALID_REQUEST);
        assertCode(
                () ->
                        service.inspect(
                                user,
                                invite.token().substring(0, 79)
                                        + (invite.token().endsWith("A") ? "B" : "A"),
                                "tamper"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        service.revoke(admin, invite.invitationId(), "revoke");
        assertCode(
                () -> service.redeem(user, invite.token(), true, "revoked"),
                ApiErrorCode.INVITATION_UNAVAILABLE);
        var expired = issue("BASIC_VISITOR", 1, null);
        jdbc.sql(
                        "UPDATE laslog.onboarding_invitations SET created_at=created_at-interval '8 days',expires_at=expires_at-interval '8 days' WHERE invitation_id=:id")
                .param("id", expired.invitationId())
                .update();
        assertCode(
                () -> service.redeem(user, expired.token(), true, "expired"),
                ApiErrorCode.INVITATION_EXPIRED);
        assertThat(count("invitation_redemptions")).isZero();
    }

    @Test
    void exactInvitationExpiryAfterItsRowLockWaitIsRechecked() throws Exception {
        var invite = issue("BASIC_VISITOR", 1, null);
        var user = actor();
        access.current(user.subject());
        jdbc.sql(
                        "UPDATE laslog.onboarding_invitations SET expires_at=:until WHERE invitation_id=:id")
                .param("until", clock.time.plusSeconds(1).atOffset(ZoneOffset.UTC))
                .param("id", invite.invitationId())
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            try (var lock =
                    connection.prepareStatement(
                            "SELECT invitation_id FROM laslog.onboarding_invitations WHERE invitation_id=? FOR UPDATE")) {
                lock.setObject(1, invite.invitationId());
                lock.executeQuery();
                try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                    var command =
                            executor.submit(
                                    () -> service.redeem(user, invite.token(), true, "expire"));
                    org.awaitility.Awaitility.await()
                            .atMost(Duration.ofSeconds(5))
                            .until(
                                    () ->
                                            jdbc.sql(
                                                            "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%onboarding_invitations%')")
                                                    .query(Boolean.class)
                                                    .single());
                    clock.advance(1);
                    connection.commit();
                    assertThatThrownBy(() -> command.get(10, TimeUnit.SECONDS))
                            .hasCauseInstanceOf(ApiException.class);
                }
            }
        }
        assertThat(count("invitation_redemptions")).isZero();
        assertThat(mapper.invitation(invite.invitationId()).redeemed()).isZero();
    }

    @Test
    void administratorReductionBarrierCompletesBeforeSubsequentIssueCanSucceed() throws Exception {
        var user = actor();
        access.current(admin.subject());
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection
                    .createStatement()
                    .executeQuery(
                            "SELECT singleton FROM laslog.platform_authority_gate FOR UPDATE");
            try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
                var issue =
                        executor.submit(
                                () ->
                                        service.issue(
                                                admin,
                                                new PlatformEntryService.IssueCommand(
                                                        "BASIC_VISITOR", null, 1, 7),
                                                "reduction-key",
                                                "issue"));
                org.awaitility.Awaitility.await()
                        .atMost(Duration.ofSeconds(5))
                        .until(
                                () ->
                                        jdbc.sql(
                                                        "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%platform_authority_gate%')")
                                                .query(Boolean.class)
                                                .single());
                try (var update =
                        connection.prepareStatement(
                                "UPDATE laslog.platform_administrators SET active=false WHERE principal_id=?")) {
                    update.setObject(1, adminId);
                    update.executeUpdate();
                }
                connection.commit();
                assertThatThrownBy(() -> issue.get(10, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(ApiException.class);
            }
        }
        assertThat(count("onboarding_invitations")).isZero();
        assertThat(service.entry(user, "entry").relationship()).isEqualTo("UNENTERED");
    }

    @Test
    void invitationKeyRotationRetainsOldDigestVerificationAndReplaysNeverRestoreLostAuthority() {
        var invite = issue("BASIC_VISITOR", 1, null);
        String next = java.util.Base64.getEncoder().encodeToString(new byte[32]);
        var rotated =
                new PlatformEntryService(
                        mapper,
                        access,
                        sessions,
                        new InvitationSecrets(
                                new SecurityStateProperties(
                                        true,
                                        "next",
                                        Map.of(
                                                "fixture",
                                                keys.tokenKeys().get("fixture"),
                                                "next",
                                                next))),
                        clock,
                        transactions);
        assertThat(rotated.inspect(actor(), invite.token(), "old-key").invitationId())
                .isEqualTo(invite.invitationId());
        var command = new PlatformEntryService.IssueCommand("BASIC_VISITOR", null, 1, 7);
        service.issue(admin, command, "lost-role-key", "issue");
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:id")
                .param("id", adminId)
                .update();
        assertCode(
                () -> service.issue(admin, command, "lost-role-key", "replay"),
                ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void actualV9UpgradeAddsNoProfileAdminOrInvitationAndPreservesLoginCustody() throws Exception {
        String database = "entry_upgrade_" + UUID.randomUUID().toString().replace("-", "");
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
                    .target("9")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            fixture.sql(
                            "INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,http_session_digest,created_at,idle_expires_at,absolute_expires_at,state) "
                                    + "VALUES(:id,:generation,'https://auth.example',:subject,repeat('a',64),now(),now()+interval '1 hour',now()+interval '2 hours','ACTIVE')")
                    .param("id", UUID.randomUUID())
                    .param("generation", UUID.randomUUID())
                    .param("subject", UUID.randomUUID())
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.local_login_sessions")
                                    .query(Long.class)
                                    .single())
                    .isOne();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.platform_profiles")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT count(*) FROM laslog.platform_administrators")
                                    .query(Long.class)
                                    .single())
                    .isZero();
            assertThat(
                            fixture.sql("SELECT initialized FROM laslog.platform_authority_gate")
                                    .query(Boolean.class)
                                    .single())
                    .isFalse();
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    @Test
    void managementAuditIsAppendOnlyAndContainsNoInvitationBearer() {
        var invite = issue("BASIC_VISITOR", 1, null);
        assertThatThrownBy(
                        () ->
                                jdbc.sql("UPDATE laslog.platform_audit_events SET reason='ALTERED'")
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.platform_audit_events").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(
                        jdbc.sql("SELECT row_to_json(a)::text FROM laslog.platform_audit_events a")
                                .query(String.class)
                                .list())
                .allSatisfy(value -> assertThat(value).doesNotContain(invite.token()));
    }

    @Test
    void competingIssueRequestsWithSameKeyCommitOneInvitationAndOneRawDelivery() throws Exception {
        var command = new PlatformEntryService.IssueCommand("BASIC_VISITOR", null, 2, 7);
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<PlatformEntryService.Issued> issue =
                    () -> {
                        start.await();
                        return service.issue(admin, command, "concurrent-key", "issue");
                    };
            var a = executor.submit(issue);
            var b = executor.submit(issue);
            start.countDown();
            var first = a.get(10, TimeUnit.SECONDS);
            var second = b.get(10, TimeUnit.SECONDS);
            assertThat(first.invitationId()).isEqualTo(second.invitationId());
            assertThat(java.util.List.of(first.repeated(), second.repeated()))
                    .containsExactlyInAnyOrder(false, true);
            assertThat((first.token() == null ? 0 : 1) + (second.token() == null ? 0 : 1)).isOne();
        }
        assertThat(count("onboarding_invitations")).isOne();
        assertThat(count("invitation_issue_receipts")).isOne();
    }

    private PlatformEntryService.Issued issue(String kind, int max, UUID target) {
        return service.issue(
                admin,
                new PlatformEntryService.IssueCommand(kind, target, max, 7),
                UUID.randomUUID().toString(),
                "issue");
    }

    private EntryActor actor() {
        UUID subject = UUID.randomUUID();
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        subject,
                        "sid-" + subject,
                        clock.time.plusSeconds(3600),
                        clock.time.plusSeconds(7200),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "fixture-token", clock.time, clock.time.plusSeconds(3600)),
                                null,
                                Set.of()));
        return new EntryActor("https://auth.example", subject, handle);
    }

    private UUID fixtureProfile(EntryActor actor, boolean member, boolean suspended) {
        UUID id = UUID.randomUUID();
        mapper.ensurePrincipal(
                new EntryMapper.Principal(id, actor.issuer(), actor.subject(), false));
        mapper.insertProfile(id, clock.time, member);
        if (suspended)
            jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                    .param("id", id)
                    .update();
        return id;
    }

    private SsoAccessState state() {
        var value = reason.get();
        return new SsoAccessState(
                "fixture-epoch",
                value == SsoAccessState.Reason.ACTIVE
                        ? SsoAccessState.Decision.ALLOWED
                        : SsoAccessState.Decision.DENIED,
                value,
                version.get(),
                Instant.parse("2026-10-12T00:00:00Z"));
    }

    private boolean redeemAfter(
            java.util.concurrent.CountDownLatch start, EntryActor actor, String token)
            throws Exception {
        start.await();
        try {
            service.redeem(actor, token, true, "race");
            return true;
        } catch (ApiException denied) {
            return false;
        }
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private static void assertCode(Runnable command, ApiErrorCode code) {
        assertThatThrownBy(command::run)
                .isInstanceOfSatisfying(
                        ApiException.class, failure -> assertThat(failure.code()).isEqualTo(code));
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
