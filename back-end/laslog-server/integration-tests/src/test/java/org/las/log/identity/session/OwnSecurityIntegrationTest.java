package org.las.log.identity.session;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.identity.access.*;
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

@SpringBootTest(classes = LasLogApplication.class)
@Testcontainers
class OwnSecurityIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired JdbcClient jdbc;
    @Autowired SessionCustodyMapper custodyMapper;
    @Autowired OwnSecurityMapper own;
    @Autowired EntryMapper entry;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired PlatformTransactionManager transactions;
    @Autowired OwnMinecraftIdentities minecraft;
    TimeAuthority time;
    SessionTokenCustody sessions;
    OwnSecurityService service;
    UUID subject, principal;
    EntryActor a, b, foreign;

    @BeforeEach
    void setup() {
        time = new TimeAuthority(Clock.systemUTC(), System::nanoTime);
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        sessions = new SessionTokenCustody(custodyMapper, keys.cipher(), transactions, time);
        sessions.start();
        subject = UUID.randomUUID();
        principal = UUID.randomUUID();
        entry.ensurePrincipal(
                new EntryMapper.Principal(principal, "https://auth.example", subject, false));
        entry.insertProfile(principal, time.instant(), true);
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        var access =
                new SsoAccessObservationService(
                        id ->
                                new SsoAccessState(
                                        "own-fixture",
                                        SsoAccessState.Decision.ALLOWED,
                                        SsoAccessState.Reason.ACTIVE,
                                        1,
                                        time.instant()),
                        observations,
                        "https://auth.example",
                        time,
                        null);
        service =
                new OwnSecurityService(
                        own,
                        minecraft,
                        entry,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        "https://auth.example");
        a = login(subject);
        b = login(subject);
        UUID other = UUID.randomUUID(), id = UUID.randomUUID();
        entry.ensurePrincipal(new EntryMapper.Principal(id, "https://auth.example", other, false));
        entry.insertProfile(id, time.instant(), true);
        foreign = login(other);
    }

    EntryActor login(UUID id) {
        Instant at = time.instant();
        var handle =
                sessions.establishInitial(
                        UUID.randomUUID().toString(),
                        "https://auth.example",
                        id,
                        "sid-" + UUID.randomUUID(),
                        at.plusSeconds(1800),
                        at.plusSeconds(3600),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token(
                                        "access-" + UUID.randomUUID(), at, at.plusSeconds(900)),
                                null,
                                Set.of()));
        return new EntryActor("https://auth.example", id, handle);
    }

    @Test
    void ownInventoryAndEndNeverExposeOrEndAnotherSubject() {
        var target = service.browsers(b, 20, null).currentSession();
        assertThat(service.browsers(a, 20, null).items())
                .extracting(OwnSecurityService.Browser::sessionRef)
                .contains(target.sessionRef());
        assertThat(service.browsers(foreign, 20, null).items()).isEmpty();
        assertThatThrownBy(
                        () ->
                                service.end(
                                        foreign,
                                        target.sessionRef(),
                                        0,
                                        true,
                                        "cross-owner-key",
                                        "test"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        f ->
                                assertThat(((ApiException) f).code())
                                        .isEqualTo(ApiErrorCode.RESOURCE_NOT_FOUND));
        service.end(a, target.sessionRef(), 0, true, "end-other-key", "test");
        assertThat(sessions.isActive(b.login())).isFalse();
        assertThat(sessions.isActive(a.login())).isTrue();
        assertThat(
                        service.end(a, target.sessionRef(), 0, true, "end-other-key", "test")
                                .data()
                                .repeated())
                .isTrue();
    }

    @Test
    void requiredAuditFailureRollsBackEndAndReceipt() {
        var target = service.browsers(b, 20, null).currentSession();
        jdbc.sql(
                        "ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT fixture_no_browser_end CHECK(action<>'BROWSER_SESSION_ENDED') NOT VALID")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    service.end(
                                            a,
                                            target.sessionRef(),
                                            0,
                                            true,
                                            "audit-rollback-key",
                                            "test"))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.platform_audit_events DROP CONSTRAINT fixture_no_browser_end")
                    .update();
        }
        assertThat(sessions.isActive(b.login())).isTrue();
        assertThat(own.receipt(principal, "audit-rollback-key")).isNull();
    }

    @Test
    void reciprocalEndsSerializeBeforeAnyCallerRowLock() throws Exception {
        var ar = service.browsers(a, 20, null).currentSession();
        var br = service.browsers(b, 20, null).currentSession();
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> attempt(a, br, ready, go));
            var two = pool.submit(() -> attempt(b, ar, ready, go));
            assertThat(ready.await(3, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
    }

    @Test
    void selfEndReceiptReplayedByAnotherCurrentLoginNeverEndsThatCaller() {
        var target = service.browsers(a, 20, null).currentSession();
        var original =
                service.end(a, target.sessionRef(), 0, true, "self-peer-replay", "test").data();
        assertThat(original.current()).isTrue();
        var replay =
                service.end(b, target.sessionRef(), 0, true, "self-peer-replay", "test").data();
        assertThat(replay.current()).isFalse();
        assertThat(replay.repeated()).isTrue();
        assertThat(replay.endedAt()).isEqualTo(original.endedAt());
        assertThat(sessions.isActive(b.login())).isTrue();
    }

    @Test
    void requiredReceiptFailureRollsBackTargetAndAudit() {
        var target = service.browsers(b, 20, null).currentSession();
        jdbc.sql(
                        "ALTER TABLE laslog.browser_session_end_receipts ADD CONSTRAINT fixture_no_receipt CHECK(false) NOT VALID")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    service.end(
                                            a,
                                            target.sessionRef(),
                                            0,
                                            true,
                                            "receipt-rollback-key",
                                            "test"))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.browser_session_end_receipts DROP CONSTRAINT fixture_no_receipt")
                    .update();
        }
        assertThat(sessions.isActive(b.login())).isTrue();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.platform_audit_events WHERE action='BROWSER_SESSION_ENDED' AND target_id=:id")
                                .param("id", target.sessionRef())
                                .query(Long.class)
                                .single())
                .isZero();
    }

    @Test
    void lateRefreshAndHttpIdRotationCannotReviveEndedManagementTarget() {
        Instant at = time.instant();
        var handle =
                sessions.establishInitial(
                        "refresh-target",
                        "https://auth.example",
                        subject,
                        "refresh-sid",
                        at.plusSeconds(1800),
                        at.plusSeconds(3600),
                        "las-sso",
                        "fixture",
                        new TokenSnapshot(
                                new TokenSnapshot.Token("old-access", at, at.plusSeconds(10)),
                                new TokenSnapshot.Token("old-refresh", at, at.plusSeconds(3600)),
                                Set.of()));
        var targetActor = new EntryActor("https://auth.example", subject, handle);
        var row = service.browsers(targetActor, 20, null).currentSession();
        var attempt = sessions.beginRefresh(handle, "las-sso").orElseThrow();
        var rotated = sessions.rotate(handle, "rotated-container-id").orElseThrow();
        assertThat(
                        service.browsers(
                                        new EntryActor("https://auth.example", subject, rotated),
                                        20,
                                        null)
                                .currentSession()
                                .revision())
                .isEqualTo(row.revision());
        service.end(a, row.sessionRef(), 0, true, "end-refresh-target", "test");
        assertThat(
                        sessions.completeRefresh(
                                attempt,
                                new TokenSnapshot(
                                        new TokenSnapshot.Token(
                                                "new-access", at, at.plusSeconds(900)),
                                        new TokenSnapshot.Token(
                                                "new-refresh", at, at.plusSeconds(3600)),
                                        Set.of())))
                .isFalse();
        assertThat(sessions.isActive(rotated)).isFalse();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.token_revocation_jobs WHERE login_id=:id")
                                .param("id", handle.loginId())
                                .query(Long.class)
                                .single())
                .isPositive();
    }

    @Test
    void receiptBodyExpiresThroughBusinessOwnerButMinimalKeyCannotBeReused() {
        var row = service.browsers(b, 20, null).currentSession();
        service.end(a, row.sessionRef(), 0, true, "expiry-managed-key", "test");
        new org.springframework.transaction.support.TransactionTemplate(transactions)
                .execute(
                        status ->
                                jdbc.sql("SELECT laslog.purge_business_text(:time,100)")
                                        .param(
                                                "time",
                                                time.instant()
                                                        .plusSeconds(86401)
                                                        .atOffset(ZoneOffset.UTC))
                                        .query(Integer.class)
                                        .single());
        assertThat(own.receipt(principal, "expiry-managed-key").payload()).isNull();
        assertThatThrownBy(
                        () ->
                                service.end(
                                        a, row.sessionRef(), 0, true, "expiry-managed-key", "test"))
                .isInstanceOf(ApiException.class)
                .satisfies(
                        failure ->
                                assertThat(((ApiException) failure).code())
                                        .isEqualTo(ApiErrorCode.IDEMPOTENCY_CONFLICT));
    }

    @Test
    void browserContinuationIsCurrentCallerBoundAndDoesNotDuplicateRows() {
        login(subject);
        login(subject);
        var first = service.browsers(a, 1, null);
        assertThat(first.items()).hasSize(1);
        assertThat(first.nextCursor()).isNotNull();
        var second = service.browsers(a, 1, first.nextCursor());
        assertThat(second.items()).hasSize(1);
        assertThat(second.items().getFirst().sessionRef())
                .isNotEqualTo(first.items().getFirst().sessionRef());
        assertThatThrownBy(() -> service.browsers(b, 1, first.nextCursor()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void concurrentDefaultSelectionCannotOutliveItsBinding() throws Exception {
        UUID first = UUID.randomUUID(), next = UUID.randomUUID(), identity = UUID.randomUUID();
        for (UUID link : List.of(first, next)) {
            jdbc.sql(
                            "INSERT INTO laslog.minecraft_identity_links(link_id,mode,identity_uuid,principal_id,created_at,state)"
                                    + " VALUES(:link,'PREMIUM',:uuid,:principal,now(),'ACTIVE')")
                    .param("link", link)
                    .param("uuid", link.equals(next) ? identity : UUID.randomUUID())
                    .param("principal", principal)
                    .update();
        }
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var select =
                    workers.submit(
                            () -> {
                                ready.countDown();
                                assertThat(go.await(3, TimeUnit.SECONDS)).isTrue();
                                try {
                                    service.chooseMinecraftDefault(a, next);
                                } catch (ApiException conflict) {
                                    assertThat(conflict.code())
                                            .isEqualTo(ApiErrorCode.STATE_CONFLICT);
                                }
                                return null;
                            });
            var release =
                    workers.submit(
                            () -> {
                                ready.countDown();
                                assertThat(go.await(3, TimeUnit.SECONDS)).isTrue();
                                new org.springframework.transaction.support.TransactionTemplate(
                                                transactions)
                                        .executeWithoutResult(
                                                tx -> {
                                                    assertThat(entry.exclusiveGate()).isTrue();
                                                    jdbc.sql(
                                                                    "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=now() WHERE link_id=:id")
                                                            .param("id", next)
                                                            .update();
                                                });
                                return null;
                            });
            assertThat(ready.await(3, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            select.get(8, TimeUnit.SECONDS);
            release.get(8, TimeUnit.SECONDS);
        }
        UUID rebound = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.minecraft_identity_links(link_id,mode,identity_uuid,principal_id,created_at,state)"
                                + " VALUES(:link,'PREMIUM',:uuid,:principal,now(),'ACTIVE')")
                .param("link", rebound)
                .param("uuid", identity)
                .param("principal", principal)
                .update();
        assertThat(service.identities(b, 20, null).items())
                .filteredOn(OwnSecurityService.Identity::defaultDisplay)
                .extracting(OwnSecurityService.Identity::linkRef)
                .containsExactly(first);
        assertThatThrownBy(() -> service.chooseMinecraftDefault(b, next))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        error -> assertThat(error.code()).isEqualTo(ApiErrorCode.STATE_CONFLICT));
    }

    @Test
    void actualV46UpgradeAddsOpaqueRefsWithoutChangingCustodyOrTimeGeneration() throws Exception {
        String database = "own_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = PG.createConnection("")) {
            c.createStatement().execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/" + database;
        try {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .target("46")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, PG.getUsername(), PG.getPassword()));
            UUID login = UUID.randomUUID(), generation = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,http_session_digest,created_at,idle_expires_at,absolute_expires_at,state) VALUES(:id,:g,'https://auth.example',:s,repeat('a',64),now(),now()+interval '1 hour',now()+interval '2 hours','ACTIVE')")
                    .param("id", login)
                    .param("g", generation)
                    .param("s", UUID.randomUUID())
                    .update();
            String before =
                    fixture.sql(
                                    "SELECT row_to_json(s)::text FROM laslog.local_login_sessions s WHERE login_id=:id")
                            .param("id", login)
                            .query(String.class)
                            .single();
            UUID fence =
                    fixture.sql("SELECT generation FROM laslog.gateway_time_generation")
                            .query(UUID.class)
                            .single();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, PG.getUsername(), PG.getPassword())
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            """
                    SELECT to_jsonb(s) @> CAST(:original AS jsonb)
                       AND security_epoch IS NULL AND browser_binding IS NULL AND browser_generation IS NULL
                    FROM laslog.local_login_sessions s WHERE login_id=:id
                    """)
                                    .param("original", before)
                                    .param("id", login)
                                    .query(Boolean.class)
                                    .single())
                    .isTrue();
            assertThat(
                            fixture.sql(
                                            "SELECT persistent FROM laslog.local_login_sessions WHERE login_id=:id")
                                    .param("id", login)
                                    .query(Boolean.class)
                                    .single())
                    .isFalse();
            UUID ref =
                    fixture.sql(
                                    "SELECT session_ref FROM laslog.local_login_sessions WHERE login_id=:id")
                            .param("id", login)
                            .query(UUID.class)
                            .single();
            assertThat(ref).isNotEqualTo(login);
            assertThat(
                            fixture.sql("SELECT generation FROM laslog.gateway_time_generation")
                                    .query(UUID.class)
                                    .single())
                    .isEqualTo(fence);
            fixture.sql(
                            "UPDATE laslog.local_login_sessions SET state='ENDED',ended_at=now() WHERE login_id=:id")
                    .param("id", login)
                    .update();
            assertThat(
                            fixture.sql(
                                            "SELECT management_revision FROM laslog.local_login_sessions WHERE login_id=:id")
                                    .param("id", login)
                                    .query(Long.class)
                                    .single())
                    .isOne();
        } finally {
            try (var c = PG.createConnection("")) {
                c.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    boolean attempt(
            EntryActor caller,
            OwnSecurityService.Browser target,
            CountDownLatch ready,
            CountDownLatch go)
            throws Exception {
        ready.countDown();
        go.await();
        try {
            service.end(caller, target.sessionRef(), 0, true, UUID.randomUUID().toString(), "race");
            return true;
        } catch (SecurityStateException ended) {
            return false;
        }
    }
}
