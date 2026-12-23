package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.*;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.*;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.server.*;
import org.las.log.server.infrastructure.*;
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
class ProjectAccountLifecycleIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    static final String ISSUER = "https://auth.example";
    @Autowired JdbcClient jdbc;
    @Autowired org.las.log.gateway.execution.GameExecutionQuery executions;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired PasswordEvidenceMapper evidence;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectMapper projects;
    @Autowired ProjectAccountLifecycleMapper lifecycleMapper;
    @Autowired GovernanceMapper governance;
    @Autowired ServerMapper servers;
    @Autowired WhitelistApplicationMapper applications;
    @Autowired WhitelistReviewMapper entitlements;
    @Autowired EntitlementGovernanceMapper extensions;
    TimeAuthority time;
    Instant now;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody passwords;
    ProjectQueryService reads;
    ProjectAccountLifecycle lifecycle;
    PlatformAdministratorService platform;
    EntryActor admin, departing, remaining;
    UUID departingId, remainingId;

    @BeforeEach
    void setup() {
        jdbc.sql("TRUNCATE laslog.platform_principals CASCADE").update();
        time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);
        now = time.instant().truncatedTo(ChronoUnit.MICROS);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions = new SessionTokenCustody(custody, keys.cipher(), transactions, time);
        sessions.start();
        passwords = new PasswordEvidenceCustody(sessions, evidence, time);
        admin = actor();
        departing = actor();
        remaining = actor();
        departingId = id(departing);
        remainingId = id(remaining);
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,:at)")
                .param("id", id(admin))
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        // Other installed domains remain real production participants; the fixture has no
        // responsibilities in them.
        var access =
                new SsoAccessObservationService(
                        subject ->
                                new SsoAccessState(
                                        "project-lifecycle",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        now),
                        observations,
                        ISSUER,
                        time,
                        null);
        reads =
                new ProjectQueryService(
                        projects,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        ISSUER);
        lifecycle = new ProjectAccountLifecycle(lifecycleMapper, transactions);
        Clock clock = Clock.systemUTC();
        var applicationLifecycle =
                new WhitelistApplicationLifecycle(
                        applications, servers, entry, governance, facts, clock);
        var entitlementLifecycle =
                new WhitelistEntitlementLifecycle(
                        entitlements,
                        servers,
                        entry,
                        governance,
                        facts,
                        clock,
                        transactions,
                        applicationLifecycle,
                        extensions);
        var assignmentLifecycle =
                new ServerAssignmentLifecycle(
                        servers, entry, governance, facts, clock, transactions);
        var participants =
                List.<PlatformResponsibilityParticipant>of(
                        new ProjectResponsibilityParticipant(lifecycleMapper),
                        new ServerResponsibilityParticipant(servers, assignmentLifecycle, clock),
                        new WhitelistApplicationResponsibilities(
                                applications, servers, applicationLifecycle),
                        new WhitelistEntitlementResponsibilities(
                                entitlements, servers, entitlementLifecycle, clock));
        platform =
                new PlatformAdministratorService(
                        governance,
                        executions,
                        entry,
                        access,
                        sessions,
                        passwords,
                        clock,
                        ISSUER,
                        transactions,
                        new PlatformResponsibilityRegistry(governance, participants));
        var challenge = passwords.begin(admin.login(), "/me/security");
        String state = UUID.randomUUID().toString();
        passwords.bind(admin.login(), challenge.id(), state);
        passwords.complete(
                admin.login(),
                challenge.id(),
                state,
                ISSUER,
                admin.subject(),
                "sid-" + admin.subject(),
                time.instant().truncatedTo(ChronoUnit.SECONDS));
    }

    EntryActor actor() {
        UUID principal = UUID.randomUUID(), subject = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(principal, ISSUER, subject, false));
        entry.insertProfile(principal, now, true);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        var login =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        ISSUER,
                        subject,
                        "sid-" + subject,
                        now.plusSeconds(1800),
                        now.plusSeconds(3600),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", now, now.plusSeconds(900)),
                                null,
                                Set.of()));
        return new EntryActor(ISSUER, subject, login);
    }

    UUID id(EntryActor actor) {
        return entry.findPrincipal(ISSUER, actor.subject()).id();
    }

    UUID project(boolean shared) {
        UUID project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,:name,'PROJECT_PRIVATE',:at,:at)")
                .param("p", project)
                .param(
                        "name",
                        shared ? "Lifecycle shared stewardship" : "Lifecycle sole stewardship")
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        owner(project, departingId);
        if (shared) owner(project, remainingId);
        return project;
    }

    void owner(UUID project, UUID principal) {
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
                .param("u", principal)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    SsoAccessObservation deletion(Instant started) {
        var state =
                new SsoAccessState(
                        "project-lifecycle",
                        SsoAccessState.Decision.DENIED,
                        SsoAccessState.Reason.ACCOUNT_DELETED,
                        2,
                        now);
        return new SsoAccessObservation(
                ISSUER,
                departing.subject(),
                state,
                UUID.randomUUID(),
                observations.issueQueryOrder(),
                started,
                started.plusSeconds(60),
                false);
    }

    void demote(PlatformAdministratorService.AccessImpact impact) {
        platform.changeAccess(
                admin,
                departingId,
                "DEMOTE",
                "project responsibility ending",
                true,
                impact.revision(),
                impact.impactDigest(),
                UUID.randomUUID().toString());
    }

    UUID assignments(UUID project) {
        UUID role = UUID.randomUUID(), assignment = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_roles(role_id,project_id,name) VALUES(:r,:p,'Fixture role')")
                .param("r", role)
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_role_assignments(assignment_id,project_id,principal_id,role_id,created_at) VALUES(:a,:p,:u,:r,:at)")
                .param("a", assignment)
                .param("p", project)
                .param("u", departingId)
                .param("r", role)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at) VALUES(:a,:p,:u,:at)")
                .param("a", UUID.randomUUID())
                .param("p", project)
                .param("u", departingId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        return assignment;
    }

    @Test
    void demotionEndsMembershipAndOwnershipWhileOtherOwnerContinuesAndSoleOwnerArchives() {
        UUID shared = project(true), sole = project(false);
        UUID ordinary = assignments(shared);
        var impact = platform.accessImpact(admin, departingId, "DEMOTE");
        assertThat(impact.impacts())
                .anySatisfy(
                        i -> {
                            assertThat(i.domain()).isEqualTo("projects");
                            assertThat(i.resourceId()).isEqualTo(sole);
                            assertThat(i.effect()).isEqualTo("ARCHIVE_OWNERLESS_PROJECT");
                        });
        assertThat(impact.impacts())
                .anySatisfy(
                        i -> {
                            assertThat(i.resourceId()).isEqualTo(ordinary);
                            assertThat(i.effect()).isEqualTo("END_PROJECT_ROLE");
                        });
        demote(impact);
        assertThat(reads.governance(remaining, shared).lifecycle()).isEqualTo("ACTIVE");
        assertThat(reads.governance(remaining, shared).archiveReason()).isNull();
        assertThat(reads.members(remaining, shared, 20, null).items())
                .extracting(ProjectMember::principalId)
                .containsExactly(remainingId);
        assertThat(reads.governance(admin, sole).lifecycle()).isEqualTo("ARCHIVED");
        assertThat(reads.governance(admin, sole).archiveReason()).isEqualTo("SOLE_OWNER_DEMOTED");
        assertThat(reads.list(departing, "MINE", 20, null).items())
                .extracting(ProjectQueryService.Summary::projectId)
                .doesNotContain(shared, sole);
        // A later new membership must not revive either old administration or ordinary assignment.
        entry.promote(departingId);
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", shared)
                .param("u", departingId)
                .param("at", now.atOffset(ZoneOffset.UTC))
                .update();
        assertThat(reads.authority(departing, shared).relationship()).isEqualTo("MEMBER");
        assertThat(platform.accessImpact(admin, departingId, "DEMOTE").impacts())
                .noneSatisfy(i -> assertThat(i.resourceId()).isEqualTo(ordinary));
    }

    @Test
    void staleImpactCannotDemoteAfterProjectManagementChanges() {
        UUID project = project(true);
        var impact = platform.accessImpact(admin, departingId, "DEMOTE");
        jdbc.sql(
                        "UPDATE laslog.projects SET management_version=management_version+1 WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThatThrownBy(() -> demote(impact)).isInstanceOf(ApiException.class);
        assertThat(platform.target(admin, departingId).target().member()).isTrue();
        assertThat(reads.members(remaining, project, 20, null).items())
                .extracting(ProjectMember::principalId)
                .contains(departingId, remainingId);
    }

    @Test
    void skippedRequiredProjectNotificationRollsBackPlatformAndProjectDemotion() {
        UUID project = project(true);
        var impact = platform.accessImpact(admin, departingId, "DEMOTE");
        skipRequiredInsert("platform_notification_outbox", "NEW.kind='PROJECT_MEMBERSHIP_REMOVED'");
        try {
            assertThatThrownBy(() -> demote(impact)).isInstanceOf(ApiException.class);
            assertThat(platform.target(admin, departingId).target().member()).isTrue();
            assertThat(reads.authority(departing, project).owner()).isTrue();
            assertThat(reads.members(remaining, project, 20, null).items())
                    .extracting(ProjectMember::principalId)
                    .contains(departingId, remainingId);
        } finally {
            removeSkippedInsert("platform_notification_outbox");
        }
    }

    @Test
    void skippedRequiredProjectAuditRollsBackTrustedDeletionAndEveryRelationshipEnding() {
        UUID shared = project(true), sole = project(false);
        skipRequiredInsert("platform_audit_events", "NEW.action='PROJECT_ACCOUNT_DELETED'");
        try {
            assertThatThrownBy(
                            () ->
                                    observations.record(
                                            deletion(now), observations.generation(ISSUER)))
                    .isInstanceOf(RuntimeException.class);
            lifecycle.start();
            assertThat(lifecycle.attribution(departingId)).isEmpty();
            assertThat(reads.members(remaining, shared, 20, null).items())
                    .extracting(ProjectMember::principalId)
                    .contains(departingId, remainingId);
            assertThat(reads.governance(admin, sole).lifecycle()).isEqualTo("ACTIVE");
        } finally {
            removeSkippedInsert("platform_audit_events");
        }
    }

    void skipRequiredInsert(String table, String predicate) {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_project_required() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_project_required BEFORE INSERT ON laslog."
                                + table
                                + " FOR EACH ROW WHEN ("
                                + predicate
                                + ") EXECUTE FUNCTION laslog.fixture_skip_project_required()")
                .update();
    }

    void removeSkippedInsert(String table) {
        jdbc.sql("DROP TRIGGER fixture_skip_project_required ON laslog." + table).update();
        jdbc.sql("DROP FUNCTION laslog.fixture_skip_project_required()").update();
    }

    @Test
    void expiredDeletionWatermarkAndStartupReplayPreserveRelationships() {
        UUID project = project(true);
        observations.recordExpiredWatermark(
                deletion(now.minusSeconds(120)), observations.generation(ISSUER));
        lifecycle.start();
        assertThat(reads.members(remaining, project, 20, null).items())
                .extracting(ProjectMember::principalId)
                .contains(departingId, remainingId);
        assertThat(reads.governance(remaining, project).lifecycle()).isEqualTo("ACTIVE");
    }

    @Test
    void reversibleDenialPreservesRelationships() {
        UUID project = project(true);
        var denied =
                new SsoAccessState(
                        "project-lifecycle",
                        SsoAccessState.Decision.DENIED,
                        SsoAccessState.Reason.DELETION_PENDING,
                        2,
                        now);
        observations.record(
                new SsoAccessObservation(
                        ISSUER,
                        departing.subject(),
                        denied,
                        UUID.randomUUID(),
                        observations.issueQueryOrder(),
                        now,
                        now.plusSeconds(60),
                        false),
                observations.generation(ISSUER));
        lifecycle.start();
        assertThat(reads.members(remaining, project, 20, null).items())
                .extracting(ProjectMember::principalId)
                .contains(departingId, remainingId);
    }

    @Test
    void eligibleDeletionEndsRelationshipsAndTrustedStartupReplayEndsRestoredRows() {
        UUID shared = project(true), sole = project(false);
        observations.record(deletion(now), observations.generation(ISSUER));
        assertThat(reads.members(remaining, shared, 20, null).items())
                .extracting(ProjectMember::principalId)
                .containsExactly(remainingId);
        assertThat(reads.governance(admin, sole).lifecycle()).isEqualTo("ARCHIVED");
        assertThat(reads.governance(admin, sole).archiveReason()).isEqualTo("SOLE_OWNER_DELETED");
        assertThat(lifecycle.attribution(departingId).orElseThrow().kind())
                .isEqualTo("DELETED_USER");
        // Simulate restoring old project rows without rolling back the durable trusted marker.
        owner(shared, departingId);
        jdbc.sql(
                        "UPDATE laslog.projects SET lifecycle='ACTIVE',archive_reason=NULL WHERE project_id=:p")
                .param("p", sole)
                .update();
        owner(sole, departingId);
        lifecycle.start();
        lifecycle.start();
        assertThat(reads.members(remaining, shared, 20, null).items())
                .extracting(ProjectMember::principalId)
                .containsExactly(remainingId);
        assertThat(reads.governance(admin, sole).lifecycle()).isEqualTo("ARCHIVED");
        assertThat(reads.governance(admin, sole).archiveReason()).isEqualTo("SOLE_OWNER_DELETED");
    }
}
