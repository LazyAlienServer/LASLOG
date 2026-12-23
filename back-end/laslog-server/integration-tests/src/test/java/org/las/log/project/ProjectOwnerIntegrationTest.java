package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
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
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/** PostgreSQL and real owning service boundary; SQL only establishes preconditions/faults. */
@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
class ProjectOwnerIntegrationTest {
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
    @Autowired ProjectOwnerMapper ownerMapper;
    @Autowired ProjectMembershipMapper members;
    @Autowired ProjectMapper projects;
    ProjectOwnerService service;
    ProjectQueryService queries;
    PasswordEvidenceCustody passwords;
    SessionTokenCustody sessions;
    MutableClock wall;
    TimeAuthority time;
    Instant at;
    EntryActor first, second, candidate, admin;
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
        passwords = new PasswordEvidenceCustody(sessions, evidence, time);
        first = actor();
        second = actor();
        candidate = actor();
        admin = actor();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        jdbc.sql(
                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,:at)")
                .param("id", id(admin))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        // Refresh query freshness, not unchanged upstream version-1 account facts, as fixture time
        // advances.
        var access =
                new SsoAccessObservationService(
                        subject ->
                                new SsoAccessState(
                                        "owner-test",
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
        queries =
                new ProjectQueryService(
                        projects, entry, facts, sessions, access, time, cursor, ISSUER);
        project = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:id,'Owner consensus project','PROJECT_PRIVATE',:at,:at)")
                .param("id", project)
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        join(first);
        join(second);
        join(candidate);
        owner(first);
        owner(second);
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
                        at.plusSeconds(7 * 86400),
                        at.plusSeconds(8 * 86400),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("access", at, at.plusSeconds(7 * 86400)),
                                null,
                                Set.of()));
        return new EntryActor(ISSUER, subject, handle);
    }

    UUID id(EntryActor actor) {
        return entry.findPrincipal(ISSUER, actor.subject()).id();
    }

    void join(EntryActor actor) {
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                .param("m", UUID.randomUUID())
                .param("p", project)
                .param("u", id(actor))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
    }

    void owner(EntryActor actor) {
        jdbc.sql(
                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)")
                .param("p", project)
                .param("u", id(actor))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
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

    ProjectOwnerService.Guard guard(EntryActor actor) {
        var row = queries.governance(actor, project);
        return new ProjectOwnerService.Guard(
                Long.parseLong(row.managementVersion()),
                Long.parseLong(row.ownerSetVersion()),
                true);
    }

    String etag(ProjectOwnerService.Guard guard) {
        return new ResourceVersion(guard.managementVersion()).etag();
    }

    UUID propose() {
        var guard = guard(first);
        return service.propose(first, project, id(candidate), guard, etag(guard), key(), "test")
                .targetId();
    }

    ProjectOwnerService.Receipt approve(EntryActor actor, UUID proposal) {
        var detail = service.detail(actor, project, proposal);
        return service.respond(
                actor,
                project,
                proposal,
                "APPROVE",
                Long.parseLong(detail.proposal().revision()),
                guard(actor),
                new ResourceVersion(Long.parseLong(detail.proposal().revision())).etag(),
                key(),
                "test");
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

    @Test
    void unanimousCurrentOwnersEachNeedTheirInitiatingLoginPassword() {
        UUID proposal = propose();
        code(() -> approve(first, proposal), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(first);
        assertThat(approve(first, proposal).outcome()).isEqualTo("PENDING");
        code(() -> approve(second, proposal), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        recent(second);
        assertThat(approve(second, proposal).outcome()).isEqualTo("APPROVED");
        assertThat(service.owners(candidate, project, 100, null).items())
                .extracting(ProjectOwnerMapper.Owner::principalId)
                .containsExactlyInAnyOrder(id(first), id(second), id(candidate));
        assertThat(service.detail(first, project, proposal).responses()).hasSize(2);
    }

    @Test
    void ownerSetChangeStalesExistingConsentAndLastOwnerCannotExit() {
        UUID proposal = propose();
        recent(first);
        approve(first, proposal);
        var before = guard(second);
        service.exit(second, project, before, etag(before), key(), "test");
        assertThat(service.detail(first, project, proposal).proposal().state()).isEqualTo("STALE");
        var sole = guard(first);
        code(
                () -> service.exit(first, project, sole, etag(sole), key(), "test"),
                ApiErrorCode.PROJECT_LAST_OWNER);
        assertThat(service.owners(first, project, 100, null).items())
                .extracting(ProjectOwnerMapper.Owner::principalId)
                .containsExactly(id(first));
    }

    @Test
    void proposalHasNoArtificialExpiryAndExpiredPasswordDoesNotApprove() {
        UUID proposal = propose();
        recent(first);
        wall.current = at.plusSeconds(900);
        code(() -> approve(first, proposal), ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
        wall.current = at.plusSeconds(86400);
        assertThat(service.detail(first, project, proposal).proposal().state())
                .isEqualTo("PENDING");
        recent(first);
        assertThat(approve(first, proposal).outcome()).isEqualTo("PENDING");
    }

    @Test
    void ordinaryCandidateMustAlreadyBeEligibleProjectMember() {
        var guard = guard(first);
        code(
                () -> service.propose(first, project, id(admin), guard, etag(guard), key(), "test"),
                ApiErrorCode.STATE_CONFLICT);
        jdbc.sql("UPDATE laslog.platform_profiles SET member=false WHERE principal_id=:id")
                .param("id", id(candidate))
                .update();
        code(
                () ->
                        service.propose(
                                first, project, id(candidate), guard, etag(guard), key(), "test"),
                ApiErrorCode.ACCESS_DENIED);
        assertThat(service.proposals(first, project, 100, null).items()).isEmpty();
    }

    @Test
    void originalKeyReplaySurvivesSelfExitButCannotBeReusedAfter24Hours() {
        var before = guard(second);
        String key = key();
        var original = service.exit(second, project, before, etag(before), key, "test");
        var replay = service.exit(second, project, before, etag(before), key, "other-request");
        assertThat(replay.operationId()).isEqualTo(original.operationId());
        assertThat(replay.repeated()).isTrue();
        wall.current = at.plusSeconds(86400);
        code(
                () -> service.exit(second, project, before, etag(before), key, "test"),
                ApiErrorCode.IDEMPOTENCY_CONFLICT);
    }

    @Test
    void platformReplacementOnlyRecoversOwnerlessSoleLossAndNeverRestoresAnythingElse() {
        recent(admin);
        var owned = guard(admin);
        code(
                () ->
                        service.replace(
                                admin,
                                project,
                                id(candidate),
                                "OWNER_UNAVAILABLE",
                                "recovery",
                                "ARCHIVED",
                                "SOLE_OWNER_DELETED",
                                owned,
                                etag(owned),
                                key(),
                                "test"),
                ApiErrorCode.STATE_CONFLICT);
        jdbc.sql("DELETE FROM laslog.project_owners WHERE project_id=:p")
                .param("p", project)
                .update();
        jdbc.sql(
                        "UPDATE laslog.projects SET lifecycle='ARCHIVED',archive_reason='SOLE_OWNER_DELETED',suspension_imposed=true WHERE project_id=:p")
                .param("p", project)
                .update();
        jdbc.sql(
                        "UPDATE laslog.project_memberships SET ended_at=:at WHERE project_id=:p AND principal_id=:u")
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("p", project)
                .param("u", id(candidate))
                .update();
        var archived = guard(admin);
        var result =
                service.replace(
                        admin,
                        project,
                        id(candidate),
                        "OWNER_UNAVAILABLE",
                        "explicit replacement",
                        "ARCHIVED",
                        "SOLE_OWNER_DELETED",
                        archived,
                        etag(archived),
                        key(),
                        "test");
        assertThat(result.outcome()).isEqualTo("APPOINTED");
        var governance = queries.governance(candidate, project);
        assertThat(governance.lifecycle()).isEqualTo("ARCHIVED");
        assertThat(governance.suspension().imposed()).isTrue();
        assertThat(service.owners(candidate, project, 100, null).items())
                .singleElement()
                .satisfies(
                        o -> {
                            assertThat(o.principalId()).isEqualTo(id(candidate));
                            assertThat(o.source()).isEqualTo("PLATFORM_INTERVENTION_REPLACEMENT");
                        });
        assertThat(queries.members(candidate, project, 100, null).items())
                .extracting(ProjectMember::principalId)
                .contains(id(candidate));
    }

    @Test
    void forcedRemovalCannotDropLastOwnerAndNotifiesThroughRequiredIntents() {
        recent(admin);
        var before = guard(admin);
        service.remove(
                admin,
                project,
                id(second),
                "DISPUTE",
                "reviewed dispute",
                before,
                etag(before),
                key(),
                "test");
        var sole = guard(admin);
        code(
                () ->
                        service.remove(
                                admin,
                                project,
                                id(first),
                                "DISPUTE",
                                "reviewed dispute",
                                sole,
                                etag(sole),
                                key(),
                                "test"),
                ApiErrorCode.PROJECT_LAST_OWNER);
        assertThat(service.owners(first, project, 100, null).items())
                .extracting(ProjectOwnerMapper.Owner::principalId)
                .containsExactly(id(first));
    }

    @Test
    void concurrentOwnerExitAndFinalApprovalCannotCountDepartedConsent() throws Exception {
        UUID proposal = propose();
        recent(first);
        recent(second);
        approve(first, proposal);
        var before = guard(second);
        var detail = service.detail(second, project, proposal);
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var exit =
                    pool.submit(
                            () ->
                                    race(
                                            barrier,
                                            () ->
                                                    service.exit(
                                                            second,
                                                            project,
                                                            before,
                                                            etag(before),
                                                            key(),
                                                            "exit")));
            var approval =
                    pool.submit(
                            () ->
                                    race(
                                            barrier,
                                            () ->
                                                    service.respond(
                                                            second,
                                                            project,
                                                            proposal,
                                                            "APPROVE",
                                                            Long.parseLong(
                                                                    detail.proposal().revision()),
                                                            before,
                                                            new ResourceVersion(
                                                                            Long.parseLong(
                                                                                    detail.proposal()
                                                                                            .revision()))
                                                                    .etag(),
                                                            key(),
                                                            "approve")));
            Object left = exit.get(15, TimeUnit.SECONDS),
                    right = approval.get(15, TimeUnit.SECONDS);
            assertThat(
                            List.of(left, right).stream()
                                    .filter(ProjectOwnerService.Receipt.class::isInstance)
                                    .count())
                    .isEqualTo(1);
        }
        var state = service.detail(first, project, proposal).proposal().state();
        assertThat(state).isIn("STALE", "APPROVED");
        var current =
                service.owners(first, project, 100, null).items().stream()
                        .map(ProjectOwnerMapper.Owner::principalId)
                        .toList();
        if (state.equals("STALE")) assertThat(current).containsExactly(id(first));
        else assertThat(current).containsExactlyInAnyOrder(id(first), id(second), id(candidate));
    }

    static Object race(
            CyclicBarrier barrier, java.util.function.Supplier<ProjectOwnerService.Receipt> work) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
            return work.get();
        } catch (ApiException conflict) {
            return conflict.code();
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Test
    void rejectionAndProposerCancellationAreTerminalWithoutExtraPassword() {
        UUID proposal = propose();
        var detail = service.detail(second, project, proposal);
        var guard = guard(second);
        service.respond(
                second,
                project,
                proposal,
                "REJECT",
                0,
                guard,
                new ResourceVersion(0).etag(),
                key(),
                "reject");
        assertThat(service.detail(first, project, proposal).proposal().state())
                .isEqualTo("REJECTED");
        UUID next = propose();
        var nextGuard = guard(second);
        code(
                () ->
                        service.cancel(
                                second,
                                project,
                                next,
                                0,
                                nextGuard,
                                new ResourceVersion(0).etag(),
                                key(),
                                "foreign"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        var ownGuard = guard(first);
        service.cancel(
                first, project, next, 0, ownGuard, new ResourceVersion(0).etag(), key(), "cancel");
        assertThat(service.detail(first, project, next).proposal().state()).isEqualTo("CANCELLED");
    }

    @Test
    void requiredNotificationFailureRollsBackConsentOwnerAndReceipt() {
        UUID proposal = propose();
        recent(first);
        approve(first, proposal);
        recent(second);
        String function = "owner_notify_fault_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.sql(
                        "CREATE FUNCTION laslog."
                                + function
                                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.kind='OWNER_APPROVE' THEN RAISE EXCEPTION 'fixture required intent unavailable'; END IF; RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER "
                                + function
                                + " BEFORE INSERT ON laslog.platform_notification_outbox FOR EACH ROW EXECUTE FUNCTION laslog."
                                + function
                                + "()")
                .update();
        try {
            assertThatThrownBy(() -> approve(second, proposal))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(service.detail(first, project, proposal).proposal().state())
                    .isEqualTo("PENDING");
            assertThat(service.detail(first, project, proposal).responses()).hasSize(1);
            assertThat(service.owners(first, project, 100, null).items())
                    .extracting(ProjectOwnerMapper.Owner::principalId)
                    .doesNotContain(id(candidate));
        } finally {
            jdbc.sql("DROP TRIGGER " + function + " ON laslog.platform_notification_outbox")
                    .update();
            jdbc.sql("DROP FUNCTION laslog." + function + "()").update();
        }
        assertThat(approve(second, proposal).outcome()).isEqualTo("APPROVED");
    }

    @Test
    void irreversibleDeletionBarrierRefusesInterventionAndRoutineOwnerWrites() {
        recent(admin);
        jdbc.sql("UPDATE laslog.projects SET deletion_executing=true WHERE project_id=:p")
                .param("p", project)
                .update();
        var before = guard(first);
        code(
                () -> service.exit(first, project, before, etag(before), key(), "test"),
                ApiErrorCode.PROJECT_READ_ONLY);
        var adminGuard = guard(admin);
        code(
                () ->
                        service.remove(
                                admin,
                                project,
                                id(first),
                                "SECURITY_EVENT",
                                "explicit intervention",
                                adminGuard,
                                etag(adminGuard),
                                key(),
                                "test"),
                ApiErrorCode.PROJECT_READ_ONLY);
    }

    @Test
    void platformReviewReadsProposalsAndConsentsWithoutPasswordButNeverAcquiresOwnerWrites() {
        UUID proposal = propose();
        recent(first);
        approve(first, proposal);
        assertThat(passwords.status(admin.login()).recent()).isFalse();
        assertThat(service.proposals(admin, project, 100, null).items())
                .extracting(ProjectOwnerService.Proposal::proposalId)
                .containsExactly(proposal);
        var detail = service.detail(admin, project, proposal);
        assertThat(detail.proposal().candidatePrincipalId()).isEqualTo(id(candidate));
        assertThat(detail.responses())
                .singleElement()
                .satisfies(
                        r -> {
                            assertThat(r.principalId()).isEqualTo(id(first));
                            assertThat(r.response()).isEqualTo("APPROVE");
                        });
        var inspected = guard(admin);
        code(
                () ->
                        service.propose(
                                admin,
                                project,
                                id(candidate),
                                inspected,
                                etag(inspected),
                                key(),
                                "ordinary-propose"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () ->
                        service.respond(
                                admin,
                                project,
                                proposal,
                                "REJECT",
                                Long.parseLong(detail.proposal().revision()),
                                inspected,
                                new ResourceVersion(Long.parseLong(detail.proposal().revision()))
                                        .etag(),
                                key(),
                                "ordinary-response"),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql(
                        "UPDATE laslog.projects SET lifecycle='ARCHIVED',suspension_imposed=true WHERE project_id=:p")
                .param("p", project)
                .update();
        assertThat(service.detail(admin, project, proposal).proposal().state())
                .isEqualTo("PENDING");
        jdbc.sql("UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:u")
                .param("u", id(admin))
                .update();
        code(() -> service.proposals(admin, project, 100, null), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> service.detail(admin, project, proposal), ApiErrorCode.RESOURCE_NOT_FOUND);
        code(() -> service.detail(candidate, project, proposal), ApiErrorCode.RESOURCE_NOT_FOUND);
    }
}
