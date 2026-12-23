package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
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
class ProjectRoleIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectMapper projects;
    @Autowired ProjectMembershipMapper memberships;
    @Autowired ProjectRoleMapper roles;
    ProjectRoleService service;
    ProjectRoleQueries roleQueries;
    ProjectQueryService query;
    TimeAuthority time;
    SessionTokenCustody sessions;
    MutableClock wall;
    Instant now;
    UUID project, ownerId, adminId, memberId;
    EntryActor owner, admin, member;
    final Set<UUID> unavailableSubjects = new HashSet<>();
    Consumer<UUID> onSsoQuery = subject -> {};

    @BeforeEach
    void setup() {
        wall = new MutableClock();
        time = new TimeAuthority(wall, () -> Duration.between(wall.origin, wall.current).toNanos());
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
        memberId = UUID.randomUUID();
        owner = actor(ownerId);
        admin = actor(adminId);
        member = actor(memberId);
        var access =
                new SsoAccessObservationService(
                        this::currentSsoState, observations, "https://auth.example", time, null);
        var cursor = new ProtectedCursor(keys, time);
        var roleAccess =
                new ProjectRoleAccess(
                        roles,
                        projects,
                        memberships,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        "https://auth.example");
        roleQueries = new ProjectRoleQueries(roles, roleAccess, cursor, "https://auth.example");
        service = new ProjectRoleService(roles, memberships, entry, facts, roleAccess, time);
        query =
                new ProjectQueryService(
                        projects,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        cursor,
                        "https://auth.example");

        project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,'Delegated role project','PROJECT_PRIVATE',:at,:at)")
                .param("p", project)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        for (UUID principal : List.of(ownerId, adminId, memberId))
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
    }

    @Test
    void ownerCanCreateOrdinaryWorkRoleButCannotInventFutureContentOrGovernanceGrant() {
        var first = create(true);
        assertThat(roleQueries.role(owner, project, first.targetId()).capabilities()).isEmpty();
        for (String key :
                List.of(
                        "project.member.manage",
                        "project.announcement.manage",
                        "server.rules.manage")) {
            var g = governance();
            assertThatThrownBy(
                            () ->
                                    service.createRole(
                                            owner,
                                            project,
                                            new ProjectRoleService.RoleCommand(
                                                    true,
                                                    g.managementVersion(),
                                                    g.ownerSetVersion(),
                                                    "Technical role",
                                                    true,
                                                    List.of(key)),
                                            etag(g.managementVersion()),
                                            UUID.randomUUID().toString(),
                                            "role-test"))
                    .isInstanceOf(ApiException.class)
                    .satisfies(
                            e ->
                                    assertThat(((ApiException) e).code())
                                            .isEqualTo(ApiErrorCode.INVALID_REQUEST));
        }
        var g = governance();
        var workRole =
                service.createRole(
                        owner,
                        project,
                        new ProjectRoleService.RoleCommand(
                                true,
                                g.managementVersion(),
                                g.ownerSetVersion(),
                                "Work editor",
                                true,
                                List.of("project.work.edit")),
                        etag(g.managementVersion()),
                        UUID.randomUUID().toString(),
                        "role-test");
        assertThat(roleQueries.role(owner, project, workRole.targetId()).capabilities())
                .containsExactly("project.work.edit");
    }

    @Test
    void delegatedAdministratorCanAssignMarkedRoleButNeverSelfPeerOrDefinition() {
        configureAndAppoint(null);
        UUID peer = UUID.randomUUID();
        actor(peer);
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", peer)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        var peerAppointment = assign(owner, peer, null, null, true, "appoint-delegated-peer");
        UUID role = create(true).targetId();
        var grant = assign(admin, memberId, role, now.plusSeconds(5), false, "delegate-grant");
        var row = roleQueries.assignment(owner, project, false, grant.targetId());
        assertThat(row.principalId()).isEqualTo(memberId);

        var beforeExtend = governance();
        var extension =
                new ProjectRoleService.AssignmentCommand(
                        true,
                        beforeExtend.managementVersion(),
                        beforeExtend.ownerSetVersion(),
                        memberId,
                        role,
                        now.plusSeconds(10));
        service.extend(
                admin,
                project,
                false,
                row.assignmentId(),
                extension,
                etag(row.revision()),
                "delegate-extend",
                "role-test");
        var extended = roleQueries.assignment(owner, project, false, row.assignmentId());
        assertThat(extended.expiresAt()).isEqualTo(now.plusSeconds(10));
        var beforeRevoke = governance();
        var revokeGuard =
                new ProjectRoleService.Guard(
                        true, beforeRevoke.managementVersion(), beforeRevoke.ownerSetVersion());
        service.revoke(
                admin,
                project,
                false,
                row.assignmentId(),
                revokeGuard,
                etag(extended.revision()),
                "delegate-revoke",
                "role-test");
        assertThat(roleQueries.assignment(owner, project, false, row.assignmentId()).endedAt())
                .isEqualTo(now);

        code(
                () -> assign(admin, adminId, role, null, false, "delegate-self"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> assign(admin, ownerId, role, null, false, "delegate-owner"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> assign(admin, peer, role, null, false, "delegate-peer"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> assign(admin, memberId, null, null, true, "delegate-appoint"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var g = governance();
        var guard = new ProjectRoleService.Guard(true, g.managementVersion(), g.ownerSetVersion());
        var definition =
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Escalation",
                        true,
                        List.of());
        code(
                () ->
                        service.createRole(
                                admin,
                                project,
                                definition,
                                etag(g.managementVersion()),
                                "delegate-define",
                                "role-test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        service.revoke(
                                admin,
                                project,
                                true,
                                peerAppointment.targetId(),
                                guard,
                                etag("0"),
                                "delegate-remove-peer",
                                "role-test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        UUID hidden = create(false).targetId();
        code(
                () -> assign(admin, memberId, hidden, null, false, "delegate-hidden"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void memberManagementDoesNotGrantOrdinaryRoleAssignment() {
        var g = governance();
        var configuration =
                new ProjectRoleService.AdministratorCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        List.of("project.member.manage"));
        service.configureAdministrator(
                owner,
                project,
                configuration,
                etag(g.managementVersion()),
                "configure-member-manager",
                "role-test");
        assign(owner, adminId, null, null, true, "appoint-member-manager");
        UUID marked = create(true).targetId();

        assertThat(query.authority(admin, project).memberManage()).isTrue();
        code(
                () -> assign(admin, memberId, marked, null, false, "member-manager-grant"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(roleQueries.assignments(owner, project, false, 20, null).items()).isEmpty();
    }

    @Test
    void expiryCannotBeExtendedOrRevivedAndReplacementHasNewIdentifier() {
        UUID role = create(true).targetId();
        var grant = assign(owner, memberId, role, now.plusSeconds(5), false, "expiry-first");
        var old = roleQueries.assignment(owner, project, false, grant.targetId());
        wall.current = now.plusSeconds(5);
        var g = governance();
        assertThatThrownBy(
                        () ->
                                service.extend(
                                        owner,
                                        project,
                                        false,
                                        old.assignmentId(),
                                        new ProjectRoleService.AssignmentCommand(
                                                true,
                                                g.managementVersion(),
                                                g.ownerSetVersion(),
                                                memberId,
                                                role,
                                                now.plusSeconds(50)),
                                        etag(old.revision()),
                                        "expired-extend",
                                        "role-test"))
                .isInstanceOf(ApiException.class);
        var replacement =
                assign(owner, memberId, role, now.plusSeconds(50), false, "expiry-replacement");
        assertThat(replacement.targetId()).isNotEqualTo(old.assignmentId());
        assertThat(roleQueries.assignment(owner, project, false, old.assignmentId()))
                .isEqualTo(old);
        assertThat(
                        roleQueries
                                .assignment(owner, project, false, replacement.targetId())
                                .expiresAt())
                .isEqualTo(now.plusSeconds(50));
    }

    @Test
    void administratorDeadlineImmediatelyEndsDelegatedAuthority() {
        configureAndAppoint(now.plusSeconds(5));
        UUID role = create(true).targetId();
        assertThat(roleQueries.roles(admin, project, 20, null).items())
                .extracting(ProjectRoleQueries.Role::roleId)
                .contains(role);
        wall.current = now.plusSeconds(5);
        assertThatThrownBy(() -> roleQueries.roles(admin, project, 20, null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> assign(admin, memberId, role, null, false, "after-admin-expiry"))
                .isInstanceOf(ApiException.class);
        var grant = assign(owner, memberId, role, null, false, "rewind-original");
        var original = roleQueries.assignment(owner, project, false, grant.targetId());
        wall.current = now.plusSeconds(4);
        var g = governance();
        service.revoke(
                owner,
                project,
                false,
                original.assignmentId(),
                new ProjectRoleService.Guard(true, g.managementVersion(), g.ownerSetVersion()),
                etag(original.revision()),
                "rewind-revoke",
                "role-test");
        var ended = roleQueries.assignment(owner, project, false, original.assignmentId());
        assertThat(ended.endedAt()).isEqualTo(wall.current).isBefore(original.createdAt());
        assertThat(assign(owner, memberId, role, null, false, "rewind-replacement").targetId())
                .isNotEqualTo(original.assignmentId());
        assertThat(roleQueries.assignment(owner, project, false, original.assignmentId()))
                .isEqualTo(ended);
    }

    @Test
    void delegationExpiringDuringTargetSsoLookupCannotAuthorizeTheGrant() {
        Instant deadline = now.plusSeconds(5);
        configureAndAppoint(deadline);
        UUID role = create(true).targetId();
        var g = governance();
        onSsoQuery =
                subject -> {
                    if (subject.equals(member.subject())) wall.current = deadline;
                };

        code(
                () -> assign(admin, memberId, role, null, false, "expires-during-target-lookup"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(roleQueries.assignments(owner, project, false, 20, null).items()).isEmpty();
        assertThat(governance()).isEqualTo(g);
    }

    @Test
    void roleGrantRechecksTargetMembershipAfterSsoLookupAndLeavesDeniedKeyUnused() {
        UUID role = create(true).targetId();
        var g = governance();
        String key = "membership-changes-during-target-lookup";
        onSsoQuery =
                subject -> {
                    if (subject.equals(member.subject())) {
                        jdbc.sql(
                                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                                .param("p", project)
                                .param("u", memberId)
                                .param("at", now.atOffset(ZoneOffset.UTC))
                                .update();
                    }
                };

        code(() -> assign(owner, memberId, role, null, false, key), ApiErrorCode.STATE_CONFLICT);
        assertThat(roleQueries.assignments(owner, project, false, 20, null).items()).isEmpty();
        assertThat(governance()).isEqualTo(g);

        onSsoQuery = subject -> {};
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=NULL WHERE project_id=:p AND principal_id=:u")
                .param("p", project)
                .param("u", memberId)
                .update();
        var success = assign(owner, memberId, role, null, false, key);
        assertThat(success.repeated()).isFalse();
        assertThat(roleQueries.assignment(owner, project, false, success.targetId()).principalId())
                .isEqualTo(memberId);
    }

    @Test
    void expiredAdministratorRegrantPreservesOldDetailAndUsesNewAuthority() {
        configureAndAppoint(now.plusSeconds(5));
        var old = roleQueries.assignments(owner, project, true, 20, null).items().getFirst();
        wall.current = now.plusSeconds(5);
        assertThatThrownBy(() -> roleQueries.roles(admin, project, 20, null))
                .isInstanceOf(ApiException.class);
        var replacement =
                assign(owner, adminId, null, now.plusSeconds(50), true, "admin-replacement");
        assertThat(replacement.targetId()).isNotEqualTo(old.assignmentId());
        assertThat(roleQueries.assignment(owner, project, true, old.assignmentId()))
                .usingRecursiveComparison()
                .isEqualTo(old);
        assertThat(roleQueries.roles(admin, project, 20, null).items()).isEmpty();
    }

    @Test
    void retiringRoleLeavesAlreadyExpiredAssignmentDetailUnchanged() {
        UUID role = create(true).targetId();
        var grant =
                assign(owner, memberId, role, now.plusSeconds(5), false, "retire-expired-grant");
        var old = roleQueries.assignment(owner, project, false, grant.targetId());
        wall.current = now.plusSeconds(5);
        var g = governance();
        var definition = roleQueries.role(owner, project, role);
        service.retireRole(
                owner,
                project,
                role,
                new ProjectRoleService.Guard(true, g.managementVersion(), g.ownerSetVersion()),
                etag(definition.revision()),
                "retire-expired-role",
                "role-test");
        assertThat(roleQueries.assignment(owner, project, false, old.assignmentId()))
                .isEqualTo(old);
    }

    @Test
    void missingAssignmentReturnsNotFoundBeforeTargetSsoOutage() {
        UUID role = create(true).targetId();
        unavailableSubjects.add(member.subject());
        var g = governance();
        var command =
                new ProjectRoleService.AssignmentCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        memberId,
                        role,
                        now.plusSeconds(50));
        code(
                () ->
                        service.extend(
                                owner,
                                project,
                                false,
                                UUID.randomUUID(),
                                command,
                                etag("0"),
                                "missing-child-outage",
                                "role-test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThatThrownBy(
                        () ->
                                service.assign(
                                        owner,
                                        project,
                                        false,
                                        command,
                                        etag(g.managementVersion()),
                                        "matching-target-outage",
                                        "role-test"))
                .isInstanceOf(SsoStateUnavailableException.class);
        assertThat(roleQueries.assignments(owner, project, false, 20, null).items()).isEmpty();
    }

    @Test
    void mismatchedAssignmentPrincipalReturnsNotFoundBeforeTargetSsoOutage() {
        UUID role = create(true).targetId();
        var grant = assign(owner, memberId, role, now.plusSeconds(5), false, "binding-original");
        unavailableSubjects.add(admin.subject());
        var g = governance();
        assertThatThrownBy(
                        () ->
                                service.extend(
                                        owner,
                                        project,
                                        false,
                                        grant.targetId(),
                                        new ProjectRoleService.AssignmentCommand(
                                                true,
                                                g.managementVersion(),
                                                g.ownerSetVersion(),
                                                adminId,
                                                role,
                                                now.plusSeconds(50)),
                                        etag("0"),
                                        "mismatch-child-outage",
                                        "role-test"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
    }

    @Test
    void roleOnlyDelegateCanPageAssignmentTargetsWithoutMemberRosterAuthority() {
        configureAndAppoint(null);
        UUID peer = UUID.randomUUID();
        actor(peer);
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", peer)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        assign(owner, peer, null, null, true, "picker-peer-admin");
        assertThat(query.authority(admin, project).memberManage()).isFalse();
        assertThatThrownBy(() -> query.members(admin, project, 20, null))
                .isInstanceOf(ApiException.class);
        assertThat(roleQueries.assignmentTargets(admin, project, 1, null, null).items())
                .extracting(ProjectRoleAssignmentTarget::principalId)
                .containsExactly(memberId);
        assertThat(roleQueries.assignmentTargets(admin, project, 1, null, null).nextCursor())
                .isNull();
        var first = roleQueries.assignmentTargets(owner, project, 1, null, null);
        assertThat(first.items()).hasSize(1);
        assertThat(first.nextCursor()).isNotNull();
        var second = roleQueries.assignmentTargets(owner, project, 1, first.nextCursor(), null);
        assertThat(second.items()).hasSize(1);
        assertThat(second.items().getFirst().principalId().toString())
                .isGreaterThan(first.items().getFirst().principalId().toString());
        assertThatThrownBy(() -> roleQueries.roles(owner, project, 1, first.nextCursor()))
                .isInstanceOf(ApiException.class);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:u")
                .param("u", memberId)
                .update();
        assertThat(roleQueries.assignmentTargets(admin, project, 20, null, null).items()).isEmpty();
    }

    @Test
    void assignmentTargetPickerRechecksCurrentDelegationAndMutableProject() {
        configureAndAppoint(now.plusSeconds(5));
        var first = roleQueries.assignmentTargets(owner, project, 1, null, null);
        wall.current = now.plusSeconds(5);
        assertThatThrownBy(() -> roleQueries.assignmentTargets(admin, project, 20, null, null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> roleQueries.assignmentTargets(member, project, 20, null, null))
                .isInstanceOf(ApiException.class);
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThatThrownBy(
                        () ->
                                roleQueries.assignmentTargets(
                                        owner, project, 1, first.nextCursor(), null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void purePlatformAdministratorReviewsRolesWithoutRoutineMutation() {
        UUID role = create(false).targetId();
        var ordinary = assign(owner, memberId, role, null, false, "review-role-assignment");
        configureAndAppoint(null);
        var administrator =
                roleQueries.assignments(owner, project, true, 20, null).items().getFirst();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:u,true,:at)")
                .param("u", adminId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                .param("at", now.atOffset(ZoneOffset.UTC))
                .param("p", project)
                .param("u", adminId)
                .update();
        assertThat(roleQueries.roles(admin, project, 20, null).items())
                .extracting(ProjectRoleQueries.Role::roleId)
                .contains(role);
        assertThat(roleQueries.role(admin, project, role).administratorAssignable()).isFalse();
        assertThat(roleQueries.administratorRole(admin, project).capabilities())
                .containsExactly("project.role_assignment.manage");
        assertThat(roleQueries.assignments(admin, project, false, 20, null).items())
                .extracting(ProjectRoleAssignmentRow::assignmentId)
                .contains(ordinary.targetId());
        assertThat(roleQueries.assignment(admin, project, true, administrator.assignmentId()))
                .usingRecursiveComparison()
                .isEqualTo(administrator);
        var g = governance();
        assertThatThrownBy(
                        () ->
                                service.createRole(
                                        admin,
                                        project,
                                        new ProjectRoleService.RoleCommand(
                                                true,
                                                g.managementVersion(),
                                                g.ownerSetVersion(),
                                                "Forbidden routine edit",
                                                false,
                                                List.of()),
                                        etag(g.managementVersion()),
                                        "platform-routine-role",
                                        "role-test"))
                .isInstanceOf(ApiException.class);
        jdbc.sql(
                        "UPDATE laslog.projects SET lifecycle='ARCHIVED',suspension_imposed=true WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThat(roleQueries.role(admin, project, role).roleId()).isEqualTo(role);
        assertThat(roleQueries.administratorRole(admin, project).capabilities())
                .containsExactly("project.role_assignment.manage");
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:u")
                .param("u", adminId)
                .update();
        assertThatThrownBy(() -> roleQueries.roles(admin, project, 20, null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void replayReturnsOriginalReceiptAfterRoleRetirementAndKeyNeverReexecutes() {
        UUID role = create(true).targetId();
        var g = governance();
        var command =
                new ProjectRoleService.AssignmentCommand(
                        true, g.managementVersion(), g.ownerSetVersion(), memberId, role, null);
        String expected = etag(g.managementVersion());
        var original =
                service.assign(
                        owner,
                        project,
                        false,
                        command,
                        expected,
                        "original-assignment",
                        "role-test");
        var current = roleQueries.role(owner, project, role);
        g = governance();
        service.retireRole(
                owner,
                project,
                role,
                new ProjectRoleService.Guard(true, g.managementVersion(), g.ownerSetVersion()),
                etag(current.revision()),
                "retire-original",
                "role-test");
        var replay =
                service.assign(
                        owner,
                        project,
                        false,
                        command,
                        expected,
                        "original-assignment",
                        "other-request");
        assertThat(replay)
                .isEqualTo(
                        new ProjectRoleService.Receipt(
                                original.operationId(),
                                original.projectId(),
                                original.action(),
                                original.targetId(),
                                original.outcome(),
                                original.acceptedAt(),
                                true,
                                "INTENT_RECORDED"));
        wall.current = now.plusSeconds(86400);
        assertThatThrownBy(
                        () ->
                                service.assign(
                                        owner,
                                        project,
                                        false,
                                        command,
                                        expected,
                                        "original-assignment",
                                        "role-test"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.IDEMPOTENCY_CONFLICT));
    }

    @Test
    void staleChildAndProjectGuardsCannotOverwriteCurrentGovernance() {
        UUID role = create(true).targetId();
        var stale = roleQueries.role(owner, project, role);
        var g = governance();
        var command =
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Edited",
                        false,
                        List.of());
        service.updateRole(
                owner,
                project,
                role,
                command,
                etag(stale.revision()),
                "role-first-edit",
                "role-test");
        g = governance();
        var latest =
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Stale overwrite",
                        true,
                        List.of());
        assertThatThrownBy(
                        () ->
                                service.updateRole(
                                        owner,
                                        project,
                                        role,
                                        latest,
                                        etag(stale.revision()),
                                        "role-stale-edit",
                                        "role-test"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        e ->
                                assertThat(((ApiException) e).code())
                                        .isEqualTo(ApiErrorCode.PRECONDITION_FAILED));
        assertThat(roleQueries.role(owner, project, role).name()).isEqualTo("Edited");
    }

    @Test
    void concurrentEditsFromSameInspectedVersionHaveExactlyOneWinner() throws Exception {
        UUID role = create(true).targetId();
        var original = roleQueries.role(owner, project, role);
        var g = governance();
        var command =
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Concurrent edit",
                        true,
                        List.of());
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    service.updateRole(
                                            owner,
                                            project,
                                            role,
                                            command,
                                            etag(original.revision()),
                                            "concurrent-first",
                                            "role-test");
                                    return true;
                                } catch (ApiException denied) {
                                    assertThat(denied.code())
                                            .isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                                    return false;
                                }
                            });
            var second =
                    executor.submit(
                            () -> {
                                start.await();
                                try {
                                    service.updateRole(
                                            owner,
                                            project,
                                            role,
                                            command,
                                            etag(original.revision()),
                                            "concurrent-second",
                                            "role-test");
                                    return true;
                                } catch (ApiException denied) {
                                    assertThat(denied.code())
                                            .isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
                                    return false;
                                }
                            });
            start.countDown();
            assertThat(
                            List.of(
                                    first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                                    second.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(roleQueries.role(owner, project, role).revision()).isEqualTo("1");
    }

    @Test
    void administratorConfigurationNeedsCurrentManagementEtagAndReplaysOriginalReceipt() {
        configureAndAppoint(null);
        var previous = roleQueries.administratorRole(owner, project);
        create(true);
        var g = governance();
        var configuration =
                new ProjectRoleService.AdministratorCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        List.of("project.member.manage"));
        String key = "change-administrator-capabilities";

        code(
                () ->
                        service.configureAdministrator(
                                owner,
                                project,
                                configuration,
                                etag(previous.revision()),
                                key,
                                "role-test"),
                ApiErrorCode.PRECONDITION_FAILED);
        assertThat(roleQueries.administratorRole(owner, project).capabilities())
                .containsExactly("project.role_assignment.manage");
        assertThat(governance()).isEqualTo(g);

        String expected = etag(g.managementVersion());
        var success =
                service.configureAdministrator(
                        owner, project, configuration, expected, key, "role-test");
        assertThat(success.repeated()).isFalse();
        assertThat(roleQueries.administratorRole(owner, project).capabilities())
                .containsExactly("project.member.manage");
        var committed = governance();
        assertThat(committed.managementVersion()).isNotEqualTo(g.managementVersion());
        assertThat(
                        service.configureAdministrator(
                                owner, project, configuration, expected, key, "retry"))
                .isEqualTo(
                        new ProjectRoleService.Receipt(
                                success.operationId(),
                                project,
                                "PROJECT_ADMINISTRATOR_CONFIGURED",
                                project,
                                "SUCCEEDED",
                                success.acceptedAt(),
                                true,
                                "INTENT_RECORDED"));
        assertThat(governance()).isEqualTo(committed);
    }

    @ParameterizedTest(name = "Required intent fails at commit: {0}")
    @ValueSource(booleans = {false, true})
    void requiredNotificationIntentFailureRollsBackRoleEvidenceAndOriginalKey(
            boolean failsAtCommit) {
        var g = governance();
        var command =
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Atomic role",
                        true,
                        List.of("project.work.edit"));
        String key = "intent-atomic-key";
        String expected = etag(g.managementVersion());
        String fault = "role_test_" + UUID.randomUUID().toString().replace("-", "");
        String outbox = "laslog.platform_notification_outbox";
        String body =
                failsAtCommit ? "RAISE EXCEPTION 'required role intent failure';" : "RETURN NULL;";
        String trigger =
                failsAtCommit
                        ? "CREATE CONSTRAINT TRIGGER "
                                + fault
                                + " AFTER INSERT ON "
                                + outbox
                                + " DEFERRABLE INITIALLY DEFERRED"
                        : "CREATE TRIGGER " + fault + " BEFORE INSERT ON " + outbox;
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + fault
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN "
                                + body
                                + " END $$")
                .update();
        try {
            jdbc.sql(
                            trigger
                                    + " FOR EACH ROW WHEN (NEW.kind='PROJECT_ROLE_CHANGED' AND NEW.recipient_id='"
                                    + ownerId
                                    + "'::uuid) EXECUTE FUNCTION laslog."
                                    + fault
                                    + "()")
                    .update();
            code(
                    () -> service.createRole(owner, project, command, expected, key, "role-test"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        } finally {
            jdbc.sql("DROP TRIGGER IF EXISTS " + fault + " ON " + outbox).update();
            jdbc.sql("DROP FUNCTION laslog." + fault + "()").update();
        }

        assertThat(roleQueries.roles(owner, project, 20, null).items()).isEmpty();
        assertThat(governance()).isEqualTo(g);
        assertRoleCreationEvidence(0);
        var success = service.createRole(owner, project, command, expected, key, "role-test");
        assertThat(success.repeated()).isFalse();
        var persisted = roleQueries.role(owner, project, success.targetId());
        assertThat(persisted.name()).isEqualTo("Atomic role");
        assertThat(persisted.capabilities()).containsExactly("project.work.edit");
        assertThat(service.createRole(owner, project, command, expected, key, "retry"))
                .isEqualTo(
                        new ProjectRoleService.Receipt(
                                success.operationId(),
                                project,
                                "PROJECT_ROLE_CREATED",
                                success.targetId(),
                                "SUCCEEDED",
                                success.acceptedAt(),
                                true,
                                "INTENT_RECORDED"));
        assertRoleCreationEvidence(1);
    }

    private void assertRoleCreationEvidence(long count) {
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE target_id=:p AND action='PROJECT_ROLE_CREATED'")
                                .param("p", project)
                                .query(Long.class)
                                .single())
                .isEqualTo(count);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.project_changes WHERE project_id=:p AND action='PROJECT_ROLE_CREATED'")
                                .param("p", project)
                                .query(Long.class)
                                .single())
                .isEqualTo(count);
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_notification_outbox WHERE recipient_id=:u AND kind='PROJECT_ROLE_CHANGED'")
                                .param("u", ownerId)
                                .query(Long.class)
                                .single())
                .isEqualTo(count);
    }

    @Test
    void archiveAndCurrentMembershipLossDenyGrantsWithoutConsumption() {
        UUID role = create(true).targetId();
        jdbc.sql(
                        "UPDATE laslog.projects SET lifecycle='ARCHIVED',management_version=management_version+1 WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThatThrownBy(() -> assign(owner, memberId, role, null, false, "archive-grant"))
                .isInstanceOf(ApiException.class);
        jdbc.sql(
                        "UPDATE laslog.projects SET lifecycle='ACTIVE',management_version=management_version+1 WHERE project_id=:p")
                .param("p", project)
                .update();
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                .param("at", now.atOffset(ZoneOffset.UTC))
                .param("p", project)
                .param("u", memberId)
                .update();
        assertThatThrownBy(
                        () -> assign(owner, memberId, role, null, false, "ended-membership-grant"))
                .isInstanceOf(ApiException.class);
        assertThat(roleQueries.assignments(owner, project, false, 20, null).items()).isEmpty();
    }

    ProjectRoleService.Receipt create(boolean marked) {
        var g = governance();
        return service.createRole(
                owner,
                project,
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Technical role",
                        marked,
                        List.of()),
                etag(g.managementVersion()),
                UUID.randomUUID().toString(),
                "role-test");
    }

    ProjectRoleService.Receipt assign(
            EntryActor actor,
            UUID principal,
            UUID role,
            Instant expires,
            boolean administrator,
            String key) {
        var g = governance();
        return service.assign(
                actor,
                project,
                administrator,
                new ProjectRoleService.AssignmentCommand(
                        true, g.managementVersion(), g.ownerSetVersion(), principal, role, expires),
                etag(g.managementVersion()),
                key,
                "role-test");
    }

    void configureAndAppoint(Instant expires) {
        var g = governance();
        var configured =
                service.configureAdministrator(
                        owner,
                        project,
                        new ProjectRoleService.AdministratorCommand(
                                true,
                                g.managementVersion(),
                                g.ownerSetVersion(),
                                List.of("project.role_assignment.manage")),
                        etag(g.managementVersion()),
                        "configure-admin",
                        "role-test");
        assertThat(configured.targetId()).isEqualTo(project);
        assertThat(configured.notificationStatus()).isEqualTo("INTENT_RECORDED");
        var appointed = assign(owner, adminId, null, expires, true, "appoint-admin");
        assertThat(roleQueries.assignment(owner, project, true, appointed.targetId()).principalId())
                .isEqualTo(adminId);
    }

    SsoAccessState currentSsoState(UUID subject) {
        if (unavailableSubjects.contains(subject)) throw new SsoStateUnavailableException();
        onSsoQuery.accept(subject);
        return new SsoAccessState(
                "project-role",
                SsoAccessState.Decision.ALLOWED,
                SsoAccessState.Reason.ACTIVE,
                1,
                now);
    }

    private static void code(Runnable command, ApiErrorCode expected) {
        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(command::run)
                .satisfies(failure -> assertThat(failure.code()).isEqualTo(expected));
    }

    ProjectQueryService.Governance governance() {
        return query.governance(owner, project);
    }

    static String etag(String revision) {
        return "\"v" + revision + "\"";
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

    private static final class MutableClock extends Clock {
        final Instant origin = Instant.parse("2026-11-05T00:00:00Z");
        Instant current = origin;

        @Override
        public Instant instant() {
            return current;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
