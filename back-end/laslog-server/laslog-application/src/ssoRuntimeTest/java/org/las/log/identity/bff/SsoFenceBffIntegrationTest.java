package org.las.log.identity.bff;

import static org.assertj.core.api.Assertions.*;
import static org.las.log.identity.bff.OidcTestSupport.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.Isolated;
import org.las.log.LasLogApplication;
import org.las.log.identity.access.*;
import org.las.log.identity.c2.FormalStreamStore;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.json.JsonMapper;

/** Actual signed Code callback, C2 SDK and PG with a controlled upstream eligibility response. */
@SpringBootTest(
        classes = {
            LasLogApplication.class,
            SsoFenceBffIntegrationTest.QueryFixture.class,
            OidcTestSupport.PublicAuthority.class
        },
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "laslog.onboarding.enabled=true",
            "laslog.sso.enabled=true",
            "laslog.sso.client-secret=fixture-only-secret",
            "laslog.sso.scopes=openid",
            "laslog.sso.http-timeout=PT2S",
            "laslog.sso.logout-state-ttl=PT60S",
            "laslog.sso.worker-interval=PT5M",
            "laslog.sso.worker-batch=2",
            "laslog.sso.security-state.enabled=true",
            "laslog.sso.security-state.active-key-id=fixture",
            "laslog.sso.security-state.token-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.sso.backchannel.enabled=true",
            "laslog.sso.backchannel.replay-retention=PT180S",
            "laslog.sso.revocation.enabled=true",
            "laslog.sso.revocation.timeout=PT2S",
            "laslog.sso.revocation.lease=PT5S",
            "laslog.sso.revocation.max-attempts=3",
            "laslog.sso.revocation.backoff=PT2S",
            "laslog.sso.revocation.max-backoff=PT8S",
            "laslog.sso.revocation.receipt-retention=PT30S",
            "laslog.sso.revocation.failed-secret-retention=PT10S",
            "laslog.sso.revocation.cleanup-batch=10"
        })
