package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.ZoneOffset;
import java.util.*;
import org.junit.jupiter.api.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.platform.entry.EntryActor;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Public platform intervention commands, ordinary project reads and named-recipient responses over
 * real PG.
 */
class ProjectMemberInterventionIntegrationTest extends ProjectReadFixture {
    private java.time.Instant legacyAssignmentEnd(UUID id) {
        var value =
                jdbc.sql(
                                "SELECT ended_at FROM laslog.project_role_assignments WHERE assignment_id=:id")
                        .param("id", id)
                        .query((rs, row) -> rs.getObject(1, java.time.OffsetDateTime.class))
                        .list()
                        .getFirst();
        return value == null ? null : value.toInstant();
    }

    private String legacyAssignmentRevision(UUID id) {
        return jdbc.sql(
                        "SELECT revision::text FROM laslog.project_role_assignments WHERE assignment_id=:id")
                .param("id", id)
                .query(String.class)
                .single();
    }

    @Autowired ProjectMembershipMapper memberships;
    @Autowired ProjectMemberInterventionMapper interventionMapper;
    @Autowired ProjectRoleMapper roleMapper;
    ProjectRoleQueries roleQueries;
    ProjectMemberInterventionService interventions;
    ProjectMembershipService ordinary;
    EntryActor administrator;
    UUID administratorId;

    @BeforeEach
    void interventionCommands() {
        administratorId = UUID.randomUUID();
        administrator = actor(administratorId);
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:p,true,:at)")
                .param("p", administratorId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        var access =
                new SsoAccessObservationService(
                        id ->
                                new SsoAccessState(
                                        "project-read",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        now),
                        observations,
                        "https://auth.example",
                        time,
                        null);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        interventions =
                new ProjectMemberInterventionService(
                        memberships,
                        interventionMapper,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        "https://auth.example");
        ordinary =
                new ProjectMembershipService(
                        memberships,
                        mapper,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        "https://auth.example");
        var roleAccess =
                new ProjectRoleAccess(
                        roleMapper,
                        mapper,
                        memberships,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        "https://auth.example");
        roleQueries =
                new ProjectRoleQueries(
                        roleMapper,
                        roleAccess,
                        new ProtectedCursor(keys, time),
                        "https://auth.example");
    }

    ProjectMemberInterventionService.Guard guard(UUID project) {
        var g = service.governance(administrator, project);
        return new ProjectMemberInterventionService.Guard(
                g.managementVersion(), g.ownerSetVersion(), true);
    }

    String etag(ProjectMemberInterventionService.Guard guard) {
        return "\"v" + guard.managementVersion() + "\"";
    }

    @Test
    void
            platformHasNoOrdinaryMutationButExplicitInterventionIssuesVisitorInvitationAndRecipientCanLaterAccept() {
        UUID project = project("Visitor invitation intervention project", "PROJECT_PRIVATE");
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", readerId)
                .update();
        var g = guard(project);
        assertThatThrownBy(
                        () ->
                                ordinary.issue(
                                        administrator,
                                        project,
                                        readerId,
                                        g.managementVersion(),
                                        g.ownerSetVersion(),
                                        etag(g),
                                        true,
                                        "not-an-intervention",
                                        "ordinary"))
                .isInstanceOf(ApiException.class);
        var issued =
                interventions.issue(
                        administrator,
                        project,
                        readerId,
                        "OWNER_REQUEST",
                        "owner requested invitation",
                        g,
                        etag(g),
                        "platform-invite-visitor",
                        "issue");
        var invitation = ordinary.inspect(reader, null, issued.targetId());
        assertThat(invitation.issuerId()).isEqualTo(administratorId);
        assertThat(invitation.expiresAt()).isEqualTo(invitation.issuedAt().plusSeconds(7 * 86400L));
        assertThatThrownBy(
                        () ->
                                ordinary.respond(
                                        reader,
                                        invitation.invitationId(),
                                        "ACCEPT",
                                        "0",
                                        true,
                                        "intervention-response",
                                        "accept"))
                .isInstanceOf(ApiException.class);
        assertThat(ordinary.inspect(reader, null, invitation.invitationId()).state())
                .isEqualTo("PENDING");
        entry.promote(readerId);
        ordinary.respond(
                reader,
                invitation.invitationId(),
                "ACCEPT",
                "0",
                true,
                "intervention-response",
                "accept");
        assertThat(service.authority(reader, project).relationship()).isEqualTo("MEMBER");
        assertThat(service.authority(administrator, project).owner()).isFalse();
        assertThat(
                        interventions
                                .issue(
                                        administrator,
                                        project,
                                        readerId,
                                        "OWNER_REQUEST",
                                        "owner requested invitation",
                                        g,
                                        etag(g),
                                        "platform-invite-visitor",
                                        "retry")
                                .operationId())
                .isEqualTo(issued.operationId());
        assertThat(ordinary.status(administrator, issued.operationId(), null).operationId())
                .isEqualTo(issued.operationId());
    }

