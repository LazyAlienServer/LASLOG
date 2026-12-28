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
import org.las.log.identity.session.infrastructure.persistence.*;
import org.las.log.platform.deletion.*;
import org.las.log.platform.deletion.infrastructure.SuppressionReplayMapper;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.server.*;
import org.las.log.server.infrastructure.*;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/**
 * Real public services and independent PostgreSQL ledger. SQL establishes preconditions and faults
 * only.
 */
@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
class ProjectDeletionIntegrationTest {
    private static final String ISSUER = "https://auth.example";

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired EntryMapper entry;
    @Autowired AuthorizationSubjects facts;
    @Autowired SessionCustodyMapper custody;
    @Autowired PasswordEvidenceMapper evidence;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectDeletionMapper deletions;
    @Autowired ProjectMembershipMapper members;
    @Autowired ProjectMapper projects;
    @Autowired GovernanceMapper governance;
    @Autowired SuppressionReplayMapper checkpoints;
    @Autowired ServerMapper servers;
    @Autowired ServerDeletionMapper serverDeletions;
    MutableClock wall;
    TimeAuthority time;
    Instant at;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody passwords;
    SsoAccessObservationService access;
    ProjectDeletionService service;
    ProjectQueryService queries;
    ProjectOwnerService owners;
    ProjectDeletionExecutor executor;
    EntryActor first, second, admin;
    UUID project, ledgerId;
    String ledgerRole, ledgerUrl;
    PostgresSuppressionLedger ledger;
    @Autowired ProjectOwnerMapper ownerMapper;

