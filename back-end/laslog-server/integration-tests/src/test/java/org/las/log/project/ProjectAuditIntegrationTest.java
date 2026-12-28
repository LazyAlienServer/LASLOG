package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
class ProjectAuditIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectMapper projects;
    @Autowired ProjectAuditMapper audit;
    @Autowired org.las.log.platform.retention.infrastructure.RetentionMapper retention;
    @Autowired ProjectAccountLifecycleMapper lifecycleMapper;
    @Autowired ProjectDeletionMapper deletions;
    @Autowired ProjectMembershipMapper memberships;
    @Autowired org.las.log.platform.governance.infrastructure.GovernanceMapper governance;
    @Autowired ProjectMemberInterventionMapper interventionMapper;
    SsoAccessObservationService currentAccess;
    ProtectedCursor currentCursor;
    ProjectAuditService service;
    SessionTokenCustody sessions;
    TimeAuthority time;
    Instant now;
    UUID project, ownerId, adminId;
    EntryActor owner, admin;

    @BeforeEach
    void setup() {
        var wall = Clock.fixed(Instant.parse("2028-02-28T20:00:00Z"), ZoneOffset.UTC);
        time = new TimeAuthority(wall, () -> 0L);
        now = time.instant();
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions = new SessionTokenCustody(custody, keys.cipher(), transactions, time);
        sessions.start();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        ownerId = UUID.randomUUID();
        adminId = UUID.randomUUID();
        owner = actor(ownerId);
        admin = actor(adminId);
        project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,'Audit evidence project','PROJECT_PRIVATE',:at,:at)")
                .param("p", project)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        for (UUID principal : List.of(ownerId, adminId))
            jdbc.sql(
                            "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                    .param("m", UUID.randomUUID())
                    .param("p", project)
                    .param("u", principal)
                    .param("at", now.atOffset(ZoneOffset.UTC))
                    .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)")
                .param("p", project)
                .param("u", ownerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        var access =
                new SsoAccessObservationService(
                        id ->
                                new SsoAccessState(
                                        "project-audit",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        now),
                        observations,
                        "https://auth.example",
                        time,
                        null);
        service =
                new ProjectAuditService(
                        audit,
                        projects,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        new ProjectAccountLifecycle(lifecycleMapper, transactions),
                        "https://auth.example");
        currentAccess = access;
        currentCursor = new ProtectedCursor(keys, time);
    }

    @Test
    void appointmentAllowsDailyAuditButNotCoreOrInterventionEvidence() {
        UUID event =
                change(
                        project,
                        ownerId,
                        "MEMBER_REMOVED",
                        UUID.randomUUID(),
                        now.minusSeconds(10),
                        now.plusSeconds(10));
        assertThat(service.audit(owner, project, 20, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .containsExactly(event);
        delegate();
        change(
                project,
                ownerId,
                "PROJECT_MEMBER_REMOVED",
                UUID.randomUUID(),
                now.minusSeconds(5),
                now.plusSeconds(10));
        change(
                project,
                ownerId,
                "PROJECT_ADMINISTRATOR_APPOINTED",
                UUID.randomUUID(),
                now.minusSeconds(3),
                now.plusSeconds(10));
        assertThat(service.audit(admin, project, 20, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .containsExactly(event);
        denied(() -> service.audit(owner, UUID.randomUUID(), 20, null));
    }

    @Test
    void inheritedPlatformReviewIsCurrentAndBusinessBoundedDuringSuspension() {
        UUID expected =
                change(
                        project,
                        ownerId,
                        "MEMBER_REMOVED",
                        UUID.randomUUID(),
                        now.minusSeconds(10),
                        now.plusSeconds(100));
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:u,true,:at)")
                .param("u", adminId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThat(service.audit(admin, project, 20, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .containsExactly(expected);
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:u")
                .param("u", adminId)
                .update();
        denied(() -> service.audit(admin, project, 20, null));
    }

    @Test
    void originalReasonDeadlineIsLogicalBeforePhysicalErasure() {
        UUID expired =
                change(
                        project,
                        ownerId,
                        "MEMBER_REMOVED",
                        UUID.randomUUID(),
                        now.atOffset(ZoneOffset.UTC).minusYears(2).toInstant(),
                        now);
        var item = service.audit(owner, project, 20, null).items().getFirst();
        assertThat(item.eventId()).isEqualTo(expired);
        assertThat(item.reason()).isNull();
        assertThat(item.reasonExpired()).isTrue();
        assertThat(item.action()).isEqualTo("MEMBER_REMOVED");
    }

    @Test
    void everyPageRequiresCurrentOwnershipAndCursorCannotCrossScopeOrLimit() {
        change(
                project,
                ownerId,
                "MEMBER_REMOVED",
                UUID.randomUUID(),
                now.minusSeconds(2),
                now.plusSeconds(100));
        change(
                project,
                ownerId,
                "MEMBER_REMOVED",
                UUID.randomUUID(),
                now.minusSeconds(1),
                now.plusSeconds(100));
        var first = service.audit(owner, project, 1, null);
        assertThat(first.nextCursor()).isNotNull();
        assertThatThrownBy(() -> service.audit(owner, project, 2, first.nextCursor()))
                .isInstanceOf(ApiException.class);
        jdbc.sql("DELETE FROM laslog.project_owners WHERE project_id=:p AND principal_id=:u")
                .param("p", project)
                .param("u", ownerId)
                .update();
        denied(() -> service.audit(owner, project, 1, first.nextCursor()));
    }

    @Test
    void delegatedHistoryFiltersExactResourceAndNeverOwnerOrAdministratorHistory() {
        delegate();
        UUID invitation = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_member_invitations(invitation_id,project_id,target_id,issuer_id,issued_at,expires_at,state) VALUES(:i,:p,:u,:o,:at,:until,'PENDING')")
                .param("i", invitation)
                .param("p", project)
                .param("u", adminId)
                .param("o", ownerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .param("until", now.plusSeconds(7 * 86400L).atOffset(ZoneOffset.UTC))
                .update();
        UUID expected =
                change(
                        project,
                        ownerId,
                        "INVITATION_ISSUED",
                        invitation,
                        now.minusSeconds(2),
                        now.plusSeconds(100));
        change(
                project,
                ownerId,
                "OWNER_APPROVE",
                invitation,
                now.minusSeconds(1),
                now.plusSeconds(100));
        assertThat(
                        service.history(admin, project, "MEMBER_INVITATION", invitation, 1, null)
                                .items())
                .extracting(ProjectAuditService.Event::eventId)
                .containsExactly(expected);
        denied(() -> service.history(admin, project, "OWNER_PROPOSAL", invitation, 20, null));
        denied(
                () ->
                        service.history(
                                admin, project, "MEMBER_INVITATION", UUID.randomUUID(), 20, null));
    }

    @Test
    void terminalActorUsesDeletedUserMarkerWithoutRetiredProfileLabel() {
        UUID former = UUID.randomUUID();
        var actor = actor(former);
        change(
                project,
                former,
                "MEMBER_REMOVED",
                UUID.randomUUID(),
                now.minusSeconds(10),
                now.plusSeconds(100));
        jdbc.sql(
                        "INSERT INTO laslog.project_trusted_deleted_subjects(issuer,subject,deleted_at,first_eligible_at,audit_id) VALUES(:issuer,:subject,:at,:at,:event)")
                .param("issuer", actor.issuer())
                .param("subject", actor.subject())
                .param("at", now.atOffset(ZoneOffset.UTC))
                .param("event", UUID.randomUUID())
                .update();
        var attribution = service.audit(owner, project, 20, null).items().getFirst().actor();
        assertThat(attribution.kind()).isEqualTo("DELETED_USER");
        assertThat(attribution.principalId()).isEqualTo(former);
    }

    @Test
    void businessRetentionErasesReasonWithoutDeletingMinimalDecision() {
        UUID expected =
                change(
                        project,
                        ownerId,
                        "MEMBER_REMOVED",
                        UUID.randomUUID(),
                        now.atOffset(ZoneOffset.UTC).minusYears(2).toInstant(),
                        now);
        new org.las.log.platform.retention.SharedRetentionService(retention, time, transactions)
                .runBatch(100);
        var event = service.audit(owner, project, 20, null).items().getFirst();
        assertThat(event.eventId()).isEqualTo(expected);
        assertThat(event.reason()).isNull();
        assertThat(event.reasonExpired()).isTrue();
        assertThat(event.actor().principalId()).isEqualTo(ownerId);
    }

    @Test
    void expiredVisibilityAttemptsAreFilteredBeforeLimitAndSecurityFieldsNeverProjected() {
        UUID visible = UUID.randomUUID();
        visibility(visible, now.minusSeconds(20), now.plusSeconds(100));
        for (int i = 0; i < 3; i++) visibility(UUID.randomUUID(), now.minusSeconds(i + 1), now);
        var result = service.audit(owner, project, 1, null);
        assertThat(result.items())
                .extracting(ProjectAuditService.Event::eventId)
                .containsExactly(visible);
        assertThat(result.nextCursor()).isNull();
        assertThat(result.items().getFirst().action()).isEqualTo("PROJECT_VISIBILITY_ATTEMPT");
        assertThat(result.items().getFirst().reason()).isNull();
    }

    void visibility(UUID event, Instant at, Instant until) {
        jdbc.sql(
                        "INSERT INTO laslog.project_visibility_events(event_id,project_id,actor_issuer,actor_subject,previous_visibility,resulting_visibility,outcome,reason_code,request_source,occurred_at,retain_until) VALUES(:e,:p,:issuer,:subject,'MEMBER_VISIBLE','PROJECT_PRIVATE','DENIED','RESOURCE_NOT_FOUND','sensitive-request-source',:at,:until)")
                .param("e", event)
                .param("p", project)
                .param("issuer", owner.issuer())
                .param("subject", owner.subject())
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", until.atOffset(ZoneOffset.UTC))
                .update();
    }

    @Test
    void requiredGovernanceEvidenceSurvivesRealRootForCurrentPlatformReviewButNeverFormerOwners()
            throws Exception {
        platformReviewer();
        UUID proposal = proposal();
        Instant deadline = now.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        UUID consent =
                change(project, ownerId, "OWNER_APPROVE", proposal, now.minusSeconds(3), deadline);
        UUID intervention =
                change(
                        project,
                        adminId,
                        "OWNER_FORCED_REMOVAL",
                        ownerId,
                        now.minusSeconds(2),
                        deadline);
        UUID visibility = UUID.randomUUID();
        visibility(visibility, now.minusSeconds(1), deadline);
        assertThat(service.history(owner, project, "OWNER_PROPOSAL", proposal, 20, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .contains(consent);
        replayRealRoot();
        denied(() -> service.audit(owner, project, 20, null));
        denied(() -> service.history(owner, project, "OWNER_PROPOSAL", proposal, 20, null));
        var retained = service.audit(admin, project, 20, null).items();
        assertThat(retained)
                .extracting(ProjectAuditService.Event::eventId)
                .contains(consent, intervention, visibility);
        assertThat(retained)
                .filteredOn(e -> e.eventId().equals(visibility))
                .singleElement()
                .satisfies(
                        e -> {
                            assertThat(e.previousVisibility()).isEqualTo("MEMBER_VISIBLE");
                            assertThat(e.resultingVisibility()).isEqualTo("PROJECT_PRIVATE");
                        });
        assertThat(retained)
                .filteredOn(e -> e.eventId().equals(intervention))
                .singleElement()
                .satisfies(
                        e -> {
                            assertThat(e.reason()).isEqualTo("confidential business reason");
                            assertThat(e.actor().principalId()).isEqualTo(adminId);
                            assertThat(e.targetId()).isEqualTo(ownerId);
                        });
        assertThat(service.history(admin, project, "OWNER_PROPOSAL", proposal, 20, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .contains(consent);
        var consentJson =
                tools.jackson.databind.json.JsonMapper.builder()
                        .build()
                        .valueToTree(
                                service
                                        .history(
                                                admin,
                                                project,
                                                "OWNER_PROPOSAL",
                                                proposal,
                                                20,
                                                null)
                                        .items()
                                        .stream()
                                        .filter(e -> e.eventId().equals(consent))
                                        .findFirst()
                                        .orElseThrow());
        assertThat(consentJson.path("consent").path("response").stringValue()).isEqualTo("APPROVE");
        assertThat(consentJson.path("consent").path("candidateId").stringValue())
                .isEqualTo(adminId.toString());
        assertThat(consentJson.path("consent").path("ownerSetVersion").stringValue())
                .isEqualTo("0");
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:u")
                .param("u", adminId)
                .update();
        denied(() -> service.audit(admin, project, 20, null));
    }

    @Test
    void requiredRootEvidenceIsActuallyRemovedAtOriginalDeadlineBySharedRetention()
            throws Exception {
        platformReviewer();
        UUID proposal = proposal();
        Instant deadline = now.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        UUID consent =
                change(project, ownerId, "OWNER_REJECT", proposal, now.minusSeconds(2), deadline);
        UUID visibility = UUID.randomUUID();
        visibility(visibility, now.minusSeconds(1), deadline);
        replayRealRoot();
        assertThat(service.history(admin, project, "OWNER_PROPOSAL", proposal, 20, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .contains(consent);
        // Reader remains before expiry: disappearing rows after the independent writer proves
        // physical cleanup through the public read seam.
        var retentionTime = new TimeAuthority(Clock.fixed(deadline, ZoneOffset.UTC), () -> 0L);
        new org.las.log.platform.retention.SharedRetentionService(
                        retention, retentionTime, transactions)
                .runBatch(100);
        assertThat(service.audit(admin, project, 100, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .doesNotContain(consent, visibility);
        denied(() -> service.history(admin, project, "OWNER_PROPOSAL", proposal, 20, null));
    }

    @Test
    void ownerConsentIsGovernanceHistoryNotPrivatePollBallot() {
        UUID proposal = proposal();
        Instant deadline = now.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        UUID approved =
                change(project, ownerId, "OWNER_APPROVE", proposal, now.minusSeconds(2), deadline);
        UUID rejected =
                change(project, ownerId, "OWNER_REJECT", proposal, now.minusSeconds(1), deadline);
        assertThat(service.audit(owner, project, 20, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .contains(approved, rejected);
        assertThat(service.history(owner, project, "OWNER_PROPOSAL", proposal, 20, null).items())
                .extracting(ProjectAuditService.Event::eventId)
                .containsExactly(rejected, approved);
        delegate();
        denied(() -> service.history(admin, project, "OWNER_PROPOSAL", proposal, 20, null));
    }

    @Test
    void issuedInterventionInvitationHasOwnOriginalKeyReceiptAndExactRetainedHistory()
            throws Exception {
        platformReviewer();
        UUID target = UUID.randomUUID();
        actor(target);
        var guard = interventionGuard();
        String key = "audit-issued-intervention";
        var issued =
                interventions()
                        .issue(
                                admin,
                                project,
                                target,
                                "OWNER_REQUEST",
                                "requested invitation",
                                guard,
                                interventionEtag(guard),
                                key,
                                "audit-issue");
        assertOriginalReceipt(key, issued, "PROJECT_MEMBER_INVITATION_ISSUED");
        assertInterventionHistory(
                "MEMBER_INVITATION",
                issued.targetId(),
                "PROJECT_MEMBER_INVITATION_ISSUED",
                "OWNER_REQUEST: requested invitation");
        replayRealRoot();
        assertInterventionHistory(
                "MEMBER_INVITATION",
                issued.targetId(),
                "PROJECT_MEMBER_INVITATION_ISSUED",
                "OWNER_REQUEST: requested invitation");
        denied(
                () ->
                        service.history(
                                owner, project, "MEMBER_INVITATION", issued.targetId(), 20, null));
    }

    @Test
    void revokedInterventionInvitationHasOwnOriginalKeyReceiptAndExactRetainedHistory()
            throws Exception {
        platformReviewer();
        UUID target = UUID.randomUUID();
        actor(target);
        var guard = interventionGuard();
        var issued =
                interventions()
                        .issue(
                                admin,
                                project,
                                target,
                                "DISPUTE",
                                "admission review",
                                guard,
                                interventionEtag(guard),
                                "audit-revoke-precondition",
                                "audit-issue");
        guard = interventionGuard();
        String key = "audit-revoked-intervention";
        var revoked =
                interventions()
                        .revoke(
                                admin,
                                project,
                                issued.targetId(),
                                "0",
                                "DISPUTE",
                                "pause invitation",
                                guard,
                                interventionEtag(guard),
                                key,
                                "audit-revoke");
        assertOriginalReceipt(key, revoked, "PROJECT_MEMBER_INVITATION_REVOKED");
        assertInterventionHistory(
                "MEMBER_INVITATION",
                issued.targetId(),
                "PROJECT_MEMBER_INVITATION_REVOKED",
                "DISPUTE: pause invitation");
        replayRealRoot();
        assertInterventionHistory(
                "MEMBER_INVITATION",
                issued.targetId(),
                "PROJECT_MEMBER_INVITATION_REVOKED",
                "DISPUTE: pause invitation");
    }

    @Test
    void removedInterventionMembershipHasOwnOriginalKeyReceiptAndExactRetainedHistory()
            throws Exception {
        platformReviewer();
        UUID target = UUID.randomUUID(), membership = UUID.randomUUID();
        actor(target);
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", membership)
                .param("p", project)
                .param("u", target)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        var guard = interventionGuard();
        String key = "audit-removed-intervention";
        var removed =
                interventions()
                        .remove(
                                admin,
                                project,
                                target,
                                false,
                                "SECURITY_EVENT",
                                "end membership",
                                guard,
                                interventionEtag(guard),
                                key,
                                "audit-remove");
        assertOriginalReceipt(key, removed, "PROJECT_MEMBER_REMOVED");
        assertThat(removed.targetId()).isEqualTo(membership);
        assertInterventionHistory(
                "MEMBERSHIP",
                membership,
                "PROJECT_MEMBER_REMOVED",
                "SECURITY_EVENT: end membership");
        replayRealRoot();
        assertInterventionHistory(
                "MEMBERSHIP",
                membership,
                "PROJECT_MEMBER_REMOVED",
                "SECURITY_EVENT: end membership");
    }

    @Test
    void rootExecutionAuditIsExactSystemEvidenceNotGeneralPlatformAudit() throws Exception {
        platformReviewer();
        var root = replayRealRoot();
        UUID unrelated = UUID.randomUUID();
        entry.audit(
                new PlatformJournal.Audit(
                        unrelated,
                        admin.issuer(),
                        admin.subject(),
                        "MEMBER_REMOVED",
                        project,
                        "SUCCEEDED",
                        "unrelated platform metadata",
                        null,
                        null,
                        "unrelated-platform-event",
                        now,
                        now.atOffset(ZoneOffset.UTC).plusYears(2).toInstant()));
        var result = service.audit(admin, project, 20, null);
        assertThat(result.items())
                .extracting(ProjectAuditService.Event::eventId)
                .containsExactly(root.auditId());
        var execution = result.items().getFirst();
        assertThat(execution.action()).isEqualTo("PROJECT_DELETION_EXECUTION");
        assertThat(execution.actor().kind()).isEqualTo("SYSTEM");
        assertThat(execution.actor().principalId()).isNull();
        assertThat(execution.targetId()).isEqualTo(project);
        assertThat(execution.occurredAt()).isEqualTo(root.deletedAt());
        assertThat(execution.outcome()).isEqualTo("SUCCEEDED");
        assertThat(result.nextCursor()).isNull();
        denied(() -> service.audit(owner, project, 20, null));
    }

    @Test
    void rootExecutionAuditRetainsUtcCalendarDeadlineInNonUtcDatabaseSession() throws Exception {
        platformReviewer();
        var root = replayRealRoot();
        assertThat(root.deletedAt()).isEqualTo(Instant.parse("2028-02-28T20:00:00Z"));
        // SSO withCurrent starts REQUIRES_NEW, so the fixture changes timezone at its real
        // login-epoch pin, not an outer transaction.
        String fixture = "audit_calendar_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + fixture
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN SET LOCAL TIME ZONE 'Asia/Shanghai'; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + fixture
                                + " BEFORE UPDATE ON laslog.local_login_sessions FOR EACH ROW WHEN (NEW.login_id='"
                                + admin.login().loginId()
                                + "'::uuid) EXECUTE FUNCTION laslog."
                                + fixture
                                + "()")
                .update();
        try {
            var result = service.audit(admin, project, 20, null);
            assertThat(result.items())
                    .extracting(ProjectAuditService.Event::eventId)
                    .containsExactly(root.auditId());
            assertThat(result.items().getFirst().actor().kind()).isEqualTo("SYSTEM");
            assertThat(result.items().getFirst().action()).isEqualTo("PROJECT_DELETION_EXECUTION");
        } finally {
            jdbc.sql("DROP TRIGGER " + fixture + " ON laslog.local_login_sessions").update();
            jdbc.sql("DROP FUNCTION laslog." + fixture + "()").update();
        }
    }

    ProjectMemberInterventionService interventions() {
        return new ProjectMemberInterventionService(
                memberships,
                interventionMapper,
                entry,
                facts,
                sessions,
                currentAccess,
                time,
                "https://auth.example");
    }

    ProjectMembershipService ordinary() {
        return new ProjectMembershipService(
                memberships,
                projects,
                entry,
                facts,
                sessions,
                currentAccess,
                time,
                currentCursor,
                "https://auth.example");
    }

    ProjectMemberInterventionService.Guard interventionGuard() {
        var queries =
                new ProjectQueryService(
                        projects,
                        entry,
                        facts,
                        sessions,
                        currentAccess,
                        time,
                        currentCursor,
                        "https://auth.example");
        var g = queries.governance(admin, project);
        return new ProjectMemberInterventionService.Guard(
                g.managementVersion(), g.ownerSetVersion(), true);
    }

    static String interventionEtag(ProjectMemberInterventionService.Guard guard) {
        return "\"v" + guard.managementVersion() + "\"";
    }

    void assertOriginalReceipt(
            String key, ProjectMembershipService.Receipt original, String action) {
        var receipt = ordinary().status(admin, null, key);
        assertThat(receipt.operationId()).isEqualTo(original.operationId());
        assertThat(receipt.targetId()).isEqualTo(original.targetId());
        assertThat(receipt.action()).isEqualTo(action);
        assertThat(receipt.repeated()).isTrue();
        denied(() -> ordinary().status(owner, null, key));
    }

    void assertInterventionHistory(String type, UUID resource, String action, String reason) {
        assertThat(service.history(admin, project, type, resource, 20, null).items())
                .filteredOn(e -> e.action().equals(action))
                .singleElement()
                .satisfies(
                        e -> {
                            assertThat(e.targetId()).isEqualTo(resource);
                            assertThat(e.actor().principalId()).isEqualTo(adminId);
                            assertThat(e.reason()).isEqualTo(reason);
                        });
        denied(() -> service.history(admin, project, type, UUID.randomUUID(), 20, null));
    }

    void platformReviewer() {
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:u,true,:at)")
                .param("u", adminId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    UUID proposal() {
        UUID proposal = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_owner_proposals(proposal_id,project_id,proposer_id,candidate_id,owner_set_version,state,created_at) VALUES(:id,:p,:owner,:candidate,0,'PENDING',:at)")
                .param("id", proposal)
                .param("p", project)
                .param("owner", ownerId)
                .param("candidate", adminId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owner_responses(proposal_id,principal_id,response,responded_at,owner_set_version) VALUES(:id,:owner,'APPROVE',:at,0)")
                .param("id", proposal)
                .param("owner", ownerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        return proposal;
    }

    org.las.log.platform.deletion.SuppressionLedger.Root replayRealRoot() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String database = "audit_ledger_" + suffix, role = "audit_runtime_" + suffix;
        UUID ledgerId = UUID.randomUUID();
        jdbc.sql("CREATE DATABASE " + database).update();
        jdbc.sql("CREATE ROLE " + role + " LOGIN PASSWORD 'isolated-fixture'").update();
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + database;
        String schema =
                java.nio.file.Files.readString(
                                java.nio.file.Path.of("../../tools/deletion-ledger/schema.sql"))
                        .replace(":'ledger_id'", "'" + ledgerId + "'")
                        .replace(":\"ledger_role\"", "\"" + role + "\"");
        try (var connection =
                new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                url, PG.getUsername(), PG.getPassword())
                        .getConnection()) {
            connection.createStatement().execute(schema);
        }
        var ledger =
                new org.las.log.platform.deletion.PostgresSuppressionLedger(
                        new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                url, role, "isolated-fixture"),
                        ledgerId,
                        2);
        var executor =
                new ProjectDeletionExecutor(
                        deletions,
                        memberships,
                        governance,
                        entry,
                        ledger,
                        ledgerId,
                        "https://auth.example",
                        time,
                        transactions);
        var root =
                ledger.append(
                        org.las.log.platform.deletion.SuppressionLedger.Kind.PROJECT,
                        project,
                        now,
                        1,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        null);
        executor.replayRoot(root);
        var queries =
                new ProjectQueryService(
                        projects,
                        entry,
                        facts,
                        sessions,
                        currentAccess,
                        time,
                        currentCursor,
                        "https://auth.example");
        denied(() -> queries.governance(owner, project));
        return root;
    }

    void delegate() {
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at) VALUES(:id,:p,:u,:at)")
                .param("id", UUID.randomUUID())
                .param("p", project)
                .param("u", adminId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    UUID change(UUID scope, UUID actor, String action, UUID target, Instant at, Instant until) {
        UUID event = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_changes(event_id,project_id,actor_id,action,target_id,reason,occurred_at,retain_until) VALUES(:e,:p,:a,:action,:t,'confidential business reason',:at,:until)")
                .param("e", event)
                .param("p", scope)
                .param("a", actor)
                .param("action", action)
                .param("t", target)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", until.atOffset(ZoneOffset.UTC))
                .update();
        return event;
    }

    EntryActor actor(UUID id) {
        UUID subject = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(id, "https://auth.example", subject, false));
        entry.insertProfile(id, now, true);
        org.las.log.test.PeopleFixtures.ready(jdbc, id);
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        subject,
                        "sid-" + UUID.randomUUID(),
                        now.plusSeconds(172800),
                        now.plusSeconds(259200),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", now, now.plusSeconds(172800)),
                                null,
                                Set.of()));
        return new EntryActor("https://auth.example", subject, handle);
    }

    static void denied(Runnable work) {
        assertThatThrownBy(work::run)
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
    }
}
