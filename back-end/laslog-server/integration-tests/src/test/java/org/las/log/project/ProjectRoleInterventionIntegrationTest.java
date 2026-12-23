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
class ProjectRoleInterventionIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectMapper projects;
    @Autowired ProjectMembershipMapper members;
    @Autowired ProjectRoleMapper roles;
    ProjectRoleInterventionService service;
    ProjectRoleQueries roleQueries;
    ProjectQueryService query;
    TimeAuthority time;
    SessionTokenCustody sessions;
    MutableClock wall;
    Instant now;
    UUID project, ownerId, adminId, targetId;
    EntryActor owner, admin, target;
    final Set<UUID> unavailable = new HashSet<>();
    final ProjectRoleInterventionService.Intervention intent =
            new ProjectRoleInterventionService.Intervention(
                    "OWNER_REQUEST", "Owner requested role repair");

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
        targetId = UUID.randomUUID();
        owner = actor(ownerId);
        admin = actor(adminId);
        target = actor(targetId);
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:u,true,:at)")
                .param("u", adminId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        var access =
                new SsoAccessObservationService(
                        subject -> {
                            if (unavailable.contains(subject))
                                throw new SsoStateUnavailableException();
                            return new SsoAccessState(
                                    "role-intervention",
                                    SsoAccessState.Decision.ALLOWED,
                                    SsoAccessState.Reason.ACTIVE,
                                    1,
                                    now);
                        },
                        observations,
                        "https://auth.example",
                        time,
                        null);
        var cursor = new ProtectedCursor(keys, time);
        service =
                new ProjectRoleInterventionService(
                        roles,
                        projects,
                        members,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        "https://auth.example");
        var roleAccess =
                new ProjectRoleAccess(
                        roles,
                        projects,
                        members,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        "https://auth.example");
        roleQueries = new ProjectRoleQueries(roles, roleAccess, cursor, "https://auth.example");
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
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,'Platform role repair project','PROJECT_PRIVATE',:at,:at)")
                .param("p", project)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        for (UUID principal : List.of(ownerId, targetId))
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
    void explicitInterventionCreatesUpdatesAndRetiresRoleWithoutOwnerImpersonation() {
        var created = create();
        UUID role = created.targetId();
        var row = roleQueries.role(owner, project, role);
        var g = governance();
        service.updateRole(
                admin,
                project,
                role,
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Repaired role",
                        false,
                        List.of()),
                intent,
                etag(row.revision()),
                "intervention-update",
                "request");
        assertThat(roleQueries.role(owner, project, role).name()).isEqualTo("Repaired role");
        row = roleQueries.role(owner, project, role);
        g = governance();
        service.retireRole(
                admin,
                project,
                role,
                guard(g),
                intent,
                etag(row.revision()),
                "intervention-retire",
                "request");
        assertThat(roleQueries.role(owner, project, role).retired()).isTrue();
        assertThat(query.authority(admin, project).relationship()).isEqualTo("PLATFORM_REVIEW");
        assertThat(created.notificationStatus()).isEqualTo("INTENT_RECORDED");
    }

    @Test
    void administratorConfigurationAndBothAssignmentFamiliesUseExactGuardsAndTargets() {
        configure();
        UUID role = create().targetId();
        for (boolean administrator : List.of(false, true)) {
            var granted =
                    assign(
                            administrator,
                            administrator ? null : role,
                            now.plusSeconds(10),
                            UUID.randomUUID().toString());
            var row = roleQueries.assignment(owner, project, administrator, granted.targetId());
            var g = governance();
            var body =
                    new ProjectRoleService.AssignmentCommand(
                            true,
                            g.managementVersion(),
                            g.ownerSetVersion(),
                            targetId,
                            row.roleId(),
                            now.plusSeconds(20));
            service.extend(
                    admin,
                    project,
                    administrator,
                    row.assignmentId(),
                    body,
                    intent,
                    etag(row.revision()),
                    UUID.randomUUID().toString(),
                    "request");
            row = roleQueries.assignment(owner, project, administrator, row.assignmentId());
            assertThat(row.expiresAt()).isEqualTo(now.plusSeconds(20));
            g = governance();
            service.revoke(
                    admin,
                    project,
                    administrator,
                    row.assignmentId(),
                    guard(g),
                    intent,
                    etag(row.revision()),
                    UUID.randomUUID().toString(),
                    "request");
            assertThat(
                            roleQueries
                                    .assignment(owner, project, administrator, row.assignmentId())
                                    .endedAt())
                    .isEqualTo(now);
        }
    }

    @Test
    void ordinaryOwnerCannotInvokePlatformInterventionAndContextIsMandatory() {
        var g = governance();
        var body =
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Unauthorized",
                        false,
                        List.of());
        code(
                () ->
                        service.createRole(
                                owner,
                                project,
                                body,
                                intent,
                                etag(g.managementVersion()),
                                "owner-not-platform",
                                "request"),
                ApiErrorCode.ACCESS_DENIED);
        code(
                () ->
                        service.createRole(
                                admin,
                                project,
                                body,
                                new ProjectRoleInterventionService.Intervention(
                                        "ROUTINE", "not intervention"),
                                etag(g.managementVersion()),
                                "invalid-context",
                                "request"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.createRole(
                                admin,
                                project,
                                body,
                                new ProjectRoleInterventionService.Intervention(
                                        "OWNER_REQUEST", " "),
                                etag(g.managementVersion()),
                                "missing-reason-key",
                                "request"),
                ApiErrorCode.INVALID_REQUEST);
    }

    @Test
    void
            ordinaryWorkGrantsAreAvailableButFutureContentAndGovernanceStayExcludedDuringIntervention() {
        var g = governance();
        var created =
                service.createRole(
                        admin,
                        project,
                        new ProjectRoleService.RoleCommand(
                                true,
                                g.managementVersion(),
                                g.ownerSetVersion(),
                                "Work editor",
                                true,
                                List.of("project.work.edit")),
                        intent,
                        etag(g.managementVersion()),
                        "work-role-intervention",
                        "request");
        assertThat(roleQueries.role(owner, project, created.targetId()).capabilities())
                .containsExactly("project.work.edit");
        g = governance();
        var current = g;
        code(
                () ->
                        service.createRole(
                                admin,
                                project,
                                new ProjectRoleService.RoleCommand(
                                        true,
                                        current.managementVersion(),
                                        current.ownerSetVersion(),
                                        "Future content",
                                        true,
                                        List.of("project.announcement.manage")),
                                intent,
                                etag(current.managementVersion()),
                                "content-unavailable",
                                "request"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.configureAdministrator(
                                admin,
                                project,
                                new ProjectRoleService.AdministratorCommand(
                                        true,
                                        current.managementVersion(),
                                        current.ownerSetVersion(),
                                        List.of("project.administrator.manage")),
                                intent,
                                etag(current.managementVersion()),
                                "governance-not-delegable",
                                "request"),
                ApiErrorCode.INVALID_REQUEST);
    }

    @Test
    void immutableForeignChildRefusalPrecedesTargetSsoOutage() {
        UUID role = create().targetId();
        unavailable.add(target.subject());
        var g = governance();
        code(
                () ->
                        service.extend(
                                admin,
                                project,
                                false,
                                UUID.randomUUID(),
                                new ProjectRoleService.AssignmentCommand(
                                        true,
                                        g.managementVersion(),
                                        g.ownerSetVersion(),
                                        targetId,
                                        role,
                                        now.plusSeconds(20)),
                                intent,
                                etag("0"),
                                "missing-child-before-sso",
                                "request"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void expiredRegrantDoesNotRewriteOriginalAndReplayIsBoundToInterventionReason() {
        UUID role = create().targetId();
        var g = governance();
        var command =
                new ProjectRoleService.AssignmentCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        targetId,
                        role,
                        now.plusSeconds(5));
        var original =
                service.assign(
                        admin,
                        project,
                        false,
                        command,
                        intent,
                        etag(g.managementVersion()),
                        "original-intervention",
                        "request");
        var old = roleQueries.assignment(owner, project, false, original.targetId());
        wall.current = now.plusSeconds(5);
        var replacement = assign(false, role, now.plusSeconds(20), "replacement-intervention");
        assertThat(replacement.targetId()).isNotEqualTo(old.assignmentId());
        assertThat(roleQueries.assignment(owner, project, false, old.assignmentId()))
                .isEqualTo(old);
        var repeated =
                service.assign(
                        admin,
                        project,
                        false,
                        command,
                        intent,
                        etag(g.managementVersion()),
                        "original-intervention",
                        "changed-request");
        assertThat(repeated.operationId()).isEqualTo(original.operationId());
        assertThat(repeated.repeated()).isTrue();
        code(
                () ->
                        service.assign(
                                admin,
                                project,
                                false,
                                command,
                                new ProjectRoleInterventionService.Intervention(
                                        "OWNER_REQUEST", "Different intervention"),
                                etag(g.managementVersion()),
                                "original-intervention",
                                "request"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void currentPlatformAuthorityLossAndReadOnlyStateRejectMutation() {
        UUID role = create().targetId();
        var g = governance();
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:u")
                .param("u", adminId)
                .update();
        code(
                () ->
                        service.retireRole(
                                admin,
                                project,
                                role,
                                guard(g),
                                intent,
                                etag("0"),
                                "platform-lost-role",
                                "request"),
                ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("UPDATE laslog.platform_administrators SET active=true WHERE principal_id=:u")
                .param("u", adminId)
                .update();
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:p")
                .param("p", project)
                .update();
        code(
                () ->
                        service.retireRole(
                                admin,
                                project,
                                role,
                                guard(g),
                                intent,
                                etag("0"),
                                "suspended-role",
                                "request"),
                ApiErrorCode.STATE_CONFLICT);
        assertThat(roleQueries.role(owner, project, role).retired()).isFalse();
    }

    @Test
    void requiredOwnerIntentFailureRollsBackMutationAndOriginalKey() {
        var g = governance();
        var body =
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Atomic intervention",
                        false,
                        List.of());
        String function = "role_intervention_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + function
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.kind='PROJECT_ROLE_CHANGED' AND NEW.recipient_id='"
                                + ownerId
                                + "'::uuid THEN RAISE EXCEPTION 'required owner notification'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + function
                                + " BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW EXECUTE FUNCTION laslog."
                                + function
                                + "()")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    service.createRole(
                                            admin,
                                            project,
                                            body,
                                            intent,
                                            etag(g.managementVersion()),
                                            "atomic-intervention-key",
                                            "request"))
                    .hasRootCauseInstanceOf(java.sql.SQLException.class)
                    .rootCause()
                    .hasMessageContaining("required owner notification");
        } finally {
            jdbc.sql("DROP TRIGGER " + function + " ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog." + function + "()").update();
        }
        assertThat(roleQueries.roles(owner, project, 20, null).items()).isEmpty();
        assertThat(governance().managementVersion()).isEqualTo(g.managementVersion());
        assertThat(
                        service.createRole(
                                        admin,
                                        project,
                                        body,
                                        intent,
                                        etag(g.managementVersion()),
                                        "atomic-intervention-key",
                                        "request")
                                .repeated())
                .isFalse();
    }

    ProjectRoleService.Receipt create() {
        var g = governance();
        return service.createRole(
                admin,
                project,
                new ProjectRoleService.RoleCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        "Technical role",
                        false,
                        List.of()),
                intent,
                etag(g.managementVersion()),
                UUID.randomUUID().toString(),
                "request");
    }

    void configure() {
        var g = governance();
        assertThat(
                        service.configureAdministrator(
                                        admin,
                                        project,
                                        new ProjectRoleService.AdministratorCommand(
                                                true,
                                                g.managementVersion(),
                                                g.ownerSetVersion(),
                                                List.of("project.role_assignment.manage")),
                                        intent,
                                        etag(g.managementVersion()),
                                        "configure-intervention",
                                        "request")
                                .targetId())
                .isEqualTo(project);
    }

    ProjectRoleService.Receipt assign(
            boolean administrator, UUID role, Instant expires, String key) {
        var g = governance();
        return service.assign(
                admin,
                project,
                administrator,
                new ProjectRoleService.AssignmentCommand(
                        true, g.managementVersion(), g.ownerSetVersion(), targetId, role, expires),
                intent,
                etag(g.managementVersion()),
                key,
                "request");
    }

    ProjectQueryService.Governance governance() {
        return query.governance(owner, project);
    }

    static ProjectRoleService.Guard guard(ProjectQueryService.Governance g) {
        return new ProjectRoleService.Guard(true, g.managementVersion(), g.ownerSetVersion());
    }

    static String etag(String version) {
        return "\"v" + version + "\"";
    }

    static void code(Runnable work, ApiErrorCode code) {
        assertThatThrownBy(work::run)
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo(code));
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
