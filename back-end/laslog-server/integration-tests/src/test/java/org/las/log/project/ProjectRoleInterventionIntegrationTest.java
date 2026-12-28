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
    void platformInterventionAppointmentRequiresReasonAndKeepsExactOldTermAndReplay() {
        var g = governance();
        var body =
                new ProjectRoleService.AssignmentCommand(
                        true,
                        g.managementVersion(),
                        g.ownerSetVersion(),
                        targetId,
                        now.plusSeconds(5));
        var match = etag(g.managementVersion());
        code(
                () ->
                        service.assign(
                                owner,
                                project,
                                body,
                                intent,
                                match,
                                "ordinary-owner-intervention",
                                "request"),
                ApiErrorCode.ACCESS_DENIED);
        var original =
                service.assign(
                        admin, project, body, intent, match, "original-intervention", "request");
        var old = roleQueries.assignment(owner, project, original.targetId());
        wall.current = now.plusSeconds(5);
        var current = governance();
        var replacement =
                service.assign(
                        admin,
                        project,
                        new ProjectRoleService.AssignmentCommand(
                                true,
                                current.managementVersion(),
                                current.ownerSetVersion(),
                                targetId,
                                null),
                        intent,
                        etag(current.managementVersion()),
                        "replacement-intervention",
                        "request");
        assertThat(replacement.targetId()).isNotEqualTo(old.assignmentId());
        assertThat(roleQueries.assignment(owner, project, old.assignmentId())).isEqualTo(old);
        assertThat(
                        service.assign(
                                        admin,
                                        project,
                                        body,
                                        intent,
                                        match,
                                        "original-intervention",
                                        "replay")
                                .operationId())
                .isEqualTo(original.operationId());
        code(
                () ->
                        service.assign(
                                admin,
                                project,
                                body,
                                new ProjectRoleInterventionService.Intervention(
                                        "OWNER_REQUEST", "Different reason"),
                                match,
                                "original-intervention",
                                "request"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(
                        jdbc.sql("SELECT reason FROM laslog.project_changes WHERE target_id=:id")
                                .param("id", replacement.targetId())
                                .query(String.class)
                                .list())
                .isNotEmpty();
    }

    @Test
    void stalePlatformAuthorityCannotRevokeAppointment() {
        var g = governance();
        var term =
                service.assign(
                        admin,
                        project,
                        new ProjectRoleService.AssignmentCommand(
                                true, g.managementVersion(), g.ownerSetVersion(), targetId, null),
                        intent,
                        etag(g.managementVersion()),
                        "original-for-revoke",
                        "request");
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:u")
                .param("u", adminId)
                .update();
        code(
                () ->
                        service.revoke(
                                admin,
                                project,
                                term.targetId(),
                                guard(governance()),
                                intent,
                                etag("0"),
                                "lost-platform-revoke",
                                "request"),
                ApiErrorCode.ACCESS_DENIED);
        assertThat(roleQueries.assignment(owner, project, term.targetId()).endedAt()).isNull();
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
