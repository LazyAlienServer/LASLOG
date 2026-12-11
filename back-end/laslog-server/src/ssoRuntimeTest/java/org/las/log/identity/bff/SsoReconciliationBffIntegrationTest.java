package org.las.log.identity.bff;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.*;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.*;
import org.springframework.security.oauth2.client.*;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.oidc.*;
import org.springframework.security.oauth2.core.oidc.user.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

/** Real bounded query HTTP + PG + BFF; OIDC/admin facts are explicit test fixtures. */
@SpringBootTest(classes=LasLogApplication.class,properties={
    "laslog.onboarding.enabled=true","laslog.bff.enabled=true","laslog.bff.public-origin=https://log.example","laslog.bff.issuer=https://auth.example",
    "laslog.bff.client-id=poll-fixture","laslog.bff.client-secret=fixture-only","laslog.bff.authorization-uri=https://auth.example/authorize",
    "laslog.bff.token-uri=https://auth.example/token","laslog.bff.jwk-set-uri=https://auth.example/jwks","laslog.bff.end-session-uri=https://auth.example/logout","laslog.bff.revocation-uri=https://auth.example/revoke",
    "laslog.bff.scopes=openid","laslog.bff.http-timeout=PT2S","laslog.bff.refresh-before-expiry=PT30S","laslog.bff.logout-state-ttl=PT60S","laslog.bff.worker-interval=PT5M","laslog.bff.worker-batch=2",
    "laslog.security-state.enabled=true","laslog.security-state.active-key-id=fixture","laslog.security-state.token-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "laslog.sso-session-adapters.enabled=true","laslog.sso-session-adapters.idle-lifetime=PT600S","laslog.sso-session-adapters.absolute-lifetime=PT1200S",
    "laslog.sso-refresh.enabled=true","laslog.sso-refresh.timeout=PT2S","laslog.sso-backchannel.enabled=true","laslog.sso-backchannel.lease=PT5S","laslog.sso-backchannel.replay-retention=PT1200S","laslog.sso-backchannel.sid-retention=PT1380S",
    "laslog.sso-revocation.enabled=true","laslog.sso-revocation.timeout=PT2S","laslog.sso-revocation.lease=PT5S","laslog.sso-revocation.max-attempts=3","laslog.sso-revocation.backoff=PT2S","laslog.sso-revocation.max-backoff=PT8S","laslog.sso-revocation.receipt-retention=PT30S","laslog.sso-revocation.failed-secret-retention=PT10S","laslog.sso-revocation.cleanup-batch=10",
    "laslog.sso-access.enabled=true","laslog.sso-access.issuer=https://auth.example","laslog.sso-access.client-id=query-fixture","laslog.sso-access.client-secret=fixture-only","laslog.sso-access.timeout=PT2S",
    "laslog.sso-reconciliation.enabled=true","laslog.sso-reconciliation.max-active=100","laslog.sso-reconciliation.max-known=1000",
    "laslog.sso-reconciliation.active-interval=PT15S","laslog.sso-reconciliation.inactive-interval=PT20H","laslog.sso-reconciliation.tick-interval=PT1S",
    "laslog.sso-reconciliation.active-workers=12","laslog.sso-reconciliation.inactive-workers=1","laslog.sso-reconciliation.active-queries-per-second=8","laslog.sso-reconciliation.inactive-queries-per-second=1","laslog.sso-reconciliation.foreground-queries-per-second=3","laslog.sso-reconciliation.max-query-concurrency=16",
    "laslog.sso-reconciliation.application-reserve=PT1S","laslog.sso-reconciliation.margin=PT4S","laslog.sso-reconciliation.lease=PT10S","laslog.sso-reconciliation.backoff=PT1S","laslog.sso-reconciliation.max-backoff=PT30S"
})
@AutoConfigureMockMvc @Testcontainers(disabledWithoutDocker=true)
class SsoReconciliationBffIntegrationTest {
    @DynamicPropertySource static void suppression(DynamicPropertyRegistry values){org.las.log.platform.deletion.IndependentLedgerFixture.configure(POSTGRES,values);}
    @Container @ServiceConnection static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:18.4-alpine");
    static final HttpServer QUERY;static final AtomicInteger HTTP_STATUS=new AtomicInteger(200),CALLS=new AtomicInteger();
    static {try{QUERY=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);QUERY.createContext("/internal/v1/principals/",exchange->{
        CALLS.incrementAndGet();String subject=exchange.getRequestURI().getPath().split("/")[4];int status=HTTP_STATUS.get();
        if(status==429)exchange.getResponseHeaders().set("Retry-After","5");
        byte[] body=("{\"issuer\":\"https://auth.example\",\"subject\":\""+subject+"\",\"decision\":\"ALLOWED\",\"reason\":\"ACTIVE\",\"stateEpoch\":\"poll-bff-epoch\",\"stateVersion\":1,\"changedAt\":\"2026-10-13T00:00:00Z\"}").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(status,body.length);try(var output=exchange.getResponseBody()){output.write(body);}
    });QUERY.start();}catch(Exception failure){throw new ExceptionInInitializerError(failure);}}
    @DynamicPropertySource static void query(DynamicPropertyRegistry values){values.add("laslog.sso-access.query-base-uri",()->"http://127.0.0.1:"+QUERY.getAddress().getPort());}
    @Autowired JdbcClient jdbc;@Autowired MockMvc mvc;@Autowired SsoReconciliationService polling;@Autowired SsoReconciliationScheduler scheduler;
    @Autowired SsoAccessObservationService access;@Autowired CustodyAuthorizedClientRepository clients;@Autowired ClientRegistrationRepository registrations;
    @BeforeEach void reset() throws Exception {scheduler.stop();Thread.sleep(1100);HTTP_STATUS.set(200);CALLS.set(0);
        String projectTables="laslog.announcements,laslog.announcement_acknowledgements,laslog.announcement_draft_files,laslog.announcement_drafts,laslog.announcement_files,laslog.announcement_revision_files,laslog.announcement_revisions,laslog.polls,laslog.poll_ballot_choices,laslog.poll_ballots,laslog.poll_deidentified_audit_ballots,laslog.poll_deidentified_audit_choices,laslog.poll_deidentified_ballots,laslog.poll_deidentified_choices,laslog.poll_files,laslog.poll_options,laslog.work_file_uses,laslog.work_attributions,laslog.work_attribution_requests,laslog.work_files,laslog.works,laslog.projects,laslog.project_memberships,laslog.project_owners,laslog.project_administrator_capabilities,laslog.project_administrator_assignments,laslog.project_roles,laslog.project_role_capabilities,laslog.project_role_assignments,laslog.project_member_invitations,laslog.project_changes,laslog.project_operation_keys,laslog.project_operations,laslog.project_trusted_deleted_subjects,laslog.project_owner_proposals,laslog.project_owner_responses,laslog.project_creation_restrictions,laslog.project_creation_restriction_events,laslog.project_visibility_events,laslog.project_deletion_requests,laslog.project_deletion_tombstones,laslog.project_suppression_roots,laslog.project_purge_context,laslog.project_retention_context,laslog.project_owner_consent_evidence,";
        jdbc.sql("TRUNCATE "+projectTables+"laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.gateway_game_connections,laslog.minecraft_identity_links,laslog.gateway_server_scopes,laslog.notification_preferences,laslog.whitelist_reminder_deliveries,laslog.whitelist_reminder_scopes,laslog.member_invitation_entitlements,laslog.member_invitation_servers,laslog.member_invitation_seals,laslog.server_appeal_receipts,laslog.server_ban_receipts,laslog.server_ban_appeals,laslog.server_bans,laslog.whitelist_renewal_outcomes,laslog.whitelist_entitlement_extensions,laslog.whitelist_cooldown_override_sources,laslog.whitelist_cooldown_overrides,"+
                "laslog.profile_avatars,laslog.profile_contacts,laslog.profile_handle_claims,laslog.invitation_deferred_server_consents,laslog.invitation_deferred_bundles,"+
                "laslog.whitelist_direct_grant_receipts,laslog.whitelist_direct_grants,laslog.whitelist_entitlement_endings,laslog.whitelist_entitlement_changes,laslog.whitelist_application_reviews,laslog.whitelist_entitlements,laslog.whitelist_submission_receipts,laslog.whitelist_applications,laslog.server_rule_acceptances,laslog.server_administrator_changes,laslog.server_administrator_assignments,laslog.server_resource_links,laslog.server_creation_receipts,laslog.server_rule_revisions,laslog.managed_servers,laslog.sso_reconciliation_tasks,laslog.sso_query_cooldowns,laslog.platform_notifications,laslog.platform_notification_outbox,laslog.platform_audit_events,laslog.platform_recovery_operations,laslog.platform_host_claims,laslog.platform_host_security_audit,laslog.platform_administrators,laslog.platform_profiles,laslog.platform_principals,laslog.onboarding_invitations,laslog.invitation_redemptions,laslog.invitation_issue_receipts,laslog.invitation_assignment_sources,laslog.invitation_grant_snapshots,laslog.visitor_access_assignments,laslog.visitor_assignment_changes,laslog.local_password_reauthentication,laslog.session_authorized_clients,laslog.session_token_refresh_intents,laslog.local_login_sessions,laslog.session_refresh_result_receipts,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_session_logout_guards,laslog.observed_sso_access,laslog.sso_access_epoch_barrier,laslog.sso_retired_access_epochs,laslog.sso_deleted_principals,laslog.sso_login_subject_fences,laslog.sso_login_security_revisions").update();
        jdbc.sql("UPDATE laslog.sso_reconciliation_workers SET last_discovered_at=NULL,capacity_exceeded=false").update();}
    @AfterEach void stopWorkers(){scheduler.stop();}
    @AfterAll static void stop(){QUERY.stop(0);}
    @Test void aggregateStatusRequiresCurrentOrdinaryAdministratorAndNeverDisclosesSubjects() throws Exception {
        mvc.perform(get("/api/v1/admin/sso-reconciliation/status")).andExpect(status().isUnauthorized());
        var visitor=login(false);mvc.perform(get("/api/v1/admin/sso-reconciliation/status").session(visitor)).andExpect(status().isForbidden());
        var admin=login(true);polling.discover();var result=mvc.perform(get("/api/v1/admin/sso-reconciliation/status").session(admin)).andExpect(status().isOk())
            .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.data.active").value("2")).andExpect(jsonPath("$.data.capacityExceeded").value(false)).andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("fixture-access","actor_subject","\"subject\"","\"allowed\"");
        mvc.perform(post("/api/v1/admin/sso-reconciliation/status").session(admin)).andExpect(status().isForbidden());
    }
    @Test void suspendedAdministratorCannotReadOperationalStatus() throws Exception {var admin=login(true);jdbc.sql("UPDATE laslog.platform_profiles SET suspended=true").update();
        mvc.perform(get("/api/v1/admin/sso-reconciliation/status").session(admin)).andExpect(status().isForbidden());}
    @Test void real429CooldownIsSharedByBackgroundAndForegroundAndRemainsUnavailability() throws Exception {
        UUID subject=UUID.randomUUID();jdbc.sql("INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:subject,false)").param("id",UUID.randomUUID()).param("subject",subject).update();polling.discover();
        // A deliberately due fixture must not depend on PostgreSQL and JVM clock equality at the microsecond boundary.
        jdbc.sql("UPDATE laslog.sso_reconciliation_tasks SET next_at=:due").param("due",Instant.now().minusSeconds(1).atOffset(ZoneOffset.UTC)).update();
        assertThat(jdbc.sql("SELECT count(*) FROM laslog.sso_reconciliation_tasks WHERE NOT active AND state='READY'").query(Long.class).single()).isOne();
        HTTP_STATUS.set(429);assertThat(polling.runOne(false)).isTrue();int before=CALLS.get();
        assertThat(polling.status().rateLimited()).isTrue();assertThat(polling.status().unavailable()).isEqualTo("1");
        assertThatThrownBy(()->access.refresh(UUID.randomUUID())).isInstanceOfSatisfying(SsoStateUnavailableException.class,error->assertThat(error.kind()).isEqualTo(SsoStateUnavailableException.Kind.RATE_LIMITED));
        assertThat(CALLS).hasValue(before);assertThat(jdbc.sql("SELECT count(*) FROM laslog.sso_login_subject_fences").query(Long.class).single()).isZero();
    }
    @Test void realHttpDispatcherRefreshesHundredActiveAmongThousandKnownWithinSixtySecondsAndMakesInactiveProgress() throws Exception {
        var subjects=new ArrayList<UUID>();for(int i=0;i<1000;i++){UUID subject=UUID.randomUUID();subjects.add(subject);jdbc.sql("INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:subject,false)").param("id",UUID.randomUUID()).param("subject",subject).update();
            if(i<100)jdbc.sql("INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,http_session_digest,created_at,idle_expires_at,absolute_expires_at,state) SELECT :id,generation,'https://auth.example',:subject,:digest,now(),now()+interval '10 minutes',now()+interval '20 minutes','ACTIVE' FROM laslog.bff_process_generation WHERE singleton")
                .param("id",UUID.randomUUID()).param("subject",subject).param("digest",String.format("%064x",i+1)).update();}
        Instant started=Instant.now();polling.discover();UUID inactive=subjects.get(100);
        jdbc.sql("UPDATE laslog.sso_reconciliation_tasks SET next_at=now() WHERE subject=:subject").param("subject",inactive).update();
        scheduler.start();org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(55)).until(()->jdbc.sql("SELECT count(*) FROM laslog.sso_reconciliation_tasks WHERE active AND last_succeeded_at IS NOT NULL").query(Long.class).single()==100);
        Duration elapsed=Duration.between(started,Instant.now());assertThat(elapsed).isLessThan(Duration.ofSeconds(60));
        assertThat(jdbc.sql("SELECT last_succeeded_at IS NOT NULL FROM laslog.sso_reconciliation_tasks WHERE subject=:subject").param("subject",inactive).query(Boolean.class).single()).isTrue();
        assertThat(polling.status().capacityExceeded()).isFalse();assertThat(polling.status().overdueActive()).isEqualTo("0");
        System.out.println("W06-B local HTTP/PG fixture:100 active/1000 known refreshed in "+elapsed.toMillis()+"ms; no deployed SSO/game capacity claim");
    }
    private MockHttpSession login(boolean admin){UUID subject=UUID.randomUUID();Instant now=Instant.now();var token=new OidcIdToken("fixture-id",now,now.plusSeconds(900),Map.of("iss","https://auth.example","sub",subject.toString(),"sid","sid-"+subject,"aud",List.of("poll-fixture")));
        var user=new DefaultOidcUser(Set.of(new OidcUserAuthority(token)),token,"sub");var auth=new OAuth2AuthenticationToken(user,user.getAuthorities(),"las-sso");var session=new MockHttpSession();var request=new MockHttpServletRequest();request.setSession(session);
        clients.verifiedInitialCheckpoint(request,clients.captureInitialLogin("https://auth.example"));clients.saveAuthorizedClient(new OAuth2AuthorizedClient(registrations.findByRegistrationId("las-sso"),subject.toString(),new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,"fixture-access",now,now.plusSeconds(900),Set.of("openid"))),auth,request,new MockHttpServletResponse());
        var context=org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();context.setAuthentication(auth);session.setAttribute("SPRING_SECURITY_CONTEXT",context);
        if(admin){UUID id=UUID.randomUUID();jdbc.sql("INSERT INTO laslog.platform_principals VALUES(:id,'https://auth.example',:subject,false)").param("id",id).param("subject",subject).update();jdbc.sql("INSERT INTO laslog.platform_profiles(principal_id,entered_at,member) VALUES(:id,now(),true)").param("id",id).update();org.las.log.test.PeopleFixtures.ready(jdbc,id);jdbc.sql("INSERT INTO laslog.platform_administrators VALUES(:id,true,now())").param("id",id).update();}return session;
    }
}