    @BeforeEach
    void setup() throws Exception {
        jdbc.sql("TRUNCATE laslog.platform_notifications,laslog.platform_notification_outbox")
                .update();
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
        passwords = new PasswordEvidenceCustody(sessions, evidence, time);
        first = actor();
        second = actor();
        admin = actor();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,:at)")
                .param("id", id(admin))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        access =
                new SsoAccessObservationService(
                        subject ->
                                new SsoAccessState(
                                        "deletion-test",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        at),
                        observations,
                        ISSUER,
                        time,
                        null);
        var cursor = new ProtectedCursor(keys, time);
        service =
                new ProjectDeletionService(
                        deletions, members, projects, entry, facts, sessions, passwords, access,
                        time, ISSUER);
        queries =
                new ProjectQueryService(
                        projects, entry, facts, sessions, access, time, cursor, ISSUER);
        owners =
                new ProjectOwnerService(
                        ownerMapper,
                        members,
                        projects,
                        entry,
                        facts,
                        sessions,
                        passwords,
                        access,
                        time,
                        cursor,
                        ISSUER);
        project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,'Deletion lifecycle project','PROJECT_PRIVATE',:at,:at)")
                .param("p", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        for (var actor : List.of(first, second)) {
            jdbc.sql(
                            "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                    .param("m", UUID.randomUUID())
                    .param("p", project)
                    .param("u", id(actor))
                    .param("at", at.atOffset(ZoneOffset.UTC))
                    .update();
            jdbc.sql(
                            "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)")
                    .param("p", project)
                    .param("u", id(actor))
                    .param("at", at.atOffset(ZoneOffset.UTC))
                    .update();
        }
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String database = "project_ledger_" + suffix;
        ledgerRole = "project_runtime_" + suffix;
        ledgerId = UUID.randomUUID();
        jdbc.sql("CREATE DATABASE " + database).update();
        jdbc.sql("CREATE ROLE " + ledgerRole + " LOGIN PASSWORD 'isolated-fixture'").update();
        ledgerUrl =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + database;
        String schema =
                java.nio.file.Files.readString(
                                java.nio.file.Path.of("../../tools/deletion-ledger/schema.sql"))
                        .replace(":'ledger_id'", "'" + ledgerId + "'")
                        .replace(":\"ledger_role\"", "\"" + ledgerRole + "\"");
        try (var connection =
                new DriverManagerDataSource(ledgerUrl, PG.getUsername(), PG.getPassword())
                        .getConnection()) {
            connection.createStatement().execute(schema);
        }
        ledger =
                new PostgresSuppressionLedger(
                        new DriverManagerDataSource(ledgerUrl, ledgerRole, "isolated-fixture"),
                        ledgerId,
                        2);
        executor =
                new ProjectDeletionExecutor(
                        deletions,
                        members,
                        governance,
                        entry,
                        ledger,
                        ledgerId,
                        ISSUER,
                        time,
                        transactions);
    }

    @AfterEach
    void endPendingFixture() {
        jdbc.sql(
                        "UPDATE laslog.project_deletion_requests SET state='CANCELLED' WHERE project_id=:p AND state IN('WAITING','HELD')")
                .param("p", project)
                .update();
    }

    EntryActor actor() {
        UUID principal = UUID.randomUUID(), subject = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(principal, ISSUER, subject, false));
        entry.insertProfile(principal, at, true);
        org.las.log.test.PeopleFixtures.ready(jdbc, principal);
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        ISSUER,
                        subject,
                        "sid-" + subject,
                        at.plusSeconds(90 * 86400L),
                        at.plusSeconds(91 * 86400L),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", at, at.plusSeconds(90 * 86400L)),
                                null,
                                Set.of()));
        return new EntryActor(ISSUER, subject, handle);
    }

    UUID id(EntryActor actor) {
        return entry.findPrincipal(ISSUER, actor.subject()).id();
    }

    void recent(EntryActor actor) {
        var attempt = passwords.begin(actor.login(), "/me/security");
        String state = UUID.randomUUID().toString();
        passwords.bind(actor.login(), attempt.id(), state);
        passwords.complete(
                actor.login(),
                attempt.id(),
                state,
                ISSUER,
                actor.subject(),
                "sid-" + actor.subject(),
                time.instant().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    ProjectDeletionService.Guard guard(EntryActor actor) {
        var detail = service.detail(actor, project);
        return new ProjectDeletionService.Guard(
                Long.parseLong(detail.managementVersion()),
                Long.parseLong(detail.ownerSetVersion()),
                true);
    }

    String etag(ProjectDeletionService.Guard guard) {
        return new ResourceVersion(guard.managementVersion()).etag();
    }

    static String key() {
        return UUID.randomUUID().toString();
    }

    ProjectDeletionService.Receipt request(EntryActor actor) {
        var guard = guard(actor);
        return service.request(actor, project, guard, etag(guard), key(), "request");
    }

    void cancel(EntryActor actor) {
        var detail = service.detail(actor, project);
        var guard = guard(actor);
        service.cancel(
                actor,
                project,
                detail.deletion().requestId(),
                Long.parseLong(detail.deletion().revision()),
                guard,
                etag(guard),
                key(),
                "cancel");
    }

    void hold(boolean held) {
        var detail = service.detail(admin, project);
        var guard = guard(admin);
        service.hold(
                admin,
                project,
                detail.deletion().requestId(),
                Long.parseLong(detail.deletion().revision()),
                held,
                "DISPUTE",
                "reviewed retention dispute",
                guard,
                etag(guard),
                key(),
                "hold");
    }

    static void code(
            org.assertj.core.api.ThrowableAssert.ThrowingCallable work, ApiErrorCode expected) {
        assertThatThrownBy(work)
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).code()).isEqualTo(expected));
    }

    void ledgerPermission(boolean allowed) {
        JdbcClient.create(
                        new DriverManagerDataSource(ledgerUrl, PG.getUsername(), PG.getPassword()))
                .sql(
                        (allowed ? "GRANT EXECUTE" : "REVOKE EXECUTE")
                                + " ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid,text) "
                                + (allowed ? "TO " : "FROM ")
                                + ledgerRole)
                .update();
    }

    @Test
    void anyOwnerRequestsActiveProjectWithOwnUnexpiredPasswordAndAnyOtherOwnerCancels() {
        code(() -> request(first), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(first);
        wall.current = at.plusSeconds(900);
        code(() -> request(first), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(second);
        request(second);
        var detail = service.detail(first, project);
        assertThat(detail.deletion().dueAt()).isEqualTo(at.plusSeconds(900 + 30 * 86400L));
        assertThat(queries.governance(first, project).lifecycle()).isEqualTo("ACTIVE");
        cancel(first);
        assertThat(service.detail(first, project).deletion().state()).isEqualTo("CANCELLED");
    }

    @Test
    void holdAndUnholdKeepOriginalDeadlineAndNoHumanBypassesThirtyDays() {
        recent(first);
        request(first);
        Instant deadline = service.detail(first, project).deletion().dueAt();
        assertThat(executor.runBatch(1)).isZero();
        hold(true);
        wall.current = deadline.plusSeconds(1);
        assertThat(executor.runBatch(1)).isZero();
        assertThat(service.detail(admin, project).deletion().dueAt()).isEqualTo(deadline);
        hold(false);
        assertThat(service.detail(admin, project).deletion().dueAt()).isEqualTo(deadline);
        executor.runBatch(10);
        code(() -> service.detail(admin, project), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void elapsedDeadlineAloneDoesNotPreventOwnerCancellationBeforeIrreversibleClaim() {
        recent(first);
        request(first);
        wall.current = at.plusSeconds(31 * 86400L);
        cancel(second);
        assertThat(executor.runBatch(1)).isZero();
        assertThat(service.detail(second, project).deletion().state()).isEqualTo("CANCELLED");
    }

    @Test
    void holdIsNotAnOwnershipVetoAndPlatformCannotInitiateForOwners() {
        recent(admin);
        code(() -> request(admin), ApiErrorCode.RESOURCE_NOT_FOUND);
        recent(first);
        request(first);
        hold(true);
        cancel(second);
        assertThat(service.detail(first, project).deletion().state()).isEqualTo("CANCELLED");
        assertThat(executor.runBatch(1)).isZero();
    }

    @Test
    void currentDeletionIdentityRevisionConfirmationAndOriginalProjectEtagAreAllRequired() {
        recent(first);
        request(first);
        var detail = service.detail(second, project);
        var guard = guard(second);
        code(
                () ->
                        service.cancel(
                                second,
                                project,
                                UUID.randomUUID(),
                                0,
                                guard,
                                etag(guard),
                                key(),
                                "foreign"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        service.cancel(
                                second,
                                project,
                                detail.deletion().requestId(),
                                1,
                                guard,
                                etag(guard),
                                key(),
                                "stale-child"),
                ApiErrorCode.PRECONDITION_FAILED);
        code(
                () ->
                        service.cancel(
                                second,
                                project,
                                detail.deletion().requestId(),
                                0,
                                guard,
                                null,
                                key(),
                                "missing-etag"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        code(
                () ->
                        service.cancel(
                                second,
                                project,
                                detail.deletion().requestId(),
                                0,
                                guard,
                                etag(guard),
                                null,
                                "missing-key"),
                ApiErrorCode.PRECONDITION_REQUIRED);
        code(
                () ->
                        service.cancel(
                                second,
                                project,
                                detail.deletion().requestId(),
                                0,
                                new ProjectDeletionService.Guard(
                                        guard.managementVersion(), guard.ownerSetVersion(), false),
                                etag(guard),
                                key(),
                                "unconfirmed"),
                ApiErrorCode.INVALID_REQUEST);
        assertThat(service.detail(first, project).deletion().state()).isEqualTo("WAITING");
    }

    @Test
    void originalKeyReceiptReplaysWithoutFreshPasswordButNeverReusesAfterTwentyFourHours() {
        recent(first);
        var guard = guard(first);
        String originalKey = key();
        var original = service.request(first, project, guard, etag(guard), originalKey, "initial");
        wall.current = at.plusSeconds(901);
        var replay = service.request(first, project, guard, etag(guard), originalKey, "retry");
        assertThat(replay.operationId()).isEqualTo(original.operationId());
        assertThat(replay.repeated()).isTrue();
        var current = guard(first);
        code(
                () ->
                        service.request(
                                first, project, current, etag(current), originalKey, "changed"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        wall.current = at.plusSeconds(86400);
        code(
                () -> service.request(first, project, guard, etag(guard), originalKey, "expired"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void currentAuthorityAndOptimisticGuardAreRequiredAndReceiptCannotBypassPlatformRestriction() {
        recent(first);
        recent(second);
        var stale = guard(first);
        request(first);
        code(
                () -> service.request(second, project, stale, etag(stale), key(), "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        String originalKey = key();
        cancel(first);
        var current = guard(first);
        service.request(first, project, current, etag(current), originalKey, "initial");
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", id(first))
                .update();
        code(
                () ->
                        service.request(
                                first, project, current, etag(current), originalKey, "replay"),
                ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
    }

    @Test
    void notificationFaultRollsBackRequestAndLeavesOriginalKeyAvailableForExplicitRetry() {
        recent(first);
        var guard = guard(first);
        String originalKey = key(),
                name = "project_notify_fault_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + name
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.kind='PROJECT_DELETION_REQUEST' THEN RAISE EXCEPTION 'required intent unavailable'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + name
                                + " BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW EXECUTE FUNCTION laslog."
                                + name
                                + "()")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    service.request(
                                            first,
                                            project,
                                            guard,
                                            etag(guard),
                                            originalKey,
                                            "failed"))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(service.detail(first, project).deletion()).isNull();
        } finally {
            jdbc.sql("DROP TRIGGER " + name + " ON laslog.platform_notification_outbox").update();
            jdbc.sql("DROP FUNCTION laslog." + name + "()").update();
        }
        assertThat(
                        service.request(
                                        first,
                                        project,
                                        guard,
                                        etag(guard),
                                        originalKey,
                                        "explicit-retry")
                                .repeated())
                .isFalse();
    }

    @Test
    void
            failedIndependentAppendLeavesIrreversibleBarrierAndRetriesActualRootWithoutHumanExecution() {
        recent(first);
        request(first);
        wall.current = at.plusSeconds(30 * 86400L);
        ledgerPermission(false);
        try {
            assertThatThrownBy(() -> executor.runBatch(1))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(service.detail(second, project).deletion().state()).isEqualTo("EXECUTING");
            code(() -> cancel(second), ApiErrorCode.PROJECT_READ_ONLY);
            var row = queries.governance(second, project);
            code(
                    () ->
                            owners.exit(
                                    second,
                                    project,
                                    new ProjectOwnerService.Guard(
                                            Long.parseLong(row.managementVersion()),
                                            Long.parseLong(row.ownerSetVersion()),
                                            true),
                                    new ResourceVersion(Long.parseLong(row.managementVersion()))
                                            .etag(),
                                    key(),
                                    "blocked"),
                    ApiErrorCode.PROJECT_READ_ONLY);
            assertThat(ledger.head().sequence()).isZero();
        } finally {
            ledgerPermission(true);
        }
        executor.runBatch(10);
        assertThat(ledger.head().sequence()).isEqualTo(1);
        code(() -> queries.governance(second, project), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void sharedReplayPurgesProjectButNotSameUuidServerThenServerButNotDifferentProject()
            throws Exception {
        jdbc.sql(
                        "INSERT INTO laslog.managed_servers(server_id,name,created_at,updated_at) VALUES(:p,'same UUID server',:at,:at)")
                .param("p", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        var assignmentLifecycle =
                new ServerAssignmentLifecycle(
                        servers, entry, governance, facts, time, transactions);
        var management =
                new ServerManagementService(
                        servers,
                        entry,
                        facts,
                        new ServerAuthority(servers, time),
                        assignmentLifecycle,
                        access,
                        sessions,
                        passwords,
                        time,
                        ISSUER,
                        transactions);
        UUID other = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,created_at,updated_at) VALUES(:p,'Independent surviving project',:at,:at)")
                .param("p", other)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql("TRUNCATE laslog.suppression_checkpoint").update();
        var serverOwner =
                new ServerDeletionExecutor(
                        serverDeletions,
                        governance,
                        entry,
                        ledger,
                        ledgerId,
                        ISSUER,
                        time,
                        transactions);
        var replay =
                new SuppressionReplay(
                        ledger,
                        ledgerId,
                        checkpoints,
                        governance,
                        transactions,
                        List.of(executor, serverOwner));
        var projectRoot =
                ledger.append(
                        SuppressionLedger.Kind.PROJECT,
                        project,
                        at,
                        1,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        null);
        assertThatThrownBy(() -> serverOwner.replayRoot(projectRoot))
                .isInstanceOf(IllegalStateException.class);
        replay.reconcile();
        code(() -> queries.governance(first, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(management.detail(admin, project).name()).isEqualTo("same UUID server");
        assertThat(queries.governance(admin, other).projectId()).isEqualTo(other);
        var serverRoot =
                ledger.append(
                        SuppressionLedger.Kind.SERVER,
                        project,
                        at,
                        1,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        null);
        assertThatThrownBy(() -> executor.replayRoot(serverRoot))
                .isInstanceOf(IllegalStateException.class);
        replay.reconcile();
        code(() -> management.detail(admin, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(queries.governance(admin, other).projectId()).isEqualTo(other);
        assertThat(ledger.head().sequence()).isEqualTo(2);
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "INSERT INTO laslog.projects(project_id,name,created_at,updated_at) VALUES(:p,'Forbidden suppressed recreation',:at,:at)")
                                        .param("p", project)
                                        .param("at", at.atOffset(ZoneOffset.UTC))
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void ownerCancellationAndAutomaticClaimSerializeAtTheActualIrreversibleBoundary()
            throws Exception {
        recent(first);
        request(first);
        wall.current = at.plusSeconds(30 * 86400L);
        var detail = service.detail(second, project);
        var guard = guard(second);
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var cancel =
                    pool.submit(
                            () -> {
                                try {
                                    barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                                    return service.cancel(
                                            second,
                                            project,
                                            detail.deletion().requestId(),
                                            Long.parseLong(detail.deletion().revision()),
                                            guard,
                                            etag(guard),
                                            key(),
                                            "race");
                                } catch (ApiException failure) {
                                    return failure.code();
                                } catch (Exception failure) {
                                    throw new IllegalStateException(failure);
                                }
                            });
            var claim =
                    pool.submit(
                            () -> {
                                try {
                                    barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                                    return executor.runBatch(1);
                                } catch (Exception failure) {
                                    throw new IllegalStateException(failure);
                                }
                            });
            var result = cancel.get(15, java.util.concurrent.TimeUnit.SECONDS);
            int completed = claim.get(15, java.util.concurrent.TimeUnit.SECONDS);
            if (result instanceof ProjectDeletionService.Receipt) {
                assertThat(completed).isZero();
                assertThat(service.detail(second, project).deletion().state())
                        .isEqualTo("CANCELLED");
                assertThat(ledger.head().sequence()).isZero();
            } else {
                assertThat(result)
                        .isIn(ApiErrorCode.PROJECT_READ_ONLY, ApiErrorCode.RESOURCE_NOT_FOUND);
                assertThat(completed).isEqualTo(1);
                code(() -> service.detail(second, project), ApiErrorCode.RESOURCE_NOT_FOUND);
            }
        }
    }

    @Test
    void scopedPurgeDoesNotNeedTriggerDisablingAndIndependentRootRetriesAfterActualPurgeFailure() {
        UUID task = UUID.randomUUID(), prerequisite = UUID.randomUUID();
        jdbc.sql(
                        "UPDATE laslog.projects SET project_type='ENGINEERING',business_status='IN_PROGRESS' WHERE project_id=:p")
                .param("p", project)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_tasks(project_id,task_id,stage_id,creator_id,title,priority,state,created_at,updated_at)
                SELECT project_id,ids.id,stage_id,:creator,'Scoped fixture task',1,'TODO',now(),now()
                FROM laslog.project_progress_stages CROSS JOIN (VALUES (:task),(:prerequisite)) ids(id)
                WHERE project_id=:p AND primary_stage
                """)
                .param("p", project)
                .param("creator", id(second))
                .param("task", task)
                .param("prerequisite", prerequisite)
                .update();
        jdbc.sql(
                        """
                INSERT INTO laslog.project_task_assignments
                SELECT project_id,:task,membership_id FROM laslog.project_memberships
                WHERE project_id=:p AND principal_id=:principal AND ended_at IS NULL
                """)
                .param("p", project)
                .param("task", task)
                .param("principal", id(second))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_task_checklist VALUES(:p,:task,uuidv7(),'Check this',0,false)")
                .param("p", project)
                .param("task", task)
                .update();
        jdbc.sql("INSERT INTO laslog.project_task_dependencies VALUES(:p,:task,:prerequisite)")
                .param("p", project)
                .param("task", task)
                .param("prerequisite", prerequisite)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_task_deadline_notices VALUES(:p,:task,:principal,now(),0,uuidv7())")
                .param("p", project)
                .param("task", task)
                .param("principal", id(second))
                .update();
        recent(first);
        request(first);
        String name = "project_purge_fault_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + name
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'fixture purge unavailable'; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + name
                                + " BEFORE DELETE ON laslog.project_memberships FOR EACH ROW EXECUTE FUNCTION laslog."
                                + name
                                + "()")
                .update();
        wall.current = at.plusSeconds(30 * 86400L);
        try {
            assertThatThrownBy(() -> executor.runBatch(1))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(ledger.head().sequence()).isEqualTo(1);
            assertThat(service.detail(second, project).deletion().state()).isEqualTo("EXECUTING");
            assertThat(
                            jdbc.sql("SELECT task_id FROM laslog.project_tasks WHERE project_id=:p")
                                    .param("p", project)
                                    .query(UUID.class)
                                    .list())
                    .containsExactlyInAnyOrder(task, prerequisite);
        } finally {
            jdbc.sql("DROP TRIGGER " + name + " ON laslog.project_memberships").update();
            jdbc.sql("DROP FUNCTION laslog." + name + "()").update();
        }
        executor.replayRoot(ledger.after(0, 1, 1).getFirst());
        executor.replayRoot(ledger.after(0, 1, 1).getFirst());
        code(() -> service.detail(second, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(ledger.head().sequence()).isEqualTo(1);
        for (String table :
                List.of(
                        "project_progress",
                        "project_progress_stages",
                        "project_tasks",
                        "project_task_assignments",
                        "project_task_checklist",
                        "project_task_dependencies",
                        "project_task_deadline_notices"))
            assertThat(
                            jdbc.sql(
                                            "SELECT count(*) FROM laslog."
                                                    + table
                                                    + " WHERE project_id=:p")
                                    .param("p", project)
                                    .query(Long.class)
                                    .single())
                    .as(table)
                    .isZero();
    }

    @Test
    void actualCurrentDependentPayloadsPurgeButTrustedAccountAttributionAndOwnerNoticesSurvive() {
        UUID role = UUID.randomUUID(),
                proposal = UUID.randomUUID(),
                visitorGrant = UUID.randomUUID(),
                scopedInvite = UUID.randomUUID(),
                terminal = UUID.randomUUID(),
                terminalSubject = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(terminal, ISSUER, terminalSubject, true));
        entry.insertProfile(terminal, at, false);
        jdbc.sql(
                        "INSERT INTO laslog.project_trusted_deleted_subjects VALUES(:issuer,:subject,:at,:at,:audit)")
                .param("issuer", ISSUER)
                .param("subject", terminalSubject)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("audit", UUID.randomUUID())
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_roles(role_id,project_id,name) VALUES(:role,:p,'ordinary')")
                .param("role", role)
                .param("p", project)
                .update();
        jdbc.sql("INSERT INTO laslog.project_role_capabilities VALUES(:role,'project.work.edit')")
                .param("role", role)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_role_assignments(assignment_id,project_id,principal_id,role_id,created_at) VALUES(:a,:p,:u,:role,:at)")
                .param("a", UUID.randomUUID())
                .param("p", project)
                .param("u", id(second))
                .param("role", role)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at) VALUES(:a,:p,:u,:at)")
                .param("a", UUID.randomUUID())
                .param("p", project)
                .param("u", id(second))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_capabilities VALUES(:p,'project.member.manage')")
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_member_invitations(invitation_id,project_id,target_id,issuer_id,issued_at,expires_at,state) VALUES(:i,:p,:u,:actor,:at,:expires,'PENDING')")
                .param("i", UUID.randomUUID())
                .param("p", project)
                .param("u", id(admin))
                .param("actor", id(first))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("expires", at.plusSeconds(7 * 86400).atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_owner_proposals(proposal_id,project_id,proposer_id,candidate_id,owner_set_version,state,created_at) VALUES(:i,:p,:u,:candidate,0,'PENDING',:at)")
                .param("i", proposal)
                .param("p", project)
                .param("u", id(first))
                .param("candidate", id(admin))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql("INSERT INTO laslog.project_owner_responses VALUES(:i,:u,'APPROVE',:at,0)")
                .param("i", proposal)
                .param("u", id(first))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_visibility_events(event_id,project_id,actor_issuer,actor_subject,outcome,reason_code,request_source,occurred_at,retain_until) VALUES(:e,:p,:issuer,:subject,'SUCCEEDED','VISIBILITY_CHANGED','fixture',:at,:until)")
                .param("e", UUID.randomUUID())
                .param("p", project)
                .param("issuer", ISSUER)
                .param("subject", first.subject())
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", at.plusSeconds(730 * 86400L).atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.visitor_access_assignments(assignment_id,principal_id,capability,scope_type,scope_id,created_at,state) VALUES(:a,:u,'project.content.read','PROJECT',:p,:at,'ACTIVE')")
                .param("a", visitorGrant)
                .param("u", id(admin))
                .param("p", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.visitor_assignment_changes VALUES(:event,:a,:u,:issuer,:subject,'CREATED',NULL,NULL,'fixture',1,:at,:until)")
                .param("event", UUID.randomUUID())
                .param("a", visitorGrant)
                .param("u", id(admin))
                .param("issuer", ISSUER)
                .param("subject", first.subject())
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("until", at.plusSeconds(730 * 86400L).atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.onboarding_invitations(invitation_id,issuer_principal_id,kind,max_redemptions,created_at,expires_at,key_id,token_digest,grant_snapshot_sealed) VALUES(:i,:u,'SCOPED_VISITOR',1,:at,:expires,'fixture',repeat('a',64),false)")
                .param("i", scopedInvite)
                .param("u", id(first))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("expires", at.plusSeconds(7 * 86400).atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.invitation_grant_snapshots VALUES(:i,0,'project.content.read','PROJECT',:p,NULL)")
                .param("i", scopedInvite)
                .param("p", project)
                .update();
        jdbc.sql("INSERT INTO laslog.invitation_redemptions VALUES(:i,:u,:at,'VISITOR')")
                .param("i", scopedInvite)
                .param("u", id(admin))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql("INSERT INTO laslog.invitation_assignment_sources VALUES(:i,0,:u,:a)")
                .param("i", scopedInvite)
                .param("u", id(admin))
                .param("a", visitorGrant)
                .update();
        recent(first);
        var receipt = request(first);
        wall.current = at.plusSeconds(30 * 86400L);
        executor.runBatch(10);
        code(() -> queries.members(first, project, 20, null), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> owners.detail(first, project, proposal), ApiErrorCode.RESOURCE_NOT_FOUND);
        var membershipService =
                new ProjectMembershipService(
                        members,
                        projects,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(
                                new SecurityStateProperties(
                                        true,
                                        "fixture",
                                        Map.of(
                                                "fixture",
                                                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")),
                                time),
                        ISSUER);
        code(
                () -> membershipService.status(first, receipt.operationId(), null),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(new ProjectAccountLifecycle(accountMapper, transactions).attribution(terminal))
                .isPresent();
        var notices =
                new org.las.log.platform.notification.PlatformNotificationService(
                        notificationMapper, entry, access, sessions, time, ISSUER, transactions);
        while (notices.deliverBatch(100) > 0) {}
        assertThat(notices.list(second))
                .extracting(
                        org.las.log.platform.notification.PlatformNotificationService.Notice::kind)
                .contains("PROJECT_DELETION_REQUEST", "PROJECT_DELETED");
    }

    @Test
    void tombstoneReadRequiresCurrentPlatformAdministrationAndReturnsOnlyMinimalRootFacts() {
        UUID absent = UUID.randomUUID();
        code(() -> service.tombstone(first, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> service.tombstone(first, absent), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> service.tombstone(admin, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        recent(first);
        request(first);
        wall.current = at.plusSeconds(30 * 86400L);
        executor.runBatch(10);
        var root = ledger.after(0, 1, 1).getFirst();
        assertThat(service.tombstone(admin, project))
                .isEqualTo(new ProjectTombstone(project, root.deletedAt(), root.auditId()));
        code(() -> service.tombstone(first, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> service.tombstone(second, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> service.tombstone(admin, absent), ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:id")
                .param("id", id(admin))
                .update();
        code(() -> service.tombstone(admin, project), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> service.tombstone(admin, absent), ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void tombstoneReadRetainsCurrentSsoLoginAndPlatformRestrictionGuards() {
        recent(first);
        request(first);
        wall.current = at.plusSeconds(30 * 86400L);
        executor.runBatch(10);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true WHERE principal_id=:id")
                .param("id", id(admin))
                .update();
        code(() -> service.tombstone(admin, project), ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        code(
                () -> service.tombstone(admin, UUID.randomUUID()),
                ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        jdbc.sql("UPDATE laslog.platform_profiles SET suspended=false WHERE principal_id=:id")
                .param("id", id(admin))
                .update();
        var deniedAccess =
                new SsoAccessObservationService(
                        subject ->
                                new SsoAccessState(
                                        "deletion-test",
                                        SsoAccessState.Decision.DENIED,
                                        SsoAccessState.Reason.ACCOUNT_FROZEN,
                                        2,
                                        wall.current),
                        observations,
                        ISSUER,
                        time,
                        null);
        var deniedService =
                new ProjectDeletionService(
                        deletions,
                        members,
                        projects,
                        entry,
                        facts,
                        sessions,
                        passwords,
                        deniedAccess,
                        time,
                        ISSUER);
        code(() -> deniedService.tombstone(admin, project), ApiErrorCode.SSO_ACCESS_DENIED);
    }

    @Test
    void reasonedPlatformRequestNeedsOwnRecentPasswordKeepsThirtyDaysAndReplaysOriginalReceipt() {
        var guard = guard(admin);
        String originalKey = key();
        code(
                () ->
                        service.requestIntervention(
                                admin,
                                project,
                                "OWNER_REQUEST",
                                "recorded owner request",
                                guard,
                                etag(guard),
                                originalKey,
                                "step-up"),
                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(admin);
        var receipt =
                service.requestIntervention(
                        admin,
                        project,
                        "OWNER_REQUEST",
                        "recorded owner request",
                        guard,
                        etag(guard),
                        originalKey,
                        "request");
        assertThat(receipt.action()).isEqualTo("PROJECT_DELETION_REQUEST");
        assertThat(service.detail(first, project).deletion().dueAt())
                .isEqualTo(at.plusSeconds(30 * 86400L));
        assertThat(queries.governance(first, project).lifecycle()).isEqualTo("ACTIVE");
        assertThat(executor.runBatch(1)).isZero();
        wall.current = at.plusSeconds(901);
        assertThat(
                        service.requestIntervention(
                                        admin,
                                        project,
                                        "OWNER_REQUEST",
                                        "recorded owner request",
                                        guard,
                                        etag(guard),
                                        originalKey,
                                        "retry")
                                .operationId())
                .isEqualTo(receipt.operationId());
        code(
                () ->
                        service.requestIntervention(
                                admin,
                                project,
                                "OWNER_REQUEST",
                                "different reason",
                                guard,
                                etag(guard),
                                originalKey,
                                "changed"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
        var detail = service.detail(admin, project);
        var current = guard(admin);
        service.cancelIntervention(
                admin,
                project,
                detail.deletion().requestId(),
                Long.parseLong(detail.deletion().revision()),
                "DISPUTE",
                "reviewed cancellation",
                current,
                etag(current),
                key(),
                "cancel");
        assertThat(service.detail(second, project).deletion().state()).isEqualTo("CANCELLED");
        var notices =
                new org.las.log.platform.notification.PlatformNotificationService(
                        notificationMapper, entry, access, sessions, time, ISSUER, transactions);
        while (notices.deliverBatch(100) > 0) {}
        for (var owner : List.of(first, second))
            assertThat(notices.list(owner))
                    .extracting(
                            org.las.log.platform.notification.PlatformNotificationService.Notice
                                    ::kind)
                    .contains("PROJECT_DELETION_REQUEST", "PROJECT_DELETION_CANCEL");
    }

    @Test
    void
            deletionInterventionDoesNotImpersonateOwnerAndRequiresReasonContextCurrentAuthorityAndVersions() {
        recent(admin);
        var guard = guard(admin);
        code(
                () ->
                        service.requestIntervention(
                                first,
                                project,
                                "OWNER_REQUEST",
                                "reason",
                                guard,
                                etag(guard),
                                key(),
                                "ordinary-owner"),
                ApiErrorCode.ACCESS_DENIED);
        code(
                () ->
                        service.requestIntervention(
                                admin,
                                project,
                                "ARBITRARY",
                                "reason",
                                guard,
                                etag(guard),
                                key(),
                                "invalid-context"),
                ApiErrorCode.INVALID_REQUEST);
        assertThatThrownBy(
                        () ->
                                service.requestIntervention(
                                        admin,
                                        project,
                                        "OWNER_REQUEST",
                                        " ",
                                        guard,
                                        etag(guard),
                                        key(),
                                        "blank-reason"))
                .isInstanceOf(ApiException.class);
        String originalKey = key();
        service.requestIntervention(
                admin,
                project,
                "SECURITY_EVENT",
                "documented intervention",
                guard,
                etag(guard),
                originalKey,
                "request");
        code(
                () ->
                        service.requestIntervention(
                                admin,
                                project,
                                "SECURITY_EVENT",
                                "documented intervention",
                                guard,
                                etag(guard),
                                key(),
                                "stale"),
                ApiErrorCode.PRECONDITION_FAILED);
        var detail = service.detail(first, project);
        var current = guard(first);
        code(
                () ->
                        service.cancelIntervention(
                                first,
                                project,
                                detail.deletion().requestId(),
                                0,
                                "OWNER_REQUEST",
                                "reason",
                                current,
                                etag(current),
                                key(),
                                "ordinary"),
                ApiErrorCode.ACCESS_DENIED);
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:id")
                .param("id", id(admin))
                .update();
        code(
                () ->
                        service.requestIntervention(
                                admin,
                                project,
                                "SECURITY_EVENT",
                                "documented intervention",
                                guard,
                                etag(guard),
                                originalKey,
                                "lost-role-replay"),
                ApiErrorCode.ACCESS_DENIED);
        cancel(second);
        assertThat(service.detail(first, project).deletion().state()).isEqualTo("CANCELLED");
    }

    @Test
    void platformInterventionCannotCancelCommittedIrreversibleClaim() {
        recent(admin);
        var guard = guard(admin);
        service.requestIntervention(
                admin,
                project,
                "OWNER_UNAVAILABLE",
                "documented unavailable owner",
                guard,
                etag(guard),
                key(),
                "request");
        wall.current = at.plusSeconds(30 * 86400L);
        ledgerPermission(false);
        try {
            assertThatThrownBy(() -> executor.runBatch(1))
                    .isInstanceOf(IllegalStateException.class);
            var detail = service.detail(admin, project);
            var current = guard(admin);
            code(
                    () ->
                            service.cancelIntervention(
                                    admin,
                                    project,
                                    detail.deletion().requestId(),
                                    Long.parseLong(detail.deletion().revision()),
                                    "OWNER_REQUEST",
                                    "cancel",
                                    current,
                                    etag(current),
                                    key(),
                                    "too-late"),
                    ApiErrorCode.PROJECT_READ_ONLY);
        } finally {
            ledgerPermission(true);
        }
        executor.runBatch(10);
        assertThat(service.tombstone(admin, project).projectId()).isEqualTo(project);
    }

    @Autowired ProjectAccountLifecycleMapper accountMapper;

    @Autowired
    org.las.log.platform.notification.infrastructure.NotificationMapper notificationMapper;

    private static final class MutableClock extends Clock {
        final Instant origin = Instant.parse("2026-11-05T00:00:00Z");
        volatile Instant current = origin;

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