    @Test
    void interventionRevokesExactInvitationAndRejectsCrossProjectOrChangedContextKeyReuse() {
        UUID project = project("Revoked intervention project", "PROJECT_PRIVATE"),
                foreign = project("Foreign intervention project", "PROJECT_PRIVATE");
        var initial = guard(project);
        var issued =
                interventions.issue(
                        administrator,
                        project,
                        readerId,
                        "DISPUTE",
                        "pause admission",
                        initial,
                        etag(initial),
                        "dispute-invite-key",
                        "issue");
        var g = guard(project);
        assertThatThrownBy(
                        () ->
                                interventions.revoke(
                                        administrator,
                                        foreign,
                                        issued.targetId(),
                                        "0",
                                        "DISPUTE",
                                        "pause admission",
                                        guard(foreign),
                                        etag(guard(foreign)),
                                        "foreign-revoke-key",
                                        "foreign"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        var revoked =
                interventions.revoke(
                        administrator,
                        project,
                        issued.targetId(),
                        "0",
                        "DISPUTE",
                        "pause admission",
                        g,
                        etag(g),
                        "dispute-revoke-key",
                        "revoke");
        assertThat(ordinary.inspect(reader, null, issued.targetId()).state()).isEqualTo("REVOKED");
        assertThatThrownBy(
                        () ->
                                interventions.revoke(
                                        administrator,
                                        project,
                                        issued.targetId(),
                                        "0",
                                        "SECURITY_EVENT",
                                        "pause admission",
                                        g,
                                        etag(g),
                                        "dispute-revoke-key",
                                        "changed-context"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.IDEMPOTENCY_CONFLICT));
        assertThat(
                        interventions
                                .revoke(
                                        administrator,
                                        project,
                                        issued.targetId(),
                                        "0",
                                        "DISPUTE",
                                        "pause admission",
                                        g,
                                        etag(g),
                                        "dispute-revoke-key",
                                        "retry")
                                .operationId())
                .isEqualTo(revoked.operationId());
    }

    @Test
    void platformRemovalRequiresExplicitAdministratorRevocationAndCannotRemoveOwner() {
        UUID project = project("Administrator removal project", "PROJECT_PRIVATE");
        member(project);
        UUID assignment = assignments(project);
        var g = guard(project);
        assertThatThrownBy(
                        () ->
                                interventions.remove(
                                        administrator,
                                        project,
                                        readerId,
                                        false,
                                        "SECURITY_EVENT",
                                        "end assignments",
                                        g,
                                        etag(g),
                                        "remove-without-admin",
                                        "remove"))
                .isInstanceOf(ApiException.class);
        assertThat(service.authority(reader, project).relationship()).isEqualTo("ADMINISTRATOR");
        interventions.remove(
                administrator,
                project,
                readerId,
                true,
                "SECURITY_EVENT",
                "end assignments",
                g,
                etag(g),
                "remove-with-admin-key",
                "remove");
        assertThat(service.members(owner, project, 100, null).items())
                .extracting(ProjectMember::principalId)
                .doesNotContain(readerId);
        assertThat(legacyAssignmentEnd(assignment)).isEqualTo(now);
        member(project);
        assertThat(service.authority(reader, project).relationship()).isEqualTo("MEMBER");
        assertThatThrownBy(
                        () ->
                                interventions.remove(
                                        administrator,
                                        project,
                                        ownerId,
                                        true,
                                        "OWNER_UNAVAILABLE",
                                        "owner responsibility needs separate procedure",
                                        guard(project),
                                        etag(guard(project)),
                                        "cannot-remove-owner",
                                        "remove-owner"))
                .isInstanceOf(ApiException.class);
        assertThat(service.authority(owner, project).owner()).isTrue();
    }

    @Test
    void requiredOwnerNoticeFailureRollsBackInterventionAndSharedReceiptKey() {
        UUID project = project("Atomic intervention notice project", "PROJECT_PRIVATE");
        var g = guard(project);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_member_intervention() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_member_intervention BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW WHEN (NEW.kind='PROJECT_MEMBER_INVITATION_ISSUED') EXECUTE FUNCTION laslog.fixture_skip_member_intervention()")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    interventions.issue(
                                            administrator,
                                            project,
                                            readerId,
                                            "OWNER_REQUEST",
                                            "requested",
                                            g,
                                            etag(g),
                                            "rollback-intervention",
                                            "issue"))
                    .isInstanceOfSatisfying(
                            ApiException.class,
                            error ->
                                    assertThat(error.code())
                                            .isEqualTo(
                                                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));
            assertThat(ordinary.list(owner, project, 100, null).items()).isEmpty();
            assertThatThrownBy(() -> ordinary.status(administrator, null, "rollback-intervention"))
                    .isInstanceOfSatisfying(
                            ApiException.class,
                            error ->
                                    assertThat(error.code())
                                            .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_member_intervention ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_member_intervention()").update();
        }
        assertThat(
                        interventions
                                .issue(
                                        administrator,
                                        project,
                                        readerId,
                                        "OWNER_REQUEST",
                                        "requested",
                                        g,
                                        etag(g),
                                        "rollback-intervention",
                                        "retry")
                                .repeated())
                .isFalse();
    }

