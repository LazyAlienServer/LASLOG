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

/**
 * Real PostgreSQL, public services; SQL establishes preconditions and required-write failures only.
 */
@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
class ProjectVisibilityIntegrationTest {
    static final String ISSUER = "https://auth.example";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectMembershipMapper members;
    @Autowired ProjectMapper projects;
    @Autowired ProjectVisibilityMapper settings;
    ProjectVisibilityService service;
    ProjectQueryService queries;
    SessionTokenCustody sessions;
    MutableClock wall;
    TimeAuthority time;
    Instant at;
    EntryActor owner, other, admin;
    UUID project;

    @BeforeEach
    void setup() {
        wall = new MutableClock();
        time = new TimeAuthority(wall, () -> Duration.between(wall.origin, wall.current).toNanos());
        at = time.instant();
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions = new SessionTokenCustody(custody, keys.cipher(), transactions, time);
        sessions.start();
        owner = actor();
        other = actor();
        admin = actor();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:u,true,:at)")
                .param("u", id(admin))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        var access =
                new SsoAccessObservationService(
                        s ->
                                new SsoAccessState(
                                        "visibility-test",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        time.instant()),
                        observations,
                        ISSUER,
                        time,
                        null);
        service =
                new ProjectVisibilityService(
                        settings,
                        members,
                        projects,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        transactions,
                        ISSUER);
        queries =
                new ProjectQueryService(
                        projects,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        ISSUER);
        project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,'Visibility governance project','PROJECT_PRIVATE',:at,:at)")
                .param("p", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", id(owner))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)")
                .param("p", project)
                .param("u", id(owner))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
    }

    EntryActor actor() {
        UUID principal = UUID.randomUUID(), subject = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(principal, ISSUER, subject, false));
        entry.insertProfile(principal, at, true);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        var login =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        ISSUER,
                        subject,
                        "sid-" + subject,
                        at.plusSeconds(86400),
                        at.plusSeconds(172800),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", at, at.plusSeconds(86400)),
                                null,
                                Set.of()));
        return new EntryActor(ISSUER, subject, login);
    }

    UUID id(EntryActor actor) {
        return entry.findPrincipal(ISSUER, actor.subject()).id();
    }

    ProjectVisibilityService.Guard guard() {
        var g = queries.governance(owner, project);
        return new ProjectVisibilityService.Guard(
                Long.parseLong(g.managementVersion()), Long.parseLong(g.ownerSetVersion()), true);
    }

    String match(ProjectVisibilityService.Guard g) {
        return new ResourceVersion(g.managementVersion()).etag();
    }

    static String key() {
        return UUID.randomUUID().toString();
    }

    static void code(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode expected) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo(expected));
    }

    @Test
    void ownerOnlyExpansionNeedsImpactAndCurrentActorIsRechecked() {
        var g = guard();
        code(
                () ->
                        service.visibility(
                                owner,
                                project,
                                "MEMBER_VISIBLE",
                                false,
                                g,
                                match(g),
                                key(),
                                "test"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.visibility(
                                admin, project, "MEMBER_VISIBLE", true, g, match(g), key(), "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var receipt =
                service.visibility(
                        owner, project, "MEMBER_VISIBLE", true, g, match(g), key(), "test");
        assertThat(receipt.notificationStatus()).isEqualTo("INTENT_RECORDED");
        assertThat(queries.authority(other, project).readable()).isTrue();
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", id(owner))
                .update();
        code(
                () ->
                        service.visibility(
                                owner,
                                project,
                                "PROJECT_PRIVATE",
                                false,
                                new ProjectVisibilityService.Guard(1, 0, true),
                                "\"v1\"",
                                key(),
                                "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void admissionAndExactVisitorGrantStayIndependentAcrossOffOn() {
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", id(other))
                .update();
        var g = guard();
        service.admission(owner, project, true, true, g, match(g), key(), "test");
        code(() -> queries.authority(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,expires_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,:until,'ACTIVE')")
                .param("a", UUID.randomUUID())
                .param("u", id(other))
                .param("p", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", at.plusSeconds(20).atOffset(ZoneOffset.UTC))
                .update();
        assertThat(queries.authority(other, project).relationship()).isEqualTo("READER");
        g = guard();
        var off = g;
        service.admission(owner, project, false, true, off, match(off), key(), "test");
        code(() -> queries.authority(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        g = guard();
        service.admission(owner, project, true, true, g, match(g), key(), "test");
        wall.current = at.plusSeconds(20);
        code(() -> queries.authority(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void archiveRestoreAndSuspensionPreserveIndependentPredecessor() {
        var g = guard();
        service.archive(owner, project, g, match(g), key(), "test");
        assertThat(queries.governance(owner, project).lifecycle()).isEqualTo("ARCHIVED");
        g = guard();
        service.suspension(
                admin,
                project,
                true,
                at.plusSeconds(10),
                "SECURITY_EVENT",
                "review",
                g,
                match(g),
                key(),
                "test");
        assertThat(queries.governance(admin, project).visibility()).isEqualTo("PROJECT_PRIVATE");
        assertThat(queries.authority(owner, project).mutable()).isFalse();
        var frozen = guard();
        code(
                () -> service.restore(owner, project, frozen, match(frozen), key(), "test"),
                ApiErrorCode.PROJECT_READ_ONLY);
        wall.current = at.plusSeconds(10);
        assertThat(service.suspension(admin, project).imposed()).isTrue();
        assertThat(queries.governance(owner, project).lifecycle()).isEqualTo("ARCHIVED");
        g = guard();
        service.suspension(
                admin,
                project,
                false,
                null,
                "OWNER_REQUEST",
                "resolved",
                g,
                match(g),
                key(),
                "test");
        assertThat(queries.governance(owner, project).lifecycle()).isEqualTo("ARCHIVED");
        g = guard();
        service.restore(owner, project, g, match(g), key(), "test");
        assertThat(queries.governance(owner, project).lifecycle()).isEqualTo("ACTIVE");
        var active = guard();
        code(
                () -> service.restore(owner, project, active, match(active), key(), "test"),
                ApiErrorCode.STATE_CONFLICT);
        jdbc.sql("UPDATE laslog.projects SET deletion_executing=true WHERE project_id=:p")
                .param("p", project)
                .update();
        code(
                () -> service.archive(owner, project, active, match(active), key(), "test"),
                ApiErrorCode.PROJECT_READ_ONLY);
    }

    @Test
    void restrictionExpiresWithoutChangingStableRevisionOrExistingAuthority() {
        assertThat(service.creation(owner).creationSuspended()).isFalse();
        var initial = service.restriction(admin, id(owner));
        service.restriction(
                admin,
                id(owner),
                true,
                at.plusSeconds(10),
                "abuse",
                initial.revision(),
                "\"v0\"",
                true,
                key(),
                "test");
        assertThat(service.creation(owner).creationSuspended()).isTrue();
        assertThat(queries.authority(owner, project).owner()).isTrue();
        wall.current = at.plusSeconds(10);
        assertThat(service.creation(owner).creationSuspended()).isFalse();
        assertThat(service.restriction(admin, id(owner)).revision()).isEqualTo("1");
        assertThat(service.restriction(admin, id(owner)).imposed()).isTrue();
        code(
                () ->
                        service.restriction(
                                admin, id(owner), true, null, " ", "1", "\"v1\"", true, key(),
                                "test"),
                ApiErrorCode.INVALID_REQUEST);
    }

    @Test
    void suspensionRequiresReasonAndPlatformAuthorityWhileReadNeedsNoIntervention() {
        assertThat(queries.governance(admin, project).visibility()).isEqualTo("PROJECT_PRIVATE");
        var g = guard();
        code(
                () ->
                        service.suspension(
                                admin,
                                project,
                                true,
                                null,
                                "SECURITY_EVENT",
                                " ",
                                g,
                                match(g),
                                key(),
                                "test"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.suspension(
                                owner,
                                project,
                                true,
                                null,
                                "SECURITY_EVENT",
                                "review",
                                g,
                                match(g),
                                key(),
                                "test"),
                ApiErrorCode.ACCESS_DENIED);
        assertThat(queries.governance(owner, project).suspension().imposed()).isFalse();
    }

    @Test
    void creationRestrictionAuditFailureRollsBackEligibilityAndReason() {
        jdbc.sql(
                        "CREATE FUNCTION laslog.creation_test_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action='PROJECT_CREATION_RESTRICTED' THEN RAISE EXCEPTION 'fixture'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER creation_test_failure BEFORE INSERT ON laslog.platform_audit_events FOR EACH ROW EXECUTE FUNCTION laslog.creation_test_fail()")
                .update();
        String key = key();
        try {
            assertThatThrownBy(
                            () ->
                                    service.restriction(
                                            admin, id(owner), true, null, "reason", "0", "\"v0\"",
                                            true, key, "test"))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(service.creation(owner).creationSuspended()).isFalse();
            assertThat(service.restriction(admin, id(owner)).revision()).isEqualTo("0");
        } finally {
            jdbc.sql("DROP TRIGGER creation_test_failure ON laslog.platform_audit_events").update();
            jdbc.sql("DROP FUNCTION laslog.creation_test_fail()").update();
        }
        var receipt =
                service.restriction(
                        admin, id(owner), true, null, "reason", "0", "\"v0\"", true, key, "retry");
        assertThat(receipt.projectId()).isNull();
        assertThat(service.creation(owner).creationSuspended()).isTrue();
    }

    @Test
    void strongSettingVersionAndPermanentOriginalKeyPreventSecondAction() {
        var g = guard();
        code(
                () ->
                        service.visibility(
                                owner, project, "MEMBER_VISIBLE", true, g, null, key(), "test"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        code(
                () ->
                        service.visibility(
                                owner,
                                project,
                                "MEMBER_VISIBLE",
                                true,
                                g,
                                "\"v999\"",
                                key(),
                                "test"),
                ApiErrorCode.PRECONDITION_FAILED);
        String key = key();
        var receipt =
                service.visibility(
                        owner, project, "MEMBER_VISIBLE", true, g, match(g), key, "test");
        code(
                () ->
                        service.visibility(
                                owner,
                                project,
                                "PROJECT_PRIVATE",
                                false,
                                g,
                                match(g),
                                key,
                                "conflict"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(
                        service.visibility(
                                        owner,
                                        project,
                                        "MEMBER_VISIBLE",
                                        true,
                                        g,
                                        match(g),
                                        key,
                                        "retry")
                                .operationId())
                .isEqualTo(receipt.operationId());
        var current = guard();
        code(
                () ->
                        service.admission(
                                owner,
                                project,
                                true,
                                false,
                                current,
                                match(current),
                                key(),
                                "test"),
                ApiErrorCode.INVALID_REQUEST);
    }

    @Test
    void originalRestrictionReceiptReplaysAfterExpiryWithoutExtendingIt() {
        String key = key();
        var receipt =
                service.restriction(
                        admin,
                        id(owner),
                        true,
                        at.plusSeconds(10),
                        "reason",
                        "0",
                        "\"v0\"",
                        true,
                        key,
                        "test");
        wall.current = at.plusSeconds(10);
        var repeated =
                service.restriction(
                        admin,
                        id(owner),
                        true,
                        at.plusSeconds(10),
                        "reason",
                        "0",
                        "\"v0\"",
                        true,
                        key,
                        "retry");
        assertThat(repeated.operationId()).isEqualTo(receipt.operationId());
        assertThat(repeated.repeated()).isTrue();
        assertThat(service.creation(owner).creationSuspended()).isFalse();
    }

    @Test
    void requiredNotificationFailureRollsBackSettingAndOriginalKeyCanExplicitlyRetry() {
        jdbc.sql(
                        "CREATE FUNCTION laslog.visibility_test_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.kind='PROJECT_VISIBILITY_CHANGED' THEN RAISE EXCEPTION 'fixture'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER visibility_test_failure BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW EXECUTE FUNCTION laslog.visibility_test_fail()")
                .update();
        var g = guard();
        String key = key();
        try {
            code(
                    () ->
                            service.visibility(
                                    owner,
                                    project,
                                    "MEMBER_VISIBLE",
                                    true,
                                    g,
                                    match(g),
                                    key,
                                    "test"),
                    ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            assertThat(service.visibility(owner, project).visibility())
                    .isEqualTo("PROJECT_PRIVATE");
        } finally {
            jdbc.sql("DROP TRIGGER visibility_test_failure ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.visibility_test_fail()").update();
        }
        var receipt =
                service.visibility(
                        owner, project, "MEMBER_VISIBLE", true, g, match(g), key, "test");
        assertThat(
                        service.visibility(
                                        owner,
                                        project,
                                        "MEMBER_VISIBLE",
                                        true,
                                        g,
                                        match(g),
                                        key,
                                        "retry")
                                .operationId())
                .isEqualTo(receipt.operationId());
    }

    @Test
    void visitorEligibilityAndPlatformRestrictionAuthorityNeverGrantExistingProjectPowers() {
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:u")
                .param("u", id(other))
                .update();
        assertThat(service.creation(other).member()).isFalse();
        assertThat(service.creation(other).creationSuspended()).isFalse();
        code(() -> service.restriction(owner, id(other)), ApiErrorCode.ACCESS_DENIED);
        code(
                () ->
                        service.restriction(
                                owner, id(other), true, null, "reason", "0", "\"v0\"", true, key(),
                                "test"),
                ApiErrorCode.ACCESS_DENIED);
        service.restriction(
                admin, id(other), true, null, "reason", "0", "\"v0\"", true, key(), "test");
        assertThat(service.creation(other).creationSuspended()).isTrue();
        service.restriction(
                admin, id(other), false, null, "resolved", "1", "\"v1\"", true, key(), "test");
        assertThat(service.creation(other).creationSuspended()).isFalse();
        assertThat(service.creation(other).member()).isFalse();
        assertThat(queries.authority(owner, project).owner()).isTrue();
        code(() -> queries.authority(other, project), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void platformReviewReadsNeedNoInterventionButOwnerCommandsNeverImpersonate() {
        assertThat(service.visibility(admin, project).visibility()).isEqualTo("PROJECT_PRIVATE");
        assertThat(service.admission(admin, project).enabled()).isFalse();
        var g = guard();
        code(
                () ->
                        service.visibility(
                                admin, project, "MEMBER_VISIBLE", true, g, match(g), key(), "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> service.archive(admin, project, g, match(g), key(), "test"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        service.interveneVisibility(
                                owner,
                                project,
                                "MEMBER_VISIBLE",
                                true,
                                "OWNER_REQUEST",
                                "requested",
                                g,
                                match(g),
                                key(),
                                "test"),
                ApiErrorCode.ACCESS_DENIED);
        code(
                () ->
                        service.interveneVisibility(
                                admin,
                                project,
                                "MEMBER_VISIBLE",
                                true,
                                "OWNER_REQUEST",
                                " ",
                                g,
                                match(g),
                                key(),
                                "test"),
                ApiErrorCode.INVALID_REQUEST);
        code(
                () ->
                        service.interveneVisibility(
                                admin,
                                project,
                                "MEMBER_VISIBLE",
                                false,
                                "OWNER_REQUEST",
                                "requested",
                                g,
                                match(g),
                                key(),
                                "test"),
                ApiErrorCode.INVALID_REQUEST);
        assertThat(service.visibility(owner, project).visibility()).isEqualTo("PROJECT_PRIVATE");
    }

    @Test
    void explicitPlatformInterventionsChangeActualSettingsAndLifecycleWithoutOwnerImpersonation() {
        var g = guard();
        String key = key();
        var visible =
                service.interveneVisibility(
                        admin,
                        project,
                        "MEMBER_VISIBLE",
                        true,
                        "OWNER_REQUEST",
                        "requested",
                        g,
                        match(g),
                        key,
                        "test");
        assertThat(visible.action()).isEqualTo("PROJECT_VISIBILITY_CHANGED");
        assertThat(queries.authority(other, project).readable()).isTrue();
        assertThat(
                        service.interveneVisibility(
                                        admin,
                                        project,
                                        "MEMBER_VISIBLE",
                                        true,
                                        "OWNER_REQUEST",
                                        "requested",
                                        g,
                                        match(g),
                                        key,
                                        "retry")
                                .operationId())
                .isEqualTo(visible.operationId());
        g = guard();
        service.interveneAdmission(
                admin,
                project,
                true,
                true,
                "SECURITY_EVENT",
                "reviewed",
                g,
                match(g),
                key(),
                "test");
        assertThat(service.admission(admin, project).enabled()).isTrue();
        g = guard();
        service.interveneArchive(
                admin, project, "OWNER_UNAVAILABLE", "preserve", g, match(g), key(), "test");
        assertThat(queries.governance(owner, project).lifecycle()).isEqualTo("ARCHIVED");
        g = guard();
        service.interveneRestore(
                admin, project, "OWNER_REQUEST", "resume", g, match(g), key(), "test");
        assertThat(queries.governance(owner, project).lifecycle()).isEqualTo("ACTIVE");
        var active = guard();
        code(
                () ->
                        service.interveneRestore(
                                admin,
                                project,
                                "OWNER_REQUEST",
                                "resume",
                                active,
                                match(active),
                                key(),
                                "test"),
                ApiErrorCode.STATE_CONFLICT);
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:u")
                .param("u", id(admin))
                .update();
        code(
                () ->
                        service.interveneArchive(
                                admin,
                                project,
                                "OWNER_REQUEST",
                                "requested",
                                active,
                                match(active),
                                key(),
                                "test"),
                ApiErrorCode.ACCESS_DENIED);
    }

    @Test
    void explicitInterventionsDoNotBypassSuspensionOrIrreversibleDeletion() {
        var g = guard();
        service.suspension(
                admin, project, true, null, "SECURITY_EVENT", "review", g, match(g), key(), "test");
        assertThat(service.visibility(admin, project).visibility()).isEqualTo("PROJECT_PRIVATE");
        var frozen = guard();
        code(
                () ->
                        service.interveneVisibility(
                                admin,
                                project,
                                "MEMBER_VISIBLE",
                                true,
                                "OWNER_REQUEST",
                                "requested",
                                frozen,
                                match(frozen),
                                key(),
                                "test"),
                ApiErrorCode.PROJECT_READ_ONLY);
        code(
                () ->
                        service.interveneArchive(
                                admin,
                                project,
                                "OWNER_REQUEST",
                                "requested",
                                frozen,
                                match(frozen),
                                key(),
                                "test"),
                ApiErrorCode.PROJECT_READ_ONLY);
        service.suspension(
                admin,
                project,
                false,
                null,
                "SECURITY_EVENT",
                "resolved",
                frozen,
                match(frozen),
                key(),
                "test");
        jdbc.sql("UPDATE laslog.projects SET deletion_executing=true WHERE project_id=:p")
                .param("p", project)
                .update();
        var claimed = guard();
        code(
                () ->
                        service.interveneAdmission(
                                admin,
                                project,
                                true,
                                true,
                                "OWNER_REQUEST",
                                "requested",
                                claimed,
                                match(claimed),
                                key(),
                                "test"),
                ApiErrorCode.PROJECT_READ_ONLY);
    }

    @Test
    void interventionRequiredOwnerNoticeFailureRollsBackChangeAndOriginalKey() {
        jdbc.sql(
                        "CREATE FUNCTION laslog.intervention_test_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.kind='PROJECT_VISITOR_ADMISSION_CHANGED' THEN RAISE EXCEPTION 'fixture'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER intervention_test_failure BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW EXECUTE FUNCTION laslog.intervention_test_fail()")
                .update();
        var g = guard();
        String key = key();
        try {
            assertThatThrownBy(
                            () ->
                                    service.interveneAdmission(
                                            admin,
                                            project,
                                            true,
                                            true,
                                            "OWNER_REQUEST",
                                            "requested",
                                            g,
                                            match(g),
                                            key,
                                            "test"))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(service.admission(admin, project).enabled()).isFalse();
        } finally {
            jdbc.sql(
                            "DROP TRIGGER intervention_test_failure ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.intervention_test_fail()").update();
        }
        assertThat(
                        service.interveneAdmission(
                                        admin,
                                        project,
                                        true,
                                        true,
                                        "OWNER_REQUEST",
                                        "requested",
                                        g,
                                        match(g),
                                        key,
                                        "retry")
                                .outcome())
                .isEqualTo("SUCCEEDED");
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
