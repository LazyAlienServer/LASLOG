package org.las.log.identity.bff;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.*;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.json.JsonMapper;

/** Actual signed Code callback + SDK + PG, still a local protocol/identity fixture. */
@SpringBootTest(classes={LasLogApplication.class,SsoFenceBffIntegrationTest.QueryFixture.class},
        webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "laslog.onboarding.enabled=true","laslog.bff.enabled=true","laslog.bff.public-origin=https://log.example",
        "laslog.bff.client-id=fence-fixture","laslog.bff.client-secret=fixture-only-secret","laslog.bff.scopes=openid","laslog.bff.allow-loopback-http=true",
        "laslog.bff.http-timeout=PT2S","laslog.bff.refresh-before-expiry=PT30S","laslog.bff.logout-state-ttl=PT60S","laslog.bff.worker-interval=PT5M","laslog.bff.worker-batch=2",
        "laslog.security-state.enabled=true","laslog.security-state.active-key-id=fixture","laslog.security-state.token-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "laslog.sso-session-adapters.enabled=true","laslog.sso-session-adapters.idle-lifetime=PT60S","laslog.sso-session-adapters.absolute-lifetime=PT180S",
        "laslog.sso-refresh.enabled=true","laslog.sso-refresh.timeout=PT2S","laslog.sso-backchannel.enabled=true","laslog.sso-backchannel.lease=PT5S",
        "laslog.sso-backchannel.replay-retention=PT180S","laslog.sso-backchannel.sid-retention=PT360S","laslog.sso-revocation.enabled=true",
        "laslog.sso-revocation.timeout=PT2S","laslog.sso-revocation.lease=PT5S","laslog.sso-revocation.max-attempts=3","laslog.sso-revocation.backoff=PT2S","laslog.sso-revocation.max-backoff=PT8S",
        "laslog.sso-revocation.receipt-retention=PT30S","laslog.sso-revocation.failed-secret-retention=PT10S","laslog.sso-revocation.cleanup-batch=10"})
