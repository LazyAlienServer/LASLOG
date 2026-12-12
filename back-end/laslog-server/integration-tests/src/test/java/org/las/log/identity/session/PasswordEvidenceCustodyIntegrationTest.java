package org.las.log.identity.session;

import static org.assertj.core.api.Assertions.*;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.session.infrastructure.persistence.PasswordEvidenceMapper;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(classes=LasLogApplication.class)
@Testcontainers(disabledWithoutDocker=true)
class PasswordEvidenceCustodyIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:18.4-alpine");
    @Autowired JdbcClient jdbc;
    @Autowired SessionCustodyMapper sessionsMapper;
    @Autowired PasswordEvidenceMapper mapper;
    @Autowired PlatformTransactionManager transactions;
    MutableClock clock;
    SessionTokenCustody sessions;
    PasswordEvidenceCustody evidence;
    UUID subject;
    LocalLoginHandle handle;
    @BeforeEach void reset() {
        jdbc.sql("TRUNCATE laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,"
                +"laslog.oidc_session_logout_guards,laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,"
                +"laslog.session_authorized_clients,laslog.local_login_sessions").update();
        clock=new MutableClock(); subject=UUID.randomUUID();
        sessions=new SessionTokenCustody(sessionsMapper,new TokenSnapshotCipher("fixture",Map.of("fixture",new byte[32])),transactions,new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos()));
        sessions.start(); evidence=new PasswordEvidenceCustody(sessions,mapper,new org.las.log.time.TimeAuthority(clock,()->clock.nanos));
        handle=login("browser-A");
    }
    @Test void evidenceIsIsolatedToStableBrowserLoginAndExpiresExactlyAt900Seconds() {
        var other=login("browser-B"); var attempt=bound(handle,"state-A"); Instant authenticated=clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        evidence.complete(handle,attempt.id(),"state-A","https://auth.example",subject,"sid",authenticated);
        assertThat(evidence.status(handle).recent()).isTrue(); assertThat(evidence.status(other).recent()).isFalse();
        clock.advanceTo(authenticated.plusSeconds(900).minusNanos(1000)); assertThat(evidence.status(handle).recent()).isTrue();
        clock.advanceTo(authenticated.plusSeconds(900)); assertThat(evidence.status(handle)).isEqualTo(new PasswordEvidenceCustody.Status(false,null,null));
        clock.advanceTo(authenticated.plusSeconds(900).plusNanos(1000));assertThat(evidence.status(handle).recent()).isFalse();
        // Reading an expired reusable proof did not end it. UTC may move back into its original window.
        clock.time=authenticated.plusSeconds(900).minusNanos(1000);assertThat(evidence.status(handle).recent()).isTrue();
        assertThatThrownBy(()->evidence.requireCallback(handle,attempt.id(),"state-A")).isInstanceOf(SecurityStateException.class);
    }
    @Test void storedBindingDoesNotExposeStateNoncePkceOrTokensAndHasFixedDeadlines() {
        var attempt=bound(handle,"high-entropy-state-not-stored");
        var row=mapper.find(handle.loginId()); assertThat(row.stateDigest()).hasSize(64).doesNotContain("state-not-stored");
        assertThat(row.expiresAt()).isEqualTo(row.createdAt().plusSeconds(300));
        evidence.complete(handle,attempt.id(),"high-entropy-state-not-stored","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        row=mapper.find(handle.loginId()); assertThat(row.evidenceExpiresAt()).isEqualTo(row.authTime().plusSeconds(900));
    }
    @Test void idRotationKeepsInitiatingLoginButOldDigestAndOtherBrowserCannotComplete() {
        var attempt=bound(handle,"state"); var old=handle; handle=sessions.rotate(handle,"rotated-A").orElseThrow();
        assertThatThrownBy(()->evidence.complete(old,attempt.id(),"state","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)))
                .isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(()->evidence.requireCallback(login("other"),attempt.id(),"state")).isInstanceOf(SecurityStateException.class);
        evidence.complete(handle,attempt.id(),"state","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        assertThat(evidence.status(handle).recent()).isTrue();
    }
    @Test void replacementAndFailureCannotRepopulateAnEarlierTransaction() {
        var first=bound(handle,"old"); var second=bound(handle,"new");
        assertThatThrownBy(()->evidence.requireCallback(handle,first.id(),"old")).isInstanceOf(SecurityStateException.class);
        evidence.fail(handle,first.id()); evidence.requireCallback(handle,second.id(),"new");
        evidence.fail(handle,second.id());
        assertThatThrownBy(()->evidence.complete(handle,second.id(),"new","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)))
                .isInstanceOf(SecurityStateException.class);
        assertThat(evidence.status(handle).recent()).isFalse();
    }
    @Test void exactFiveMinuteDeadlineIsCheckedAfterWaitingForLoginLock() throws Exception {
        var attempt=bound(handle,"waiting");
        try(var connection=POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            try(var statement=connection.prepareStatement("SELECT login_id FROM laslog.local_login_sessions WHERE login_id=? FOR UPDATE")) {
                statement.setObject(1,handle.loginId()); statement.executeQuery();
                var started=new CountDownLatch(1);
                try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor()) {
                    var check=executor.submit(()->{started.countDown(); return evidence.complete(handle,attempt.id(),"waiting","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));});
                    assertThat(started.await(5,TimeUnit.SECONDS)).isTrue();
                    org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(5)).until(()->jdbc.sql("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%local_login_sessions%')").query(Boolean.class).single());
                    clock.advanceTo(mapper.find(handle.loginId()).expiresAt()); connection.commit();
                    assertThatThrownBy(()->check.get(5,TimeUnit.SECONDS)).hasCauseInstanceOf(SecurityStateException.class);
                }
            }
        }
        assertThat(evidence.status(handle).recent()).isFalse();
    }
    @Test void competingCompletionsConsumeExactlyOnce() throws Exception {
        var attempt=bound(handle,"race"); var start=new CountDownLatch(1);
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Boolean> complete=()->{start.await(); try {
                evidence.complete(handle,attempt.id(),"race","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)); return true;
            } catch(SecurityStateException rejected) {return false;}};
            var a=executor.submit(complete); var b=executor.submit(complete); start.countDown();
            assertThat(java.util.List.of(a.get(5,TimeUnit.SECONDS),b.get(5,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }
    }
    @Test void missingFutureOldAndMismatchedEvidenceNeverConsumes() {
        var attempt=bound(handle,"state"); var now=clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        for(Instant time:new Instant[]{null,now.plusSeconds(1),now.minusSeconds(1),now.plusNanos(1)}) {
            assertThatThrownBy(()->evidence.complete(handle,attempt.id(),"state","https://auth.example",subject,"sid",time)).isInstanceOf(SecurityStateException.class);
        }
        assertThatThrownBy(()->evidence.complete(handle,attempt.id(),"state","https://other.example",subject,"sid",now)).isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(()->evidence.complete(handle,attempt.id(),"state","https://auth.example",UUID.randomUUID(),"sid",now)).isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(()->evidence.complete(handle,attempt.id(),"state","https://auth.example",subject,"other-sid",now)).isInstanceOf(SecurityStateException.class);
        assertThat(mapper.find(handle.loginId()).state()).isEqualTo("BOUND");
    }
    @Test void endAndSidRevocationDeletePendingAndAcceptedEvidenceInSameTransaction() {
        var attempt=bound(handle,"end"); evidence.complete(handle,attempt.id(),"end","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        sessions.end(handle); assertThat(mapper.find(handle.loginId())).isNull();
        handle=login("new-A"); bound(handle,"pending");
        sessions.revokeSsoSessions("https://auth.example","las-sso","sid",clock.time.plusSeconds(3600));
        assertThat(mapper.find(handle.loginId())).isNull();
    }
    @Test void storageRollbackDoesNotGrantAndClockCorrectionsDoNotFreezePasswordEvidence() {
        var attempt=bound(handle,"rollback"); jdbc.sql("ALTER TABLE laslog.local_password_reauthentication ADD CONSTRAINT fixture_no_evidence CHECK(state<>'CONSUMED')").update();
        try { assertThatThrownBy(()->evidence.complete(handle,attempt.id(),"rollback","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)))
                    .isInstanceOf(SecurityStateException.class); }
        finally {jdbc.sql("ALTER TABLE laslog.local_password_reauthentication DROP CONSTRAINT fixture_no_evidence").update();}
        assertThat(mapper.find(handle.loginId()).state()).isEqualTo("BOUND");
        Instant original=clock.time;
        clock.time=original.plusSeconds(2);assertThat(evidence.status(handle).recent()).isFalse();
        clock.time=original;assertThat(evidence.status(handle).recent()).isFalse();
        evidence.complete(handle,attempt.id(),"rollback","https://auth.example",subject,"sid",original.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        assertThat(evidence.status(handle).recent()).isTrue();
    }
    @Test void restartEndsOldEvidenceAndPendingCallbackWhileKeepingNoFreshnessShortcut() {
        var attempt=bound(handle,"restart"); evidence.complete(handle,attempt.id(),"restart","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        var pending=login("pending-browser"); bound(pending,"pending-restart");
        var next=new SessionTokenCustody(sessionsMapper,new TokenSnapshotCipher("fixture",Map.of("fixture",new byte[32])),transactions,new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos())); next.start();
        assertThat(mapper.find(handle.loginId())).isNull(); assertThatThrownBy(()->evidence.status(handle)).isInstanceOf(SecurityStateException.class);
        assertThat(mapper.find(pending.loginId())).isNull();
    }
    @Test void endRollbackLatchesRefusalEvenWhenOldEvidenceRowSurvives() {
        var attempt=bound(handle,"end-fault"); evidence.complete(handle,attempt.id(),"end-fault","https://auth.example",subject,"sid",clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        jdbc.sql("ALTER TABLE laslog.local_login_sessions ADD CONSTRAINT fixture_no_end CHECK(state<>'ENDED')").update();
        try {
            assertThatThrownBy(()->sessions.end(handle)).isInstanceOf(SecurityStateException.class);
            assertThat(mapper.find(handle.loginId())).isNotNull();
            assertThatThrownBy(()->evidence.requireRecent(handle)).isInstanceOf(SecurityStateException.class);
        } finally {jdbc.sql("ALTER TABLE laslog.local_login_sessions DROP CONSTRAINT fixture_no_end").update();}
        sessions.recoverInvalidated(); assertThat(mapper.find(handle.loginId())).isNull();
    }
    @Test void tokenRefreshAndIdleTouchCannotAdvancePasswordTimeOrDeadline() {
        var attempt=bound(handle,"refresh"); Instant authTime=clock.time.truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        evidence.complete(handle,attempt.id(),"refresh","https://auth.example",subject,"sid",authTime);
        var expected=evidence.status(handle);
        // New fixture client with a refresh credential on a separate stable login.
        var refreshLogin=sessions.establishInitial("refresh-browser","https://auth.example",subject,"sid",clock.time.plusSeconds(3600),clock.time.plusSeconds(7200),"las-sso","fixture",
                new TokenSnapshot(new TokenSnapshot.Token("access",clock.time,clock.time.plusSeconds(10)),
                        new TokenSnapshot.Token("refresh",clock.time,clock.time.plusSeconds(3600)),java.util.Set.of()));
        var other=bound(refreshLogin,"other"); evidence.complete(refreshLogin,other.id(),"other","https://auth.example",subject,"sid",authTime);
        clock.advanceTo(clock.time.plusSeconds(5)); var refresh=sessions.beginRefresh(refreshLogin,"las-sso").orElseThrow();
        assertThat(sessions.completeRefresh(refresh,new TokenSnapshot(new TokenSnapshot.Token("new-access",clock.time,clock.time.plusSeconds(900)),
                new TokenSnapshot.Token("new-refresh",clock.time,clock.time.plusSeconds(3600)),java.util.Set.of()))).isTrue();
        sessions.touch(handle,"https://auth.example",subject,"sid",Duration.ofHours(1));
        assertThat(evidence.status(handle)).isEqualTo(expected); assertThat(evidence.status(refreshLogin)).isEqualTo(expected);
    }
    @Test void v8UpgradeAddsEmptyEvidenceWithoutInventingWindowForExistingLogin() throws Exception {
        String database="password_upgrade_"+UUID.randomUUID().toString().replace("-","");
        try(var connection=POSTGRES.createConnection("")){connection.createStatement().execute("CREATE DATABASE "+database);}
        String url="jdbc:postgresql://"+POSTGRES.getHost()+":"+POSTGRES.getMappedPort(5432)+"/"+database;
        try {
            org.flywaydb.core.Flyway.configure().dataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()).target("8").load().migrate();
            var fixture=JdbcClient.create(new org.springframework.jdbc.datasource.DriverManagerDataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()));
            fixture.sql("INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,sso_sid,http_session_digest,created_at,idle_expires_at,absolute_expires_at,state) "
                    +"VALUES (:id,:generation,'https://auth.example',:subject,'legacy-sid',repeat('a',64),now(),now()+interval '1 hour',now()+interval '2 hours','ACTIVE')")
                    .param("id",UUID.randomUUID()).param("generation",UUID.randomUUID()).param("subject",subject).update();
            org.flywaydb.core.Flyway.configure().dataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()).load().migrate();
            assertThat(fixture.sql("SELECT count(*) FROM laslog.local_login_sessions").query(Long.class).single()).isOne();
            assertThat(fixture.sql("SELECT count(*) FROM laslog.local_password_reauthentication").query(Long.class).single()).isZero();
        } finally {try(var connection=POSTGRES.createConnection("")){connection.createStatement().execute("DROP DATABASE "+database+" WITH (FORCE)");}}
    }
    @Test void v43UpgradeExpandsOnlyFixedReturnConstraintAndPreservesBoundTransaction() throws Exception {
        String database="workspace_upgrade_"+UUID.randomUUID().toString().replace("-","");
        try(var connection=POSTGRES.createConnection("")){connection.createStatement().execute("CREATE DATABASE "+database);}
        String url="jdbc:postgresql://"+POSTGRES.getHost()+":"+POSTGRES.getMappedPort(5432)+"/"+database;
        try {
            org.flywaydb.core.Flyway.configure().dataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()).target("43").load().migrate();
            var fixture=JdbcClient.create(new org.springframework.jdbc.datasource.DriverManagerDataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()));
            UUID login=UUID.randomUUID(), generation=UUID.randomUUID(), transaction=UUID.randomUUID();
            fixture.sql("INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,sso_sid,http_session_digest,created_at,idle_expires_at,absolute_expires_at,state) "
                    +"VALUES (:id,:generation,'https://auth.example',:subject,'legacy-sid',repeat('a',64),now(),now()+interval '1 hour',now()+interval '2 hours','ACTIVE')")
                    .param("id",login).param("generation",generation).param("subject",subject).update();
            fixture.sql("INSERT INTO laslog.local_password_reauthentication(login_id,process_generation,transaction_id,state,return_path,created_at,expires_at,state_digest) "
                    +"VALUES(:id,:generation,:transaction,'BOUND','/servers',now(),now()+interval '5 minutes',repeat('b',64))")
                    .param("id",login).param("generation",generation).param("transaction",transaction).update();
            var before=fixture.sql("SELECT * FROM laslog.local_password_reauthentication").query().singleRow();
            org.flywaydb.core.Flyway.configure().dataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()).load().migrate();
            assertThat(fixture.sql("SELECT * FROM laslog.local_password_reauthentication").query().singleRow()).isEqualTo(before);
            for(String path:org.las.log.api.BrowserReturnPaths.PASSWORD)
                assertThat(fixture.sql("UPDATE laslog.local_password_reauthentication SET return_path=:path WHERE login_id=:id").param("path",path).param("id",login).update()).isOne();
            for(String path:new String[]{"/projects","/projects/d3254809-8807-48df-b3be-8b849d233bc1","/future-ui/detail"})
                assertThat(fixture.sql("UPDATE laslog.local_password_reauthentication SET return_path=:path WHERE login_id=:id").param("path",path).param("id",login).update()).isOne();
            for(String path:new String[]{"//evil.example","/api/auth/logout","/login","/minecraft-confirm","/me/security?execute=true","/servers/../admin/audit"})
                assertThatThrownBy(()->fixture.sql("UPDATE laslog.local_password_reauthentication SET return_path=:path WHERE login_id=:id").param("path",path).param("id",login).update()).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            assertThat(fixture.sql("SELECT count(*) FROM public.flyway_schema_history WHERE version='77' AND success").query(Long.class).single()).isOne();
        } finally {try(var connection=POSTGRES.createConnection("")){connection.createStatement().execute("DROP DATABASE "+database+" WITH (FORCE)");}}
    }
    private PasswordEvidenceCustody.Attempt bound(LocalLoginHandle login,String state) {var result=evidence.begin(login,"/workspace");evidence.bind(login,result.id(),state);return result;}
    private LocalLoginHandle login(String browser) {
        return sessions.establishInitial(browser,"https://auth.example",subject,"sid",clock.time.plusSeconds(3600),clock.time.plusSeconds(7200),"las-sso","fixture",
                new TokenSnapshot(new TokenSnapshot.Token("fixture-token",clock.time,clock.time.plusSeconds(3600)),null,java.util.Set.of()));
    }
    private static final class MutableClock extends Clock {
        volatile Instant time=Instant.parse("2026-10-12T00:00:00.123456Z"); volatile long nanos;
        void advanceTo(Instant next) {nanos+=Duration.between(time,next).toNanos();time=next;}
        @Override public ZoneId getZone(){return ZoneOffset.UTC;}
        @Override public Clock withZone(ZoneId zone){return this;}
        @Override public Instant instant(){return time;}
    }
}