@AutoConfigureMockMvc
@Isolated("The real outbound clients share the default JSSE context during this fixture")
@DirtiesContext
@Testcontainers(disabledWithoutDocker = true)
class SsoFenceBffIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    private static final String CLIENT = "fence-fixture";
    private static final UUID SUBJECT = UUID.randomUUID();
    private static final Map<String, Grant> CODES = new java.util.concurrent.ConcurrentHashMap<>();
    private static LoopbackTls tls;
    private static String issuer;
    private static volatile java.util.concurrent.CountDownLatch tokenEntered, tokenRelease;

    @DynamicPropertySource
    static void policy(DynamicPropertyRegistry values) throws Exception {
        org.las.log.platform.deletion.IndependentLedgerFixture.configure(POSTGRES, values);
        RSAKey key = new RSAKeyGenerator(2048).keyID("fixture").generate();
        tls = new LoopbackTls();
        try {
            issuer = tls.origin();
            var op = tls.server();
            op.createContext(
                    "/jwks",
                    exchange -> {
                        try {
                            byte[] body =
                                    new JWKSet(key.toPublicJWK())
                                            .toString()
                                            .getBytes(StandardCharsets.UTF_8);
                            exchange.getResponseHeaders().set("Content-Type", "application/json");
                            exchange.sendResponseHeaders(200, body.length);
                            exchange.getResponseBody().write(body);
                        } finally {
                            exchange.close();
                        }
                    });
            op.createContext(
                    "/token",
                    exchange -> {
                        try {
                            var params =
                                    OidcTestSupport.query(
                                            new String(
                                                    exchange.getRequestBody().readAllBytes(),
                                                    StandardCharsets.UTF_8));
                            var grant = CODES.remove(params.get("code"));
                            var claims =
                                    OidcTestSupport.independentClaims(
                                                    issuer,
                                                    SUBJECT,
                                                    CLIENT,
                                                    grant.sid(),
                                                    grant.epoch(),
                                                    Instant.now())
                                            .claim("nonce", grant.nonce())
                                            .build();
                            String idToken = OidcTestSupport.signed(key, claims, "JWT");
                            byte[] body =
                                    ("{\"access_token\":\"fixture-access-"
                                                    + params.get("code")
                                                    + "\",\"token_type\":\"Bearer\",\"expires_in\":900,\"scope\":\"openid\",\"id_token\":\""
                                                    + idToken
                                                    + "\"}")
                                            .getBytes(StandardCharsets.UTF_8);
                            var entered = tokenEntered;
                            var release = tokenRelease;
                            if (entered != null) {
                                entered.countDown();
                                if (!release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                                    throw new IllegalStateException("fixture token wait timed out");
                            }
                            exchange.getResponseHeaders().set("Content-Type", "application/json");
                            exchange.sendResponseHeaders(200, body.length);
                            exchange.getResponseBody().write(body);
                        } catch (Exception failure) {
                            exchange.sendResponseHeaders(500, -1);
                        } finally {
                            exchange.close();
                        }
                    });
            op.createContext(
                    "/revoke",
                    exchange -> {
                        exchange.sendResponseHeaders(200, -1);
                        exchange.close();
                    });
            tls.start();
            OidcTestSupport.configureProtocol(values, tls, CLIENT, "epoch-a");
        } catch (Exception failure) {
            tls.close();
            throw failure;
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired QueryFixture query;
    @Autowired SsoAccessObservationService access;
    @Autowired JdbcSsoAccessObservationRepository observations;
    @Autowired CustodyAuthorizedClientRepository clients;
    @Autowired org.springframework.context.ApplicationContext context;
    @Autowired FormalStreamStore stream;

    // Only the background transport is isolated; admission checks real committed PostgreSQL state.
    @MockitoBean(name = "formalStreamWorker", enforceOverride = true)
    SmartLifecycle formalStreamWorker;

    @LocalServerPort int port;

    @BeforeEach
    void reset() {
        jdbc.sql(
                        "TRUNCATE laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,"
                                + "laslog.oidc_logout_replay,laslog.oidc_session_logout_guards,laslog.session_refresh_result_receipts,"
                                + "laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions,"
                                + "laslog.observed_sso_access,laslog.sso_retired_access_epochs,laslog.sso_access_epoch_barrier,"
                                + "laslog.sso_deleted_principals,laslog.sso_login_subject_fences,laslog.sso_login_security_revisions,"
                                + "laslog.platform_audit_events,laslog.platform_notification_outbox,laslog.platform_notifications")
                .update();
        installFixturePrefix("epoch-a");
        clients.invalidateEndedBindings(100);
        query.state.set(state("epoch-a", SsoAccessState.Reason.ACTIVE, 1));
        CODES.clear();
        tokenEntered = null;
        tokenRelease = null;
    }

    @AfterAll
    static void stop() throws Exception {
        if (tls != null) tls.close();
    }

    @Test
    void loginInitiationReportsUnavailableBeforeRedirectingToSso() throws Exception {
        access.refresh(SUBJECT);
        query.state.set(state("epoch-b", SsoAccessState.Reason.ACTIVE, 1));
        assertThatThrownBy(() -> access.refresh(SUBJECT))
                .isInstanceOf(SsoStateUnavailableException.class);

        String base = "https://127.0.0.1:" + port;
        var authorization =
                HttpRequest.newBuilder(
                                URI.create(
                                        base
                                                + "/oauth2/authorization/las-sso?returnTo=%2Fworkspace"))
                        .timeout(Duration.ofSeconds(5))
                        .GET()
                        .build();
        var json = JsonMapper.builder().build();
        try (var http =
                HttpClient.newBuilder()
                        .sslContext(tls.trust())
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build()) {
            var unavailable = http.send(authorization, HttpResponse.BodyHandlers.ofString());
            assertThat(unavailable.statusCode()).isEqualTo(503);
            assertThat(unavailable.headers().firstValue("Location")).isEmpty();
            assertThat(unavailable.headers().firstValue("Cache-Control")).contains("no-store");
            assertThat(json.readTree(unavailable.body()).path("error").path("code").stringValue())
                    .isEqualTo("AUTHENTICATION_STATE_UNAVAILABLE");

            var anonymous =
                    http.send(
                            HttpRequest.newBuilder(URI.create(base + "/api/v1/entry-state"))
                                    .timeout(Duration.ofSeconds(5))
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            assertThat(anonymous.statusCode()).isEqualTo(401);
            assertThat(json.readTree(anonymous.body()).path("error").path("code").stringValue())
                    .isEqualTo("AUTHENTICATION_REQUIRED");

            reconcileFixtureEpoch("epoch-b");
            var available = http.send(authorization, HttpResponse.BodyHandlers.ofString());
            assertThat(available.statusCode()).isEqualTo(302);
            assertThat(available.headers().firstValue("Location").orElseThrow())
                    .startsWith(issuer + "/authorize?");
        }
    }

    @Test
    void verifiedSubjectDenialEndsTwoBrowsersAndFiniteCleanupInvalidatesContainers()
            throws Exception {
        var one = login();
        var two = login();
        query.state.set(state("epoch-a", SsoAccessState.Reason.ACCOUNT_FROZEN, 2));
        access.refresh(SUBJECT);
        assertThat(loginCount("ACTIVE")).isZero();
        assertThat(loginCount("ENDED")).isEqualTo(2);
        assertThat(count("token_revocation_tasks")).isEqualTo(2);
        for (int i = 0; i < 10 && (!one.isInvalid() || !two.isInvalid()); i++)
            clients.invalidateEndedBindings(2);
        assertThat(one.isInvalid()).isTrue();
        assertThat(two.isInvalid()).isTrue();
    }

    @Test
    void initialCodeStartedBeforeDenialCannotAcceptAfterRestorationButFreshCodeCan()
            throws Exception {
        access.refresh(SUBJECT);
        var pending = authorize();
        query.state.set(state("epoch-a", SsoAccessState.Reason.DELETION_PENDING, 2));
        access.refresh(SUBJECT);
        query.state.set(state("epoch-a", SsoAccessState.Reason.ACTIVE, 3));
        access.refresh(SUBJECT);
        assertThat(callback(pending).getResponse().getStatus()).isBetween(400, 599);
        assertThat(count("local_login_sessions")).isZero();
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(login().isInvalid()).isFalse();
        assertThat(loginCount("ACTIVE")).isOne();
    }

    @Test
    void epochBlockAndReconcileRejectPreEpochSignedCallback() throws Exception {
        access.refresh(SUBJECT);
        var pending = authorize();
        query.state.set(state("epoch-b", SsoAccessState.Reason.ACTIVE, 1));
        assertThatThrownBy(() -> access.refresh(SUBJECT))
                .isInstanceOf(SsoStateUnavailableException.class);
        reconcileFixtureEpoch("epoch-b");
        assertThat(callback(pending).getResponse().getStatus()).isBetween(400, 599);
        assertThat(count("local_login_sessions")).isZero();
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(login().isInvalid()).isFalse();
        assertThat(loginCount("ACTIVE")).isOne();
        assertThat(
                        jdbc.sql("SELECT security_epoch FROM laslog.local_login_sessions")
                                .query(String.class)
                                .single())
                .isEqualTo("epoch-b");
    }

    @Test
    void normalUnenteredSignedCallbackCapturesFenceWithoutManufacturingProfile() throws Exception {
        var login = login();
        mvc.perform(get("/api/v1/entry-state").session(login))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relationship").value("UNENTERED"));
        assertThat(count("platform_profiles")).isZero();
        assertThat(count("platform_administrators")).isZero();
    }

    @Test
    void physicalInvalidationFailureRetriesWithoutReopeningDurableSecurity() throws Exception {
        var pending = authorize(new RetrySession());
        var login = (RetrySession) callback(pending).getRequest().getSession(false);
        login.fail = true;
        query.state.set(state("epoch-a", SsoAccessState.Reason.ACCOUNT_FROZEN, 2));
        access.refresh(SUBJECT);
        assertThatThrownBy(() -> clients.invalidateEndedBindings(100))
                .isInstanceOf(org.las.log.identity.session.SecurityStateException.class);
        assertThat(loginCount("ACTIVE")).isZero();
        assertThat(loginCount("ENDED")).isOne();
        assertThat(login.isInvalid()).isFalse();
        login.fail = false;
        for (int i = 0; i < 10 && !login.isInvalid(); i++) clients.invalidateEndedBindings(2);
        assertThat(login.isInvalid()).isTrue();
    }

    @Test
    void subjectDenialDuringActualTokenExchangeCannotReopenLoginAfterRestoration()
            throws Exception {
        access.refresh(SUBJECT);
        var pending = authorize();
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        tokenEntered = entered;
        tokenRelease = release;
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var result = executor.submit(() -> callback(pending));
            try {
                assertThat(entered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                query.state.set(state("epoch-a", SsoAccessState.Reason.ACCOUNT_FROZEN, 2));
                access.refresh(SUBJECT);
                query.state.set(state("epoch-a", SsoAccessState.Reason.ACTIVE, 3));
                access.refresh(SUBJECT);
            } finally {
                release.countDown();
            }
            assertThat(
                            result.get(5, java.util.concurrent.TimeUnit.SECONDS)
                                    .getResponse()
                                    .getStatus())
                    .isBetween(400, 599);
        } finally {
            release.countDown();
            tokenEntered = null;
            tokenRelease = null;
        }
        assertThat(count("local_login_sessions")).isZero();
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(login().isInvalid()).isFalse();
        assertThat(loginCount("ACTIVE")).isOne();
    }

    @Test
    void newSignedLoginCanQueryRestorationWithoutAnAlreadyAuthenticatedBrowser() throws Exception {
        var old = login();
        query.state.set(state("epoch-a", SsoAccessState.Reason.ACCOUNT_FROZEN, 2));
        access.refresh(SUBJECT);
        assertThat(callback(authorize()).getResponse().getStatus()).isEqualTo(403);
        assertThat(loginCount("ACTIVE")).isZero();
        query.state.set(state("epoch-a", SsoAccessState.Reason.ACTIVE, 3));
        jdbc.sql(
                        "UPDATE laslog.observed_sso_access SET query_started_at=query_started_at-interval '61 seconds',valid_until=valid_until-interval '61 seconds' WHERE issuer=:issuer AND subject=:subject")
                .param("issuer", issuer)
                .param("subject", SUBJECT)
                .update();
        var restored = login();
        assertThat(restored.isInvalid()).isFalse();
        assertThat(loginCount("ACTIVE")).isOne();
        assertThat(loginCount("ENDED")).isOne();
        for (int i = 0; i < 10 && !old.isInvalid(); i++) clients.invalidateEndedBindings(2);
        assertThat(old.isInvalid()).isTrue();
    }

    private SsoAccessState state(String epoch, SsoAccessState.Reason reason, long version) {
        return new SsoAccessState(
                epoch,
                reason == SsoAccessState.Reason.ACTIVE
                        ? SsoAccessState.Decision.ALLOWED
                        : SsoAccessState.Decision.DENIED,
                reason,
                version,
                Instant.now());
    }

    private MockHttpSession login() throws Exception {
        var result = callback(authorize());
        assertThat(result.getResponse().getStatus()).isEqualTo(302);
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private Pending authorize() throws Exception {
        return authorize(new RetrySession());
    }

    private Pending authorize(MockHttpSession session) throws Exception {
        var result =
                mvc.perform(get("/oauth2/authorization/las-sso").session(session))
                        .andExpect(status().is3xxRedirection())
                        .andReturn();
        var params =
                OidcTestSupport.query(
                        URI.create(result.getResponse().getHeader("Location")).getRawQuery());
        String code = UUID.randomUUID().toString();
        CODES.put(
                code,
                new Grant(params.get("nonce"), UUID.randomUUID(), query.state.get().stateEpoch()));
        return new Pending(session, params.get("state"), code);
    }

    private org.springframework.test.web.servlet.MvcResult callback(Pending pending)
            throws Exception {
        String requestedSessionId = pending.session.getId();
        return mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(pending.session)
                                .with(
                                        request -> {
                                            request.setRequestedSessionId(requestedSessionId);
                                            return request;
                                        })
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andReturn();
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private long loginCount(String state) {
        return jdbc.sql("SELECT count(*) FROM laslog.local_login_sessions WHERE state=:state")
                .param("state", state)
                .query(Long.class)
                .single();
    }

    private void reconcileFixtureEpoch(String epoch) {
        access.reconcileEpoch(SUBJECT, observations.generation(issuer).generation(), epoch);
        // Tests start with an empty OP prefix; model explicit reprovisioning, not automatic epoch
        // reset.
        installFixturePrefix(epoch);
    }

    private void installFixturePrefix(String epoch) {
        jdbc.sql(
                        "TRUNCATE laslog.formal_stream_receipts,laslog.formal_stream_facts,laslog.formal_streams")
                .update();
        OidcTestSupport.initializePrefix(stream, issuer, CLIENT, epoch);
    }

    record Pending(MockHttpSession session, String state, String code) {}

    private record Grant(String nonce, UUID sid, String epoch) {}

    private final class RetrySession extends MockHttpSession {
        boolean fail;

        @Override
        public void invalidate() {
            if (fail) throw new IllegalStateException("fixture-container-failure");
            super.invalidate();
        }

        @Override
        public String changeSessionId() {
            String old = getId();
            String next = super.changeSessionId();
            var registration =
                    (org.springframework.boot.web.servlet.ServletListenerRegistrationBean<?>)
                            context.getBean("lasSsoSessionLifecycleListener");
            ((jakarta.servlet.http.HttpSessionIdListener) registration.getListener())
                    .sessionIdChanged(new jakarta.servlet.http.HttpSessionEvent(this), old);
            return next;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class QueryFixture {
        final AtomicReference<SsoAccessState> state = new AtomicReference<>();

        @Bean
        SsoAccessProperties policy() {
            return new SsoAccessProperties(
                    true, issuer, URI.create(issuer), "fixture", "fixture", Duration.ofSeconds(2));
        }

        @Bean
        SsoAccessObservationService access(JdbcSsoAccessObservationRepository repository) {
            return new SsoAccessObservationService(
                    subject -> state.get(),
                    repository,
                    issuer,
                    new org.las.log.time.TimeAuthority(Clock.systemUTC(), System::nanoTime),
                    null);
        }
    }
}