@AutoConfigureMockMvc @Testcontainers(disabledWithoutDocker=true)
class SsoFenceBffIntegrationTest {
    @DynamicPropertySource static void suppression(DynamicPropertyRegistry values){org.las.log.platform.deletion.IndependentLedgerFixture.configure(POSTGRES,values);}
    @Container @ServiceConnection static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:18.4-alpine");
    static final RSAKey KEY;static final HttpServer OP;static final String ISSUER;static final UUID SUBJECT=UUID.randomUUID();
    static final Map<String,String> NONCES=new java.util.concurrent.ConcurrentHashMap<>();
    static volatile java.util.concurrent.CountDownLatch tokenEntered,tokenRelease;
    static {
        try{KEY=new RSAKeyGenerator(2048).keyID("fixture").generate();OP=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);ISSUER="http://127.0.0.1:"+OP.getAddress().getPort();
            OP.createContext("/jwks",exchange->{byte[] body=new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();});
            OP.createContext("/token",exchange->{try{
                var entered=tokenEntered;var release=tokenRelease;if(entered!=null){entered.countDown();if(!release.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("fixture token wait timed out");}
                var params=BffRuntimeIntegrationTest.query(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));var now=Instant.now();
                var claims=new JWTClaimsSet.Builder().issuer(ISSUER).subject(SUBJECT.toString()).audience("fence-fixture").issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(900)))
                        .claim("sid",UUID.randomUUID().toString()).claim("nonce",NONCES.get(params.get("code"))).build();
                var signed=new com.nimbusds.jwt.SignedJWT(new com.nimbusds.jose.JWSHeader.Builder(com.nimbusds.jose.JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(),claims);signed.sign(new com.nimbusds.jose.crypto.RSASSASigner(KEY));
                byte[] body=("{\"access_token\":\"fixture-access-"+UUID.randomUUID()+"\",\"token_type\":\"Bearer\",\"expires_in\":900,\"scope\":\"openid\",\"id_token\":\""+signed.serialize()+"\"}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);
            }catch(Exception failure){throw new RuntimeException(failure);}finally{exchange.close();}});
            OP.createContext("/revoke",exchange->{exchange.sendResponseHeaders(200,-1);exchange.close();});OP.start();
        }catch(Exception failure){throw new ExceptionInInitializerError(failure);}
    }
    @DynamicPropertySource static void policy(DynamicPropertyRegistry values){values.add("laslog.bff.issuer",()->ISSUER);values.add("laslog.bff.authorization-uri",()->ISSUER+"/authorize");values.add("laslog.bff.token-uri",()->ISSUER+"/token");values.add("laslog.bff.jwk-set-uri",()->ISSUER+"/jwks");values.add("laslog.bff.end-session-uri",()->ISSUER+"/logout");values.add("laslog.bff.revocation-uri",()->ISSUER+"/revoke");}
    @Autowired MockMvc mvc;@Autowired JdbcClient jdbc;@Autowired QueryFixture query;@Autowired SsoAccessObservationService access;
    @Autowired JdbcSsoAccessObservationRepository observations;@Autowired CustodyAuthorizedClientRepository clients;@Autowired org.springframework.context.ApplicationContext context;
    @LocalServerPort int port;
    @BeforeEach void reset(){clients.invalidateEndedBindings(100);
        jdbc.sql("TRUNCATE laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_logout_replay,laslog.oidc_session_logout_guards,laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions,laslog.observed_sso_access,laslog.sso_retired_access_epochs,laslog.sso_access_epoch_barrier,laslog.sso_deleted_principals,laslog.sso_login_subject_fences,laslog.sso_login_security_revisions,laslog.platform_audit_events,laslog.platform_notification_outbox,laslog.platform_notifications").update();
        query.state.set(new SsoAccessState("epoch-a",SsoAccessState.Decision.ALLOWED,SsoAccessState.Reason.ACTIVE,1,Instant.parse("2026-10-13T00:00:00Z")));NONCES.clear();tokenEntered=null;tokenRelease=null;
    }
    @AfterAll static void stop(){OP.stop(0);}
    @Test void loginInitiationReportsUnavailableBeforeRedirectingToSso() throws Exception {
        access.refresh(SUBJECT);
        query.state.set(state("epoch-b",SsoAccessState.Reason.ACTIVE,1));
        assertThatThrownBy(() -> access.refresh(SUBJECT)).isInstanceOf(SsoStateUnavailableException.class);

        String base = "http://127.0.0.1:" + port;
        var authorization = HttpRequest.newBuilder(URI.create(base + "/oauth2/authorization/las-sso?returnTo=%2Fworkspace"))
                .timeout(Duration.ofSeconds(5)).GET().build();
        var json = JsonMapper.builder().build();
        try (var http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()) {
            var unavailable = http.send(authorization, HttpResponse.BodyHandlers.ofString());
            assertThat(unavailable.statusCode()).isEqualTo(503);
            assertThat(unavailable.headers().firstValue("Location")).isEmpty();
            assertThat(unavailable.headers().firstValue("Cache-Control")).contains("no-store");
            assertThat(json.readTree(unavailable.body()).path("error").path("code").stringValue())
                    .isEqualTo("AUTHENTICATION_STATE_UNAVAILABLE");

            var anonymous = http.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/entry-state"))
                    .timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertThat(anonymous.statusCode()).isEqualTo(401);
            assertThat(json.readTree(anonymous.body()).path("error").path("code").stringValue()).isEqualTo("AUTHENTICATION_REQUIRED");

            access.reconcileEpoch(SUBJECT,observations.generation(ISSUER).generation(),"epoch-b");
            var available = http.send(authorization, HttpResponse.BodyHandlers.ofString());
            assertThat(available.statusCode()).isEqualTo(302);
            assertThat(available.headers().firstValue("Location").orElseThrow()).startsWith(ISSUER + "/authorize?");
        }
    }
    @Test void verifiedSubjectDenialEndsTwoBrowsersAndFiniteCleanupInvalidatesContainers() throws Exception {
        var one=login();var two=login();query.state.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));access.refresh(SUBJECT);
        assertThat(count("session_authorized_clients")).isZero();assertThat(count("token_revocation_jobs")).isEqualTo(2);
        for(int i=0;i<10 && (!one.isInvalid() || !two.isInvalid());i++)clients.invalidateEndedBindings(2);
        assertThat(one.isInvalid()).isTrue();assertThat(two.isInvalid()).isTrue();
    }
    @Test void initialCodeStartedBeforeDenialCannotAcceptAfterRestorationButFreshCodeCan() throws Exception {
        access.refresh(SUBJECT);var pending=authorize();query.state.set(state("epoch-a",SsoAccessState.Reason.DELETION_PENDING,2));access.refresh(SUBJECT);
        query.state.set(state("epoch-a",SsoAccessState.Reason.ACTIVE,3));access.refresh(SUBJECT);
        assertThat(callback(pending).getResponse().getStatus()).isBetween(400,599);assertThat(count("session_authorized_clients")).isZero();assertThat(count("token_revocation_tasks")).isOne();
        assertThat(login().isInvalid()).isFalse();assertThat(count("session_authorized_clients")).isOne();
    }
    @Test void epochBlockAndReconcileRejectPreEpochSignedCallback() throws Exception {
        access.refresh(SUBJECT);var pending=authorize();query.state.set(state("epoch-b",SsoAccessState.Reason.ACTIVE,1));assertThatThrownBy(()->access.refresh(SUBJECT)).isInstanceOf(SsoStateUnavailableException.class);
        access.reconcileEpoch(SUBJECT,observations.generation(ISSUER).generation(),"epoch-b");assertThat(callback(pending).getResponse().getStatus()).isBetween(400,599);
        assertThat(count("session_authorized_clients")).isZero();assertThat(login().isInvalid()).isFalse();
    }
    @Test void normalUnenteredSignedCallbackCapturesFenceWithoutManufacturingProfile() throws Exception {
        var login=login();mvc.perform(get("/api/v1/entry-state").session(login)).andExpect(status().isOk()).andExpect(jsonPath("$.data.relationship").value("UNENTERED"));
        assertThat(count("platform_profiles")).isZero();assertThat(count("platform_administrators")).isZero();
    }
    @Test void physicalInvalidationFailureRetriesWithoutReopeningDurableSecurity() throws Exception {
        var pending=authorize(new RetrySession());var login=(RetrySession)callback(pending).getRequest().getSession(false);login.fail=true;
        query.state.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));access.refresh(SUBJECT);
        assertThatThrownBy(()->clients.invalidateEndedBindings(100)).isInstanceOf(org.las.log.identity.session.SecurityStateException.class);
        assertThat(count("session_authorized_clients")).isZero();assertThat(login.isInvalid()).isFalse();login.fail=false;
        for(int i=0;i<10 && !login.isInvalid();i++)clients.invalidateEndedBindings(2);assertThat(login.isInvalid()).isTrue();
    }
    @Test void subjectDenialDuringActualTokenExchangeCannotReopenLoginAfterRestoration() throws Exception {
        access.refresh(SUBJECT);var pending=authorize();
        var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);tokenEntered=entered;tokenRelease=release;
        try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor()){
            var result=executor.submit(()->callback(pending));
            try{assertThat(entered.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                query.state.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));access.refresh(SUBJECT);
                query.state.set(state("epoch-a",SsoAccessState.Reason.ACTIVE,3));access.refresh(SUBJECT);
            }finally{release.countDown();}
            assertThat(result.get(5,java.util.concurrent.TimeUnit.SECONDS).getResponse().getStatus()).isBetween(400,599);
        }finally{release.countDown();tokenEntered=null;tokenRelease=null;}
        assertThat(count("session_authorized_clients")).isZero();assertThat(count("token_revocation_tasks")).isOne();
        assertThat(login().isInvalid()).isFalse();assertThat(count("session_authorized_clients")).isOne();
    }
    @Test void newSignedLoginCanQueryRestorationWithoutAnAlreadyAuthenticatedBrowser() throws Exception {
        var old=login();query.state.set(state("epoch-a",SsoAccessState.Reason.ACCOUNT_FROZEN,2));access.refresh(SUBJECT);
        query.state.set(state("epoch-a",SsoAccessState.Reason.ACTIVE,3));
        jdbc.sql("UPDATE laslog.observed_sso_access SET query_started_at=query_started_at-interval '61 seconds',valid_until=valid_until-interval '61 seconds' WHERE issuer=:issuer AND subject=:subject")
                .param("issuer",ISSUER).param("subject",SUBJECT).update();
        var restored=login();assertThat(restored.isInvalid()).isFalse();assertThat(count("session_authorized_clients")).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM laslog.local_login_sessions WHERE state='ENDED'").query(Long.class).single()).isOne();
        for(int i=0;i<10 && !old.isInvalid();i++)clients.invalidateEndedBindings(2);assertThat(old.isInvalid()).isTrue();
    }
    private SsoAccessState state(String epoch,SsoAccessState.Reason reason,long version){return new SsoAccessState(epoch,reason==SsoAccessState.Reason.ACTIVE?SsoAccessState.Decision.ALLOWED:SsoAccessState.Decision.DENIED,reason,version,Instant.now());}
    private MockHttpSession login() throws Exception {var result=callback(authorize());assertThat(result.getResponse().getStatus()).isEqualTo(302);return (MockHttpSession)result.getRequest().getSession(false);}
    private Pending authorize() throws Exception{return authorize(new RetrySession());}
    private Pending authorize(MockHttpSession session) throws Exception {var result=mvc.perform(get("/oauth2/authorization/las-sso").session(session)).andExpect(status().is3xxRedirection()).andReturn();
        var params=BffRuntimeIntegrationTest.query(URI.create(result.getResponse().getHeader("Location")).getRawQuery());String code=UUID.randomUUID().toString();NONCES.put(code,params.get("nonce"));return new Pending(session,params.get("state"),code);}
    private org.springframework.test.web.servlet.MvcResult callback(Pending pending) throws Exception {return mvc.perform(get("/login/oauth2/code/las-sso").session(pending.session).param("state",pending.state).param("code",pending.code)).andReturn();}
    private long count(String table){return jdbc.sql("SELECT count(*) FROM laslog."+table).query(Long.class).single();}
    record Pending(MockHttpSession session,String state,String code){}
    private final class RetrySession extends MockHttpSession {boolean fail;@Override public void invalidate(){if(fail)throw new IllegalStateException("fixture-container-failure");super.invalidate();}
        @Override public String changeSessionId(){String old=getId();String next=super.changeSessionId();var registration=(org.springframework.boot.web.servlet.ServletListenerRegistrationBean<?>)context.getBean("lasSsoSessionLifecycleListener");((jakarta.servlet.http.HttpSessionIdListener)registration.getListener()).sessionIdChanged(new jakarta.servlet.http.HttpSessionEvent(this),old);return next;}}
    @TestConfiguration(proxyBeanMethods=false) static class QueryFixture {
        final AtomicReference<SsoAccessState> state=new AtomicReference<>();
        @Bean SsoAccessProperties policy(){return new SsoAccessProperties(true,ISSUER,URI.create(ISSUER),"fixture","fixture",Duration.ofSeconds(2));}
        @Bean SsoAccessObservationService access(JdbcSsoAccessObservationRepository repository){return new SsoAccessObservationService(subject->state.get(),repository,ISSUER,new org.las.log.time.TimeAuthority(Clock.systemUTC(),System::nanoTime),null);}
    }
}