    @Test
    void silentlySkippedOrdinaryEndingRollsBackAdministratorAndMembershipRemoval() {
        UUID project = project("Atomic dependent ending project", "PROJECT_PRIVATE");
        member(project);
        UUID assignment = assignments(project);
        var g = guard(project);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_member_intervention_role() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_member_intervention_role BEFORE UPDATE ON laslog.project_role_assignments FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_member_intervention_role()")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    interventions.remove(
                                            administrator,
                                            project,
                                            readerId,
                                            true,
                                            "SECURITY_EVENT",
                                            "end assignments",
                                            g,
                                            etag(g),
                                            "rollback-role-ending",
                                            "remove"))
                    .isInstanceOfSatisfying(
                            ApiException.class,
                            error ->
                                    assertThat(error.code())
                                            .isEqualTo(
                                                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));
            assertThat(service.authority(reader, project).relationship())
                    .isEqualTo("ADMINISTRATOR");
            assertThat(legacyAssignmentEnd(assignment)).isNull();
            assertThatThrownBy(() -> ordinary.status(administrator, null, "rollback-role-ending"))
                    .isInstanceOfSatisfying(
                            ApiException.class,
                            error ->
                                    assertThat(error.code())
                                            .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_member_intervention_role ON laslog.project_role_assignments")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_member_intervention_role()").update();
        }
    }

    @Test
    void expiredAssignmentRemainsImmutableWhileMembershipEnds() {
        UUID project = project("Immutable expired assignment project", "PROJECT_PRIVATE");
        member(project);
        UUID assignment = assignments(project);
        jdbc.sql(
                        "UPDATE laslog.project_role_assignments SET created_at=:started,expires_at=:until WHERE assignment_id=:a")
                .param("started", now.minusSeconds(2).atOffset(ZoneOffset.UTC))
                .param("until", now.minusSeconds(1).atOffset(ZoneOffset.UTC))
                .param("a", assignment)
                .update();
        var g = guard(project);
        interventions.remove(
                administrator,
                project,
                readerId,
                true,
                "OWNER_REQUEST",
                "end membership",
                g,
                etag(g),
                "expired-row-immutable",
                "remove");
        assertThat(legacyAssignmentEnd(assignment)).isNull();
        assertThat(legacyAssignmentRevision(assignment)).isEqualTo("0");
    }

    @Test
    void requiredInterventionAuditFailureCannotCommitInvitationOrReceipt() {
        UUID project = project("Atomic intervention audit project", "PROJECT_PRIVATE");
        var g = guard(project);
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_member_intervention_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_member_intervention_audit BEFORE INSERT ON laslog.platform_audit_events FOR EACH ROW WHEN (NEW.action='PROJECT_MEMBER_INVITATION_ISSUED') EXECUTE FUNCTION laslog.fixture_skip_member_intervention_audit()")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    interventions.issue(
                                            administrator,
                                            project,
                                            readerId,
                                            "SECURITY_EVENT",
                                            "requested",
                                            g,
                                            etag(g),
                                            "rollback-intervention-audit",
                                            "issue"))
                    .isInstanceOfSatisfying(
                            ApiException.class,
                            error ->
                                    assertThat(error.code())
                                            .isEqualTo(
                                                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));
            assertThat(ordinary.list(owner, project, 100, null).items()).isEmpty();
            assertThatThrownBy(
                            () ->
                                    ordinary.status(
                                            administrator, null, "rollback-intervention-audit"))
                    .isInstanceOfSatisfying(
                            ApiException.class,
                            error ->
                                    assertThat(error.code())
                                            .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        } finally {
            jdbc.sql(
                            "DROP TRIGGER fixture_skip_member_intervention_audit ON laslog.platform_audit_events")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_member_intervention_audit()").update();
        }
        assertThat(
                        interventions
                                .issue(
                                        administrator,
                                        project,
                                        readerId,
                                        "SECURITY_EVENT",
                                        "requested",
                                        g,
                                        etag(g),
                                        "rollback-intervention-audit",
                                        "retry")
                                .repeated())
                .isFalse();
    }

    @Test
    void interventionRequiresExactCurrentGuardAndDoesNotRestoreArchivedOrSuspendedProjects() {
        UUID project = project("Read-only intervention project", "PROJECT_PRIVATE");
        var g = guard(project);
        jdbc.sql(
                        "UPDATE laslog.projects SET management_version=management_version+1 WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThatThrownBy(
                        () ->
                                interventions.issue(
                                        administrator,
                                        project,
                                        readerId,
                                        "OWNER_REQUEST",
                                        "requested",
                                        g,
                                        etag(g),
                                        "stale-intervention-key",
                                        "issue"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.PRECONDITION_FAILED));
        var current = guard(project);
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThatThrownBy(
                        () ->
                                interventions.issue(
                                        administrator,
                                        project,
                                        readerId,
                                        "OWNER_REQUEST",
                                        "requested",
                                        current,
                                        etag(current),
                                        "archived-intervention",
                                        "issue"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.PROJECT_READ_ONLY));
        jdbc.sql(
                        "UPDATE laslog.projects SET lifecycle='ACTIVE',suspension_imposed=true WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThatThrownBy(
                        () ->
                                interventions.issue(
                                        administrator,
                                        project,
                                        readerId,
                                        "OWNER_REQUEST",
                                        "requested",
                                        current,
                                        etag(current),
                                        "suspended-intervention",
                                        "issue"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.PROJECT_READ_ONLY));
        assertThat(ordinary.list(administrator, project, 100, null).items()).isEmpty();
    }

    @Test
    void ownerWithoutPlatformAdministrationCannotUseInterventionAndReasonContextAreRequired() {
        UUID project = project("Explicit intervention authority project", "PROJECT_PRIVATE");
        var g = guard(project);
        assertThatThrownBy(
                        () ->
                                interventions.issue(
                                        owner,
                                        project,
                                        readerId,
                                        "OWNER_REQUEST",
                                        "requested",
                                        g,
                                        etag(g),
                                        "owner-not-platform",
                                        "issue"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.ACCESS_DENIED));
        assertThatThrownBy(
                        () ->
                                interventions.issue(
                                        administrator,
                                        project,
                                        readerId,
                                        "ROUTINE",
                                        "requested",
                                        g,
                                        etag(g),
                                        "invalid-context-key",
                                        "issue"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(
                        () ->
                                interventions.issue(
                                        administrator,
                                        project,
                                        readerId,
                                        "OWNER_REQUEST",
                                        " ",
                                        g,
                                        etag(g),
                                        "missing-reason-key",
                                        "issue"))
                .isInstanceOf(ApiException.class);
    }

    void member(UUID project) {
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", readerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    UUID assignments(UUID project) {
        UUID role = UUID.randomUUID(), assignment = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_roles(role_id,project_id,name) VALUES(:r,:p,'Intervention fixture')")
                .param("r", role)
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_role_assignments(assignment_id,project_id,principal_id,role_id,created_at) VALUES(:a,:p,:u,:r,:at)")
                .param("a", assignment)
                .param("p", project)
                .param("u", readerId)
                .param("r", role)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at) VALUES(:a,:p,:u,:at)")
                .param("a", UUID.randomUUID())
                .param("p", project)
                .param("u", readerId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        return assignment;
    }
}
