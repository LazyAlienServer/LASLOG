package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/**
 * Public owning authority seam; SQL establishes actual PG resource/relationship preconditions only.
 */
@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
class ProjectAuthorityIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired ProjectMapper projects;
    @Autowired ProjectMembershipMapper members;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectVisibilityMapper visibility;
    ProjectAuthority authority;
    TransactionTemplate tx;
    MutableClock wall;
    TimeAuthority time;
    UUID project, owner, reader, admin;
    Instant at;

    @BeforeEach
    void setup() {
        wall = new MutableClock();
        time = new TimeAuthority(wall, () -> Duration.between(wall.origin, wall.current).toNanos());
        at = time.instant();
        tx = new TransactionTemplate(transactions);
        authority = new ProjectAuthority(projects, members, visibility, time);
        owner = principal(true);
        reader = principal(false);
        admin = principal(true);
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:u,true,:at)")
                .param("u", admin)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,visitor_admission,created_at,updated_at) VALUES(:p,'Current authority project','PROJECT_PRIVATE',true,:at,:at)")
                .param("p", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        join(owner);
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)")
                .param("p", project)
                .param("u", owner)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
    }

    UUID principal(boolean member) {
        UUID id = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(id, "https://auth.example", UUID.randomUUID(), false));
        entry.insertProfile(id, at, member);
        return id;
    }

    void join(UUID id) {
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", id)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
    }

    void grant() {
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,:until,'ACTIVE')")
                .param("a", UUID.randomUUID())
                .param("u", reader)
                .param("p", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", at.plusSeconds(10).atOffset(ZoneOffset.UTC))
                .update();
    }

    Facts current(UUID id) {
        return facts.target(id);
    }

    <T> T owning(Supplier<T> work) {
        return tx.execute(
                status -> {
                    entry.exclusiveGate();
                    return work.get();
                });
    }

    static void code(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode expected) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo(expected));
    }

    @Test
    void parentAudienceNeverConfersAVoteOrBypassesChildVisitorChecks() {
        var content = new ProjectContentAccess(projects, members, time);
        var parents = new ProjectVisitorResourceOwner(members, time);
        grant();
        owning(
                () -> {
                    var administrator = current(admin);
                    assertThat(content.audience(administrator, project))
                            .isEqualTo(ProjectContentAccess.Audience.MEMBER);
                    assertThat(content.activeParticipant(administrator, project)).isFalse();
                    assertThat(content.announcementManagement(administrator, project).direct())
                            .isFalse();
                    assertThat(content.activeParticipant(current(owner), project)).isTrue();
                    assertThat(content.announcementManagement(current(owner), project).direct())
                            .isTrue();
                    assertThat(content.audience(current(reader), project))
                            .isEqualTo(ProjectContentAccess.Audience.CHECK_VISITOR);
                    var before = parents.shareParent(project);
                    assertThat(before.scope().assignable()).isTrue();
                    assertThat(before.visitorAdmitted()).isTrue();
                    jdbc.sql(
                                    "UPDATE laslog.projects SET visitor_admission=false,management_version=management_version+1 WHERE project_id=:p")
                            .param("p", project)
                            .update();
                    var after = parents.shareParent(project);
                    assertThat(after.scope().revision()).isNotEqualTo(before.scope().revision());
                    assertThat(after.visitorAdmitted()).isFalse();
                    assertThat(content.audience(current(reader), project))
                            .isEqualTo(ProjectContentAccess.Audience.HIDDEN);
                    jdbc.sql(
                                    "UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:p")
                            .param("p", project)
                            .update();
                    assertThat(parents.shareParent(project).scope().assignable()).isFalse();
                    assertThat(content.activeParticipant(current(owner), project)).isFalse();
                    return null;
                });
    }

    @Test
    void childVisitorAudienceAppliesOnlyToGrantReliantReadsIncludingPromotedPrivateReader() {
        grant();
        owning(
                () -> {
                    assertThat(
                                    authority
                                            .requireRead(current(reader), project, true)
                                            .access()
                                            .readable())
                            .isTrue();
                    code(
                            () -> authority.requireRead(current(reader), project, false),
                            ApiErrorCode.RESOURCE_NOT_FOUND);
                    return null;
                });
        jdbc.sql("UPDATE laslog.platform_profiles SET member=true WHERE principal_id=:u")
                .param("u", reader)
                .update();
        owning(
                () -> {
                    code(
                            () -> authority.requireRead(current(reader), project, false),
                            ApiErrorCode.RESOURCE_NOT_FOUND);
                    assertThat(
                                    authority
                                            .requireRead(current(owner), project, false)
                                            .access()
                                            .owner())
                            .isTrue();
                    assertThat(
                                    authority
                                            .requireRead(current(admin), project, false)
                                            .access()
                                            .readable())
                            .isTrue();
                    return null;
                });
        jdbc.sql("UPDATE laslog.projects SET visibility='MEMBER_VISIBLE' WHERE project_id=:p")
                .param("p", project)
                .update();
        owning(
                () -> {
                    assertThat(
                                    authority
                                            .requireRead(current(reader), project, false)
                                            .access()
                                            .readable())
                            .isTrue();
                    return null;
                });
    }

    @Test
    void readProofRechecksOriginalExpiryAndCurrentProjectVersions() {
        grant();
        code(
                () ->
                        owning(
                                () -> {
                                    var f = current(reader);
                                    var proof = authority.requireRead(f, project, true);
                                    wall.current = at.plusSeconds(10);
                                    authority.recheckRead(f, proof);
                                    return null;
                                }),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        owning(
                () -> {
                    var f = current(owner);
                    var proof = authority.requireRead(f, project, false);
                    jdbc.sql(
                                    "UPDATE laslog.projects SET management_version=management_version+1 WHERE project_id=:p")
                            .param("p", project)
                            .update();
                    code(() -> authority.recheckRead(f, proof), ApiErrorCode.STATE_CONFLICT);
                    return null;
                });
    }

    @Test
    void caughtExpiredReadDenialStillCannotCommitPastOriginalProofDeadline() {
        grant();
        code(
                () ->
                        owning(
                                () -> {
                                    var f = current(reader);
                                    var proof = authority.requireRead(f, project, true);
                                    wall.current = at.plusSeconds(10);
                                    code(
                                            () -> authority.recheckRead(f, proof),
                                            ApiErrorCode.RESOURCE_NOT_FOUND);
                                    return null;
                                }),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    @Test
    void membershipEligibilityIsSeparateFromReadAndPlatformReview() {
        grant();
        owning(
                () -> {
                    authority.requireRead(current(reader), project, true);
                    code(
                            () -> authority.requireMember(current(reader), project),
                            ApiErrorCode.RESOURCE_NOT_FOUND);
                    code(
                            () -> authority.requireMember(current(admin), project),
                            ApiErrorCode.RESOURCE_NOT_FOUND);
                    return null;
                });
        join(reader);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=true WHERE principal_id=:u")
                .param("u", reader)
                .update();
        owning(
                () -> {
                    var f = current(reader);
                    var proof = authority.requireMember(f, project);
                    assertThat(proof.dailyManager()).isFalse();
                    assertThat(authority.requireMember(current(owner), project).dailyManager())
                            .isTrue();
                    authority.recheckMember(f, proof);
                    return null;
                });
        jdbc.sql("UPDATE laslog.projects SET lifecycle='ARCHIVED' WHERE project_id=:p")
                .param("p", project)
                .update();
        owning(
                () -> {
                    authority.requireRead(current(reader), project, true);
                    code(
                            () -> authority.requireMember(current(reader), project),
                            ApiErrorCode.PROJECT_READ_ONLY);
                    return null;
                });
    }

    @Test
    void actualCapabilitiesRejectFutureContentAndRequireExplicitPlatformIntervention() {
        owning(
                () -> {
                    var f = current(owner);
                    authority.requireCapability(f, project, "project.visibility.manage", null);
                    code(
                            () ->
                                    authority.requireCapability(
                                            f, project, "project.work.publish", null),
                            ApiErrorCode.INVALID_REQUEST);
                    code(
                            () ->
                                    authority.requireCapability(
                                            current(admin),
                                            project,
                                            "project.visibility.manage",
                                            null),
                            ApiErrorCode.RESOURCE_NOT_FOUND);
                    var reason =
                            new ProjectAuthority.InterventionContext("OWNER_REQUEST", "requested");
                    authority.requireCapability(
                            current(admin), project, "project.visibility.manage", reason);
                    code(
                            () ->
                                    authority.requireCapability(
                                            f, project, "project.visibility.manage", reason),
                            ApiErrorCode.ACCESS_DENIED);
                    return null;
                });
    }

    @Test
    void detachedCallsAndChangedFactsCannotReuseReadProof() {
        code(
                () -> authority.requireRead(current(owner), project, false),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var proof = owning(() -> authority.requireRead(current(owner), project, false));
        code(
                () -> authority.recheckRead(current(owner), proof),
                ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        owning(
                () -> {
                    jdbc.sql(
                                    "UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                            .param("u", owner)
                            .update();
                    assertThatThrownBy(() -> authority.recheckRead(current(owner), proof))
                            .isInstanceOf(ApiException.class);
                    return null;
                });
    }

    @Test
    void currentAdmissionAndSuspensionReductionsInvalidateCapturedReadWithoutVisitorMembership() {
        grant();
        owning(
                () -> {
                    var f = current(reader);
                    var proof = authority.requireRead(f, project, true);
                    jdbc.sql(
                                    "UPDATE laslog.projects SET visitor_admission=false,management_version=management_version+1 WHERE project_id=:p")
                            .param("p", project)
                            .update();
                    code(() -> authority.recheckRead(f, proof), ApiErrorCode.RESOURCE_NOT_FOUND);
                    return null;
                });
        jdbc.sql("UPDATE laslog.projects SET suspension_imposed=true WHERE project_id=:p")
                .param("p", project)
                .update();
        owning(
                () -> {
                    assertThat(
                                    authority
                                            .requireRead(current(owner), project, false)
                                            .access()
                                            .suspended())
                            .isTrue();
                    assertThat(
                                    authority
                                            .requireRead(current(admin), project, false)
                                            .access()
                                            .readable())
                            .isTrue();
                    code(
                            () -> authority.requireMember(current(owner), project),
                            ApiErrorCode.PROJECT_READ_ONLY);
                    return null;
                });
    }

    @Test
    void fixedDailyCapabilityUsesCurrentMembershipAndOriginalExpiry() {
        jdbc.sql("UPDATE laslog.platform_profiles SET member=true WHERE principal_id=:u")
                .param("u", reader)
                .update();
        join(reader);
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at,expires_at) VALUES(:a,:p,:u,:at,:until)")
                .param("a", UUID.randomUUID())
                .param("p", project)
                .param("u", reader)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", at.plusSeconds(10).atOffset(ZoneOffset.UTC))
                .update();
        code(
                () ->
                        owning(
                                () -> {
                                    var f = current(reader);
                                    assertThat(authority.requireMember(f, project).dailyManager())
                                            .isTrue();
                                    var proof =
                                            authority.requireCapability(
                                                    f, project, "project.member.manage", null);
                                    authority.recheckCapability(f, proof);
                                    wall.current = at.plusSeconds(10);
                                    assertThat(authority.requireMember(f, project).dailyManager())
                                            .isFalse();
                                    authority.recheckCapability(f, proof);
                                    return null;
                                }),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void capabilityRecheckRejectsChangedCurrentVersionAndInvalidInterventionContext() {
        owning(
                () -> {
                    var f = current(owner);
                    var proof =
                            authority.requireCapability(
                                    f, project, "project.visibility.manage", null);
                    jdbc.sql(
                                    "UPDATE laslog.projects SET management_version=management_version+1 WHERE project_id=:p")
                            .param("p", project)
                            .update();
                    code(() -> authority.recheckCapability(f, proof), ApiErrorCode.STATE_CONFLICT);
                    code(
                            () ->
                                    authority.requireCapability(
                                            current(admin),
                                            project,
                                            "project.visibility.manage",
                                            new ProjectAuthority.InterventionContext(
                                                    "OTHER", "reason")),
                            ApiErrorCode.INVALID_REQUEST);
                    return null;
                });
    }

    private static final class MutableClock extends Clock {
        final Instant origin = Instant.parse("2026-11-05T00:00:00Z");
        Instant current = origin;

        public Instant instant() {
            return current;
        }

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
