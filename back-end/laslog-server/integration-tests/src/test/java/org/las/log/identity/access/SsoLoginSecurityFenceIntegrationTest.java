package org.las.log.identity.access;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/** Authenticated query/state fixtures only; durable effects run in real PostgreSQL transactions. */
@SpringBootTest(classes=LasLogApplication.class)
@Testcontainers(disabledWithoutDocker=true)
class SsoLoginSecurityFenceIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:18.4-alpine");
    static final String ISSUER="https://fence.example";
    @Autowired JdbcClient jdbc;@Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired SessionCustodyMapper mapper;@Autowired PasswordEvidenceMapper passwordMapper;@Autowired PlatformTransactionManager transactions;
    MutableClock clock;SessionTokenCustody sessions;PasswordEvidenceCustody passwords;SsoInitialLoginFence fence;SsoAccessObservationService access;
    final AtomicReference<SsoAccessState> response=new AtomicReference<>();
    @BeforeEach void setup(){
        jdbc.sql("TRUNCATE laslog.platform_recovery_operations,laslog.platform_host_claims,laslog.platform_host_security_audit,laslog.platform_audit_events,laslog.platform_notification_outbox,laslog.platform_notifications,laslog.session_authorized_clients,laslog.local_password_reauthentication,laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.local_login_sessions,laslog.oidc_session_logout_guards,laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,laslog.sso_login_subject_fences,laslog.sso_login_security_revisions").update();
        clock=new MutableClock();fence=new SsoInitialLoginFence(jdbc,observations,transactions);
        sessions=new SessionTokenCustody(mapper,new TokenSnapshotCipher("fixture",Map.of("fixture",new byte[32])),transactions,new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos()),fence);sessions.start();
        passwords=new PasswordEvidenceCustody(sessions,passwordMapper,new org.las.log.time.TimeAuthority(clock,()->clock.nanos));
        response.set(state("epoch-a",SsoAccessState.Reason.ACTIVE,1));
        access=new SsoAccessObservationService(subject->response.get(),observations,ISSUER,new org.las.log.time.TimeAuthority(clock,()->clock.nanos),null);
    }
    @Test void denialAtomicallyEndsAllSubjectBrowsersTokensPasswordAndRecoveryButPreservesOtherIdentities(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var first=login(subject,"first");var second=login(subject,"second");var other=login(UUID.randomUUID(),"other");
        recent(first,subject,"first");var pending=passwords.begin(second,"/workspace");passwords.bind(second,pending.id(),"pending-state");
        UUID claim=claim(subject,first);UUID operation=operation(claim);
        response.set(state("epoch-a",SsoAccessState.Reason.DELETION_PENDING,2));access.refresh(subject);
        assertThat(sessions.isActive(first)).isFalse();assertThat(sessions.isActive(second)).isFalse();assertThat(sessions.isActive(other)).isTrue();
        assertThat(count("session_authorized_clients")).isOne();assertThat(count("token_revocation_jobs")).isEqualTo(2);assertThat(count("local_password_reauthentication")).isZero();
        assertThat(jdbc.sql("SELECT state FROM laslog.platform_host_claims WHERE claim_id=:id").param("id",claim).query(String.class).single()).isEqualTo("CLOSED");
        assertThat(jdbc.sql("SELECT state FROM laslog.platform_recovery_operations WHERE operation_id=:id").param("id",operation).query(String.class).single()).isEqualTo("CANCELLED");
        assertThat(jdbc.sql("SELECT actor_kind FROM laslog.platform_audit_events WHERE action='SSO_SECURITY_INVALIDATED'").query(String.class).single()).isEqualTo("SYSTEM");
        assertThat(jdbc.sql("SELECT blocked FROM laslog.sso_login_subject_fences WHERE issuer=:issuer AND subject=:subject").param("issuer",ISSUER).param("subject",subject).query(Boolean.class).single()).isTrue();
    }
    @Test void restorationRequiresNewFlowAndNeverReopensTokensPasswordOrBoundRecovery(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var checkpoint=fence.capture(ISSUER);var original=login(subject,"original");recent(original,subject,"original");UUID claim=claim(subject,original);
        response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));access.refresh(subject);
        response.set(state("epoch-a",SsoAccessState.Reason.ACTIVE,3));access.refresh(subject);
        assertThatThrownBy(()->accept(subject,"late",checkpoint)).isInstanceOf(SecurityStateException.class);assertThat(sessions.isActive(original)).isFalse();
        assertThat(count("session_authorized_clients")).isZero();assertThat(count("local_password_reauthentication")).isZero();assertThat(count("platform_host_claims")).isOne();
        assertThat(jdbc.sql("SELECT state FROM laslog.platform_host_claims WHERE claim_id=:id").param("id",claim).query(String.class).single()).isEqualTo("CLOSED");
        assertThat(sessions.isActive(login(subject,"fresh"))).isTrue();
    }
    @Test void denialForAnotherSubjectDoesNotCancelUnaffectedPendingInitialFlow(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var checkpoint=fence.capture(ISSUER);
        response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));access.refresh(UUID.randomUUID());
        assertThat(sessions.isActive(accept(subject,"unaffected",checkpoint))).isTrue();
    }
    @Test void unknownPrincipalDenialIsNotPermanentDeletionAndTerminalDeletionCannotBeCancelled(){
        UUID unknown=UUID.randomUUID();response.set(new SsoAccessState("epoch-a",SsoAccessState.Decision.DENIED,SsoAccessState.Reason.PRINCIPAL_NOT_FOUND,0,null));access.refresh(unknown);
        assertThat(count("sso_deleted_principals")).isZero();response.set(state("epoch-a",SsoAccessState.Reason.ACTIVE,1));access.refresh(unknown);assertThat(sessions.isActive(login(unknown,"found"))).isTrue();
        UUID deleted=UUID.randomUUID();response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_DELETED,2));access.refresh(deleted);response.set(state("epoch-a",SsoAccessState.Reason.ACTIVE,3));
        assertThatThrownBy(()->access.refresh(deleted)).isInstanceOf(SsoStateUnavailableException.class);
        assertThatThrownBy(()->login(deleted,"deleted")).isInstanceOf(SecurityStateException.class);assertThat(count("sso_deleted_principals")).isOne();
    }
    @Test void epochBlockEndsIssuerLoginsAndReconcileCannotResurrectOldOrPendingFlows(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var pending=fence.capture(ISSUER);var first=login(subject,"first");var second=login(UUID.randomUUID(),"second");
        var other=sessions.establishInitial("other-issuer","https://other.example",UUID.randomUUID(),"other",clock.instant().plusSeconds(3600),clock.instant().plusSeconds(7200),"las-sso","fixture",tokens("other"),fence.capture("https://other.example"));
        response.set(state("epoch-b",SsoAccessState.Reason.ACTIVE,1));assertThatThrownBy(()->access.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);
        assertThat(sessions.isActive(first)).isFalse();assertThat(sessions.isActive(second)).isFalse();assertThat(sessions.isActive(other)).isTrue();
        var blocked=observations.generation(ISSUER);access.reconcileEpoch(subject,blocked.generation(),"epoch-b");
        assertThatThrownBy(()->accept(subject,"late",pending)).isInstanceOf(SecurityStateException.class);assertThat(sessions.isActive(login(subject,"new"))).isTrue();
    }
    @Test void unavailableOrConflictingResponseNeverFabricatesSubjectDenialOrEndsExistingLogin(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var original=login(subject,"original");
        var failing=new SsoAccessObservationService(s->{throw new SsoStateUnavailableException();},observations,ISSUER,new org.las.log.time.TimeAuthority(clock,()->clock.nanos),null);
        assertThatThrownBy(()->failing.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);assertThat(sessions.isActive(original)).isTrue();
        response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,1));assertThatThrownBy(()->access.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);
        assertThat(sessions.isActive(original)).isTrue();assertThat(count("token_revocation_jobs")).isZero();assertThat(count("sso_login_subject_fences")).isZero();
    }
    @Test void revocationOrRequiredAuditStorageFailureRollsBackObservationAndEverySecurityEffect(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var original=login(subject,"original");recent(original,subject,"original");response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));
        jdbc.sql("ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT fixture_reject_fence_job CHECK(false) NOT VALID").update();
        try{assertThatThrownBy(()->access.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);}finally{jdbc.sql("ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT fixture_reject_fence_job").update();}
        assertThat(sessions.isActive(original)).isTrue();assertThat(count("session_authorized_clients")).isOne();assertThat(count("local_password_reauthentication")).isOne();assertThat(count("sso_login_subject_fences")).isZero();
        jdbc.sql("ALTER TABLE laslog.platform_audit_events ADD CONSTRAINT fixture_reject_fence_audit CHECK(action<>'SSO_SECURITY_INVALIDATED') NOT VALID").update();
        try{assertThatThrownBy(()->access.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);}finally{jdbc.sql("ALTER TABLE laslog.platform_audit_events DROP CONSTRAINT fixture_reject_fence_audit").update();}
        assertThat(sessions.isActive(original)).isTrue();assertThat(observations.find(ISSUER,subject).orElseThrow().state().version()).isOne();
        access.refresh(subject);assertThat(sessions.isActive(original)).isFalse();assertThat(count("token_revocation_jobs")).isOne();
    }
    @Test void denialDuringRefreshEndsOriginalAndLateSuccessOnlyQueuesReceivedResult(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var original=login(subject,"original");var refresh=sessions.beginRefresh(original,"las-sso").orElseThrow();
        response.set(state("epoch-a",SsoAccessState.Reason.CREDENTIALS_DISABLED,2));access.refresh(subject);
        assertThat(sessions.completeRefresh(refresh,tokens("received"))).isFalse();assertThat(count("token_revocation_jobs")).isEqualTo(2);assertThat(count("session_authorized_clients")).isZero();
        assertThat(jdbc.sql("SELECT state FROM laslog.session_token_refresh_intents").query(String.class).single()).isEqualTo("QUEUED");
    }
    @Test void initialAcceptWaitingOnRealIssuerLockRechecksInvalidationAfterRestoration() throws Exception {
        UUID subject=UUID.randomUUID();access.refresh(subject);var checkpoint=fence.capture(ISSUER);
        try(var connection=POSTGRES.createConnection("")){
            connection.setAutoCommit(false);connection.createStatement().executeQuery("SELECT issuer FROM laslog.sso_access_epoch_barrier WHERE issuer='"+ISSUER+"' FOR UPDATE");
            try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor()){
                var callback=executor.submit(()->accept(subject,"waiting",checkpoint));
                try{org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(5)).until(()->jdbc.sql("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%sso_access_epoch_barrier%FOR SHARE%')").query(Boolean.class).single());
                    try(var statement=connection.prepareStatement("UPDATE laslog.observed_sso_access SET decision='DENIED',reason='ACCOUNT_FROZEN',state_version=2 WHERE subject=?")){statement.setObject(1,subject);statement.executeUpdate();}
                    try(var statement=connection.prepareStatement("UPDATE laslog.observed_sso_access SET decision='ALLOWED',reason='ACTIVE',state_version=3 WHERE subject=?")){statement.setObject(1,subject);statement.executeUpdate();}
                }finally{connection.commit();}
                assertThatThrownBy(()->callback.get(10,TimeUnit.SECONDS)).hasCauseInstanceOf(SecurityStateException.class);
            }
        }
        assertThat(count("session_authorized_clients")).isZero();
    }
    @Test void repeatedDenialsDeduplicateKnownJobsAndNeverInventBusinessEntry(){
        UUID subject=UUID.randomUUID();access.refresh(subject);login(subject,"original");response.set(state("epoch-a",SsoAccessState.Reason.DELETION_HELD,2));access.refresh(subject);access.refresh(subject);
        assertThat(count("token_revocation_jobs")).isOne();assertThat(count("session_authorized_clients")).isZero();assertThat(count("platform_profiles")).isZero();
    }
    @Test void queryDeadlineCrossedBeforeResponseCannotCommitDenialOrSecurityEffects(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var original=login(subject,"original");
        var delayed=new SsoAccessObservationService(s->{clock.advance(61);return state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2);},observations,ISSUER,new org.las.log.time.TimeAuthority(clock,()->clock.nanos),null);
        assertThatThrownBy(()->delayed.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);
        assertThat(sessions.isActive(original)).isTrue();assertThat(count("token_revocation_jobs")).isZero();assertThat(count("sso_login_subject_fences")).isZero();
        assertThat(observations.find(ISSUER,subject).orElseThrow().state().version()).isEqualTo(2);
        assertThat(jdbc.sql("SELECT security_effects_eligible FROM laslog.observed_sso_access WHERE issuer=:issuer AND subject=:subject").param("issuer",ISSUER).param("subject",subject).query(Boolean.class).single()).isFalse();
    }
    @Test void observationLockWaitCrossingDeadlineRollsBackDenialAndEverySecurityEffect() throws Exception {
        UUID subject=UUID.randomUUID();access.refresh(subject);var original=login(subject,"original");response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));
        try(var connection=POSTGRES.createConnection("")){
            connection.setAutoCommit(false);connection.createStatement().executeQuery("SELECT issuer FROM laslog.sso_access_epoch_barrier WHERE issuer='"+ISSUER+"' FOR UPDATE");
            try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor()){
                var query=executor.submit(()->access.refresh(subject));
                try{org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(5)).until(()->jdbc.sql("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE '%sso_access_epoch_barrier%FOR UPDATE%')").query(Boolean.class).single());
                    clock.advance(61);
                }finally{connection.commit();}
                assertThatThrownBy(()->query.get(10,TimeUnit.SECONDS)).hasCauseInstanceOf(SsoStateUnavailableException.class);
            }
        }
        assertThat(sessions.isActive(original)).isTrue();assertThat(count("token_revocation_jobs")).isZero();assertThat(count("sso_login_subject_fences")).isZero();
        assertThat(observations.find(ISSUER,subject).orElseThrow().state().version()).isEqualTo(2);
        access.refresh(subject);assertThat(sessions.isActive(original)).isFalse();assertThat(count("token_revocation_jobs")).isOne();
    }
    @Test void staleOrRetiredEpochResponseCannotEndNewEpochLogin(){
        UUID subject=UUID.randomUUID();access.refresh(subject);response.set(state("epoch-b",SsoAccessState.Reason.ACTIVE,1));assertThatThrownBy(()->access.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);
        access.reconcileEpoch(subject,observations.generation(ISSUER).generation(),"epoch-b");var current=login(subject,"current");
        response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,99));assertThatThrownBy(()->access.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);
        assertThat(sessions.isActive(current)).isTrue();assertThat(count("token_revocation_jobs")).isZero();
    }
    @Test void expiredAllowRetainsOrderingButCannotClearExistingSubjectFence(){
        UUID subject=UUID.randomUUID();access.refresh(subject);var original=login(subject,"original");response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));access.refresh(subject);
        var restored=state("epoch-a",SsoAccessState.Reason.ACTIVE,3);
        var queryStart=clock.instant();
        var delayed=new SsoAccessObservationService(s->{clock.advance(61);return restored;},observations,ISSUER,new org.las.log.time.TimeAuthority(clock,()->clock.nanos),null);
        assertThatThrownBy(()->delayed.refresh(subject)).isInstanceOf(SsoStateUnavailableException.class);
        clock.time=queryStart.plusSeconds(1); // UTC is back inside the expired response's original window.
        var watermark=observations.find(ISSUER,subject).orElseThrow();
        assertThat(watermark.state().version()).isEqualTo(3);
        assertThat(watermark.validUntil()).isEqualTo(queryStart.plusSeconds(60));
        assertThat(observations.isCurrent(watermark)).isFalse();
        assertThat(jdbc.sql("SELECT blocked FROM laslog.sso_login_subject_fences WHERE issuer=:issuer AND subject=:subject").param("issuer",ISSUER).param("subject",subject).query(Boolean.class).single()).isTrue();
        assertThatThrownBy(()->login(subject,"expired-restore")).isInstanceOf(SecurityStateException.class);
        response.set(restored);access.refresh(subject);assertThat(sessions.isActive(login(subject,"fresh-restore"))).isTrue();
        assertThat(sessions.isActive(original)).isFalse();
    }
    @Test void deadlineCrossedDuringSecurityAuditRollsBackEffectsThenRetainsOnlyWatermark() throws Exception {
        UUID subject=UUID.randomUUID();access.refresh(subject);var original=login(subject,"original");response.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));
        jdbc.sql("CREATE FUNCTION laslog.fixture_wait_security_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(190013); RETURN NEW; END; $$").update();
        jdbc.sql("CREATE TRIGGER fixture_wait_security_audit BEFORE INSERT ON laslog.platform_audit_events FOR EACH ROW WHEN (NEW.action='SSO_SECURITY_INVALIDATED') EXECUTE FUNCTION laslog.fixture_wait_security_audit()").update();
        try(var connection=POSTGRES.createConnection("")){
            connection.setAutoCommit(false);connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(190013)");
            try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor()){
                var query=executor.submit(()->access.refresh(subject));
                try{org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(5)).until(()->jdbc.sql("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND wait_event='advisory' AND query LIKE '%observed_sso_access%')").query(Boolean.class).single());clock.advance(61);}
                finally{connection.commit();}
                assertThatThrownBy(()->query.get(10,TimeUnit.SECONDS)).hasCauseInstanceOf(SsoStateUnavailableException.class);
            }
        }finally{jdbc.sql("DROP TRIGGER fixture_wait_security_audit ON laslog.platform_audit_events").update();jdbc.sql("DROP FUNCTION laslog.fixture_wait_security_audit()").update();}
        assertThat(sessions.isActive(original)).isTrue();assertThat(count("token_revocation_jobs")).isZero();assertThat(count("sso_login_subject_fences")).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM laslog.platform_audit_events WHERE action='SSO_SECURITY_INVALIDATED'").query(Long.class).single()).isZero();
        assertThat(observations.find(ISSUER,subject).orElseThrow().state().version()).isEqualTo(2);
    }
    @Test void fencedRuntimeRefusesMissingCheckpointAndIdentityOnlyEstablishment(){
        UUID subject=UUID.randomUUID();access.refresh(subject);
        assertThatThrownBy(()->accept(subject,"missing",null)).isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(()->sessions.establish("identity-only",ISSUER,subject,"sid",clock.instant().plusSeconds(3600),clock.instant().plusSeconds(7200))).isInstanceOf(SecurityStateException.class);
        assertThat(count("session_authorized_clients")).isZero();
    }
    @Test void actualV17UpgradeInvalidatesExistingDenialButPreservesAllowedLoginAndBusinessMembership() throws Exception {
        String database="sso_fence_upgrade_"+UUID.randomUUID().toString().replace("-","");
        try(var connection=POSTGRES.createConnection("")){connection.createStatement().execute("CREATE DATABASE "+database);}
        String url="jdbc:postgresql://"+POSTGRES.getHost()+":"+POSTGRES.getMappedPort(5432)+"/"+database;
        try{
            org.flywaydb.core.Flyway.configure().dataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()).target("17").load().migrate();
            var fixture=JdbcClient.create(new org.springframework.jdbc.datasource.DriverManagerDataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()));
            UUID subject=UUID.randomUUID(),allowed=UUID.randomUUID(),generation=UUID.randomUUID(),deniedLogin=UUID.randomUUID(),allowedLogin=UUID.randomUUID(),principal=UUID.randomUUID();
            fixture.sql("INSERT INTO laslog.sso_access_epoch_barrier VALUES(:issuer,'epoch-a',:generation,false)").param("issuer",ISSUER).param("generation",UUID.randomUUID()).update();
            fixture.sql("INSERT INTO laslog.observed_sso_access(issuer,subject,state_version,decision,reason,changed_at,query_id,query_started_at,valid_until,conflicted,state_epoch) VALUES(:issuer,:subject,2,'DENIED','ACCOUNT_FROZEN',now(),:query,now(),now()+interval '1 minute',false,'epoch-a')")
                    .param("issuer",ISSUER).param("subject",subject).param("query",UUID.randomUUID()).update();
            var originalObservation=fixture.sql("SELECT query_id,query_started_at,valid_until FROM laslog.observed_sso_access WHERE subject=:subject")
                    .param("subject",subject).query().singleRow();
            for(var row:List.of(Map.entry(deniedLogin,subject),Map.entry(allowedLogin,allowed))){
                fixture.sql("INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,http_session_digest,created_at,idle_expires_at,absolute_expires_at,state) VALUES(:login,:generation,:issuer,:subject,:digest,now(),now()+interval '1 hour',now()+interval '2 hours','ACTIVE')")
                        .param("login",row.getKey()).param("generation",generation).param("issuer",ISSUER).param("subject",row.getValue()).param("digest",row.getKey().equals(deniedLogin)?"a".repeat(64):"b".repeat(64)).update();
                fixture.sql("INSERT INTO laslog.session_authorized_clients(login_id,registration_id,process_generation,key_id,nonce,ciphertext) VALUES(:login,'fixture',:generation,'fixture',decode(repeat('00',12),'hex'),decode(repeat('00',17),'hex'))")
                        .param("login",row.getKey()).param("generation",generation).update();
            }
            fixture.sql("INSERT INTO laslog.platform_principals VALUES(:id,:issuer,:subject,false)").param("id",principal).param("issuer",ISSUER).param("subject",subject).update();
            fixture.sql("INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)").param("id",principal).update();
            org.flywaydb.core.Flyway.configure().dataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()).load().migrate();
            assertThat(fixture.sql("SELECT state FROM laslog.local_login_sessions WHERE login_id=:id").param("id",deniedLogin).query(String.class).single()).isEqualTo("ENDED");
            assertThat(fixture.sql("SELECT state FROM laslog.local_login_sessions WHERE login_id=:id").param("id",allowedLogin).query(String.class).single()).isEqualTo("ACTIVE");
            assertThat(fixture.sql("SELECT count(*) FROM laslog.token_revocation_jobs").query(Long.class).single()).isOne();
            assertThat(fixture.sql("SELECT member FROM laslog.platform_profiles WHERE principal_id=:id").param("id",principal).query(Boolean.class).single()).isTrue();
            assertThat(fixture.sql("SELECT event_id FROM laslog.platform_audit_events WHERE action='SSO_SECURITY_INVALIDATED'").query(UUID.class).single().version()).isEqualTo(7);
            assertThat(fixture.sql("SELECT query_id,query_started_at,valid_until FROM laslog.observed_sso_access WHERE subject=:subject")
                    .param("subject",subject).query().singleRow()).isEqualTo(originalObservation);
            long baseline=fixture.sql("SELECT issuance_order FROM laslog.observed_sso_access WHERE subject=:subject")
                    .param("subject",subject).query(Long.class).single();
            assertThat(fixture.sql("SELECT nextval('laslog.sso_access_issuance_order')").query(Long.class).single()).isGreaterThan(baseline);
            assertThat(fixture.sql("SELECT blocked FROM laslog.sso_login_subject_fences WHERE issuer=:issuer AND subject=:subject")
                    .param("issuer",ISSUER).param("subject",subject).query(Boolean.class).single()).isTrue();
        }finally{try(var connection=POSTGRES.createConnection("")){connection.createStatement().execute("DROP DATABASE "+database+" WITH (FORCE)");}}
    }
    private LocalLoginHandle login(UUID subject,String sid){return accept(subject,sid,fence.capture(ISSUER));}
    private LocalLoginHandle accept(UUID subject,String sid,InitialLoginFence.Checkpoint checkpoint){return sessions.establishInitial(UUID.randomUUID().toString(),ISSUER,subject,sid,clock.instant().plusSeconds(3600),clock.instant().plusSeconds(7200),"las-sso","fixture",tokens(sid),checkpoint);}
    private TokenSnapshot tokens(String value){return new TokenSnapshot(new TokenSnapshot.Token("access-"+value,clock.instant(),clock.instant().plusSeconds(3600)),new TokenSnapshot.Token("refresh-"+value,clock.instant(),clock.instant().plusSeconds(7200)),Set.of("openid"));}
    private void recent(LocalLoginHandle handle,UUID subject,String sid){var attempt=passwords.begin(handle,"/workspace");passwords.bind(handle,attempt.id(),"fixture-state");passwords.complete(handle,attempt.id(),"fixture-state",ISSUER,subject,sid,clock.instant());}
    private UUID claim(UUID subject,LocalLoginHandle login){UUID id=UUID.randomUUID();jdbc.sql("INSERT INTO laslog.platform_host_claims(claim_id,mode,state,issuer,created_at,expires_at,host_operator,key_id,secret_digest,subject,login_id,process_generation,bound_at,confirmed_at,host_receipt,activated_at,recovery_expires_at) VALUES(:id,'RECOVERY','ACTIVATED',:issuer,:time,:time+interval '10 minutes','fixture','fixture',repeat('a',64),:subject,:login,:generation,:time,:time,'fixture',:time,:time+interval '1 hour')")
            .param("id",id).param("issuer",ISSUER).param("time",clock.instant().atOffset(ZoneOffset.UTC)).param("subject",subject).param("login",login.loginId()).param("generation",login.processGeneration()).update();return id;}
    private UUID operation(UUID claim){UUID id=UUID.randomUUID();jdbc.sql("INSERT INTO laslog.platform_recovery_operations(operation_id,claim_id,action,state,reason,created_at) VALUES(:id,:claim,'CLOSE_RECOVERY','PREPARED','fixture',now())").param("id",id).param("claim",claim).update();return id;}
    private long count(String table){return jdbc.sql("SELECT count(*) FROM laslog."+table).query(Long.class).single();}
    private SsoAccessState state(String epoch,SsoAccessState.Reason reason,long version){return new SsoAccessState(epoch,reason==SsoAccessState.Reason.ACTIVE?SsoAccessState.Decision.ALLOWED:SsoAccessState.Decision.DENIED,reason,version,clock.instant());}
    private static final class MutableClock extends Clock {volatile Instant time=Instant.parse("2026-10-13T00:00:00Z");volatile long nanos;void advance(long seconds){time=time.plusSeconds(seconds);nanos+=seconds*1_000_000_000L;}@Override public ZoneId getZone(){return ZoneOffset.UTC;}@Override public Clock withZone(ZoneId zone){return this;}@Override public Instant instant(){return time;}}
}
