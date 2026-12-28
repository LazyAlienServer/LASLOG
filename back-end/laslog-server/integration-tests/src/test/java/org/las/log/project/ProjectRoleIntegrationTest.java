package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.function.Consumer;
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
        service = new ProjectRoleService(roles, memberships, entry, roleAccess, time);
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
    void currentAppointmentAllowsDailyPolicyNotCoreAndExpiresExactly() {
        var original = assign(owner, adminId, now.plusSeconds(5), "appoint-original");
        var old = roleQueries.assignment(owner, project, original.targetId());
        var authority = query.authority(admin, project);
        assertThat(authority.memberManage()).isTrue();
        assertThat(authority.profileUpdate()).isTrue();
        assertThat(authority.dailyAudit()).isTrue();
        assertThat(authority.owner()).isFalse();
        code(
                () -> assign(admin, memberId, null, "cannot-appoint-peer"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> roleQueries.assignments(admin, project, 20, null),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        wall.current = now.plusSeconds(5);
        assertThat(query.authority(admin, project).profileUpdate()).isFalse();
        assertThatThrownBy(
                        () ->
                                service.extend(
                                        owner,
                                        project,
                                        original.targetId(),
                                        command(adminId, now.plusSeconds(20)),
                                        etag(old.revision()),
                                        "expired-extend",
                                        "role-test"))
                .isInstanceOf(ApiException.class);
        var replacement = assign(owner, adminId, now.plusSeconds(20), "appointment-replacement");
        assertThat(replacement.targetId()).isNotEqualTo(old.assignmentId());
        assertThat(roleQueries.assignment(owner, project, original.targetId())).isEqualTo(old);
        assertThat(query.authority(admin, project).profileUpdate()).isTrue();
    }

    @Test
    void appointmentRechecksTargetMembershipAfterSsoLookupWithoutUsingRejectedKey() {
        var before = governance();
        String key = "membership-changes-during-target-lookup";
        onSsoQuery =
                subject -> {
                    if (subject.equals(member.subject()))
                        jdbc.sql(
                                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                                .param("p", project)
                                .param("u", memberId)
                                .param("at", now.atOffset(ZoneOffset.UTC))
                                .update();
                };
        code(() -> assign(owner, memberId, null, key), ApiErrorCode.STATE_CONFLICT);
        assertThat(roleQueries.assignments(owner, project, 20, null).items()).isEmpty();
        assertThat(governance()).isEqualTo(before);
        onSsoQuery = subject -> {};
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=NULL WHERE project_id=:p AND principal_id=:u")
                .param("p", project)
                .param("u", memberId)
                .update();
        var success = assign(owner, memberId, null, key);
        assertThat(success.repeated()).isFalse();
        assertThat(roleQueries.assignment(owner, project, success.targetId()).principalId())
                .isEqualTo(memberId);
    }

    @Test
    void mismatchedOrMissingAppointmentIsDeniedBeforeTargetLookup() {
        var original = assign(owner, memberId, now.plusSeconds(5), "original-term");
        unavailableSubjects.add(admin.subject());
        var command = command(adminId, now.plusSeconds(20));
        code(
                () ->
                        service.extend(
                                owner,
                                project,
                                UUID.randomUUID(),
                                command,
                                etag("0"),
                                "missing-child",
                                "role-test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        service.extend(
                                owner,
                                project,
                                original.targetId(),
                                command,
                                etag("0"),
                                "unmatched-child",
                                "role-test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThatThrownBy(() -> assign(owner, adminId, null, "matching-unavailable-target"))
                .isInstanceOf(SsoStateUnavailableException.class);
    }

    @Test
    void confirmedRevocationWinsWithVersionsAndDoesNotReopenOnReplay() {
        var command = command(adminId, null);
        var match = etag(command.managementVersion());
        var original =
                service.assign(owner, project, command, match, "original-appointment", "role-test");
        var checked = governance();
        var guard =
                new ProjectRoleService.Guard(
                        true, checked.managementVersion(), checked.ownerSetVersion());
        code(
                () ->
                        service.revoke(
                                owner,
                                project,
                                original.targetId(),
                                guard,
                                etag("1"),
                                "revocation",
                                "role-test"),
                ApiErrorCode.PRECONDITION_FAILED);
        service.revoke(
                owner, project, original.targetId(), guard, etag("0"), "revocation", "role-test");
        assertThat(
                        service.assign(
                                        owner,
                                        project,
                                        command,
                                        match,
                                        "original-appointment",
                                        "role-test")
                                .operationId())
                .isEqualTo(original.operationId());
        assertThat(roleQueries.assignment(owner, project, original.targetId()).endedAt())
                .isNotNull();
        assertThat(query.authority(admin, project).memberManage()).isFalse();
        assertThat(query.authority(admin, project).dailyAudit()).isFalse();
    }

    private ProjectRoleService.AssignmentCommand command(UUID principal, Instant expires) {
        var g = governance();
        return new ProjectRoleService.AssignmentCommand(
                true, g.managementVersion(), g.ownerSetVersion(), principal, expires);
    }

    private ProjectRoleService.Receipt assign(
            EntryActor actor, UUID principal, Instant expires, String key) {
        var body = command(principal, expires);
        return service.assign(
                actor, project, body, etag(body.managementVersion()), key, "role-test");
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
