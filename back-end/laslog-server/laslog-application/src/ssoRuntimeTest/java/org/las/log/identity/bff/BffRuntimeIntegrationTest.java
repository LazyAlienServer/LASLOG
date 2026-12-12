package org.las.log.identity.bff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.las.log.identity.bff.OidcTestSupport.get;
import static org.las.log.identity.bff.OidcTestSupport.post;
import static org.las.log.identity.bff.OidcTestSupport.query;
import static org.las.log.identity.bff.OidcTestSupport.signed;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.Isolated;
import org.las.log.LasLogApplication;
import org.las.log.identity.c2.FormalStreamStore;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.time.TimeAuthority;
import org.las.sso.client.LasSsoClientProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumer protocol/security fixture with real RS256, HTTPS, and PG; not deployed SSO acceptance.
 */
@SpringBootTest(
        classes = {
            LasLogApplication.class,
            BffRuntimeIntegrationTest.TestClock.class,
            OidcTestSupport.PublicAuthority.class
        },
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "laslog.bff.enabled=true",
            "laslog.bff.client-secret=fixture-only-secret",
            "laslog.bff.scopes=openid,profile",
            "laslog.bff.http-timeout=PT2S",
            "laslog.bff.logout-state-ttl=PT60S",
            "laslog.bff.worker-interval=PT5M",
            "laslog.bff.worker-batch=2",
            "laslog.formal-stream.enabled=true",
            "laslog.security-state.enabled=true",
            "laslog.security-state.active-key-id=fixture",
            "laslog.security-state.token-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.sso-backchannel.enabled=true",
            "laslog.sso-backchannel.replay-retention=PT180S",
            "laslog.sso-revocation.enabled=true",
            "laslog.sso-revocation.timeout=PT2S",
            "laslog.sso-revocation.lease=PT5S",
            "laslog.sso-revocation.max-attempts=3",
            "laslog.sso-revocation.backoff=PT2S",
            "laslog.sso-revocation.max-backoff=PT8S",
            "laslog.sso-revocation.receipt-retention=PT30S",
            "laslog.sso-revocation.failed-secret-retention=PT10S",
            "laslog.sso-revocation.cleanup-batch=10"
        })
@AutoConfigureMockMvc
@Isolated("The real outbound clients share the default JSSE context during this fixture")
@DirtiesContext
@Testcontainers(disabledWithoutDocker = true)
class BffRuntimeIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    static final String CLIENT = "laslog-fixture";
    static final String EPOCH = "protocol-fixture-epoch";
    static LoopbackTls tls;
    static RSAKey key;
    static String issuer;
    static final Map<String, Grant> CODES = new ConcurrentHashMap<>();
    static final AtomicInteger TOKEN_CALLS = new AtomicInteger();
    static final AtomicInteger REVOKE_CALLS = new AtomicInteger();
    private static final AtomicLong UTC_ADJUSTMENT_MILLIS = new AtomicLong();

    @TestConfiguration(proxyBeanMethods = false)
    static class TestClock {
        @Bean
        @Primary
        TimeAuthority adjustedTimeAuthority() {
            return new TimeAuthority(
                    new Clock() {
                        @Override
                        public Instant instant() {
                            return Instant.now().plusMillis(UTC_ADJUSTMENT_MILLIS.get());
                        }

                        @Override
                        public java.time.ZoneId getZone() {
                            return java.time.ZoneOffset.UTC;
                        }

                        @Override
                        public Clock withZone(java.time.ZoneId zone) {
                            return this;
                        }
                    },
                    System::nanoTime);
        }
    }

    static final UUID SUBJECT = UUID.randomUUID();
    static volatile boolean wrongNonce;
    static volatile String tokenBody;
    static volatile boolean missingId;
    static volatile java.util.concurrent.CountDownLatch tokenEntered;
    static volatile java.util.concurrent.CountDownLatch tokenRelease;
    static volatile UUID returnedSubject;
    static volatile UUID returnedSid;
    static volatile Object passwordTime;
    static volatile boolean passwordFactor;

    @DynamicPropertySource
    static void endpoints(DynamicPropertyRegistry registry) throws Exception {
        key = new RSAKeyGenerator(2048).keyID("fixture-key").generate();
        tls = new LoopbackTls();
        try {
            issuer = tls.origin();
            var op = tls.server();
            op.createContext(
                    "/jwks",
                    exchange -> {
                        byte[] body =
                                new JWKSet(key.toPublicJWK())
                                        .toString()
                                        .getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "application/json");
                        exchange.sendResponseHeaders(200, body.length);
                        exchange.getResponseBody().write(body);
                        exchange.close();
                    });
            op.createContext(
                    "/token",
                    exchange -> {
                        try {
                            TOKEN_CALLS.incrementAndGet();
                            tokenBody =
                                    new String(
                                            exchange.getRequestBody().readAllBytes(),
                                            StandardCharsets.UTF_8);
                            var params = query(tokenBody);
                            var grant = CODES.remove(params.get("code"));
                            var now = Instant.now();
                            var claims =
                                    OidcTestSupport.independentClaims(
                                                    issuer,
                                                    returnedSubject,
                                                    CLIENT,
                                                    returnedSid == null ? grant.sid() : returnedSid,
                                                    EPOCH,
                                                    now)
                                            .claim("preferred_username", "Fixture")
                                            .claim("nonce", wrongNonce ? "wrong" : grant.nonce())
                                            .claim("acr", "urn:las:loa:1")
                                            .claim(
                                                    "amr",
                                                    passwordFactor
                                                            ? java.util.List.of("pwd")
                                                            : java.util.List.of("other"));
                            if (passwordTime != null) claims.claim("auth_time", passwordTime);
                            String id = signed(key, claims.build(), "JWT");
                            byte[] body =
                                    ("{\"access_token\":\"fixture-access-"
                                                    + params.get("code")
                                                    + "\",\"refresh_token\":\"fixture-refresh-"
                                                    + params.get("code")
                                                    + "\",\"token_type\":\"Bearer\",\"expires_in\":900"
                                                    + (missingId
                                                            ? "}"
                                                            : ",\"id_token\":\"" + id + "\"}"))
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
                        REVOKE_CALLS.incrementAndGet();
                        exchange.getRequestBody().readAllBytes();
                        exchange.sendResponseHeaders(200, -1);
                        exchange.close();
                    });
            tls.start();
            OidcTestSupport.configureProtocol(registry, tls, CLIENT, EPOCH);
        } catch (Exception failure) {
            tls.close();
            throw failure;
        }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    @Autowired LasSsoClientProperties sdk;
    @Autowired SecurityWorkScheduler scheduler;
    @Autowired BrowserSecurityCleanupScheduler cleanup;
    @Autowired CustodyAuthorizedClientRepository clients;
    @Autowired FormalStreamStore stream;

    // Only scheduled external transport is replaced; the RP reads the real committed prefix below.
    @MockitoBean(name = "formalStreamWorker", enforceOverride = true)
    SmartLifecycle formalStreamWorker;

    @Autowired org.springframework.context.ApplicationContext context;
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void reset() {
        jdbc.sql(
                        "TRUNCATE laslog.local_password_reauthentication,laslog.token_revocation_jobs,laslog.token_revocation_tasks,laslog.oidc_logout_replay,"
                                + "laslog.oidc_session_logout_guards,laslog.independent_bcl_sid_guards,laslog.session_refresh_result_receipts,"
                                + "laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        OidcTestSupport.initializePrefix(stream, issuer, CLIENT, EPOCH);
        clients.invalidateEndedBindings(100);
        CODES.clear();
        wrongNonce = false;
        missingId = false;
        TOKEN_CALLS.set(0);
        REVOKE_CALLS.set(0);
        tokenEntered = null;
        tokenRelease = null;
        returnedSubject = SUBJECT;
        returnedSid = null;
        passwordTime = Instant.now().getEpochSecond();
        passwordFactor = true;
    }

    @AfterAll
    static void stop() throws Exception {
        if (tls != null) tls.close();
    }

    @Test
    void runtimeUsesIndependentSdkPolicyAndPreservesAnonymousSessionContract() throws Exception {
        assertThat(sdk.independentSessions()).isTrue();
        assertThat(sdk.logoutSuccessUri()).isEqualTo("/signed-out");
        assertThat(sdk.postLogoutRedirectUri()).isEqualTo("https://log.example/logged-out");
        mvc.perform(get("/api/auth/session"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void actualTomcatCallbackRotatesSecureCookieAcrossWallClockCorrections() throws Exception {
        try (var http = browserHttp()) {
            UTC_ADJUSTMENT_MILLIS.set(2254);
            var start =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(
                                                    browserBase()
                                                            + "/oauth2/authorization/las-sso?returnTo=%2Fworkspace"))
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(start.statusCode()).isEqualTo(302);
            String cookie = start.headers().firstValue("Set-Cookie").orElseThrow();
            assertThat(cookie)
                    .contains(
                            "__Host-laslog_session=",
                            "Path=/",
                            "Secure",
                            "HttpOnly",
                            "SameSite=Lax")
                    .doesNotContain("Domain=");
            var params =
                    query(
                            URI.create(start.headers().firstValue("Location").orElseThrow())
                                    .getRawQuery());
            String code = issueCode(params, UUID.randomUUID());
            UTC_ADJUSTMENT_MILLIS.set(-1003);
            var callback =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(
                                                    browserBase()
                                                            + "/login/oauth2/code/las-sso?code="
                                                            + code
                                                            + "&state="
                                                            + java.net.URLEncoder.encode(
                                                                    params.get("state"),
                                                                    StandardCharsets.UTF_8)))
                                    .header("Cookie", cookie.split(";", 2)[0])
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(callback.statusCode()).isEqualTo(302);
            String rotated = callback.headers().firstValue("Set-Cookie").orElseThrow();
            assertThat(rotated.split(";", 2)[0]).isNotEqualTo(cookie.split(";", 2)[0]);
            var session =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(browserBase() + "/api/auth/session"))
                                    .header("Cookie", rotated.split(";", 2)[0])
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(session.statusCode()).isEqualTo(200);
            assertThat(json.readTree(session.body()).get("authenticated").booleanValue()).isTrue();
            assertThat(count("local_login_sessions")).isOne();
        } finally {
            UTC_ADJUSTMENT_MILLIS.set(0);
        }
    }

    @Test
    void independentBrowserAndPreLoginCsrfCannotOwnPostLoginCommand() throws Exception {
        var first = session();
        String oldProof = proof(first);
        var pending = authorize(first);
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(pending.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().is3xxRedirection());
        mvc.perform(
                        post("/api/auth/logout")
                                .session(first)
                                .header("Origin", "https://log.example")
                                .param("_csrf", oldProof))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_INVALID"));
        mvc.perform(get("/api/auth/session").session(first))
                .andExpect(jsonPath("$.authenticated").value(true));
        mvc.perform(get("/api/auth/session").session(session()))
                .andExpect(jsonPath("$.authenticated").value(false));
        mvc.perform(get("/api/auth/csrf").session(first).header("Origin", "https://evil.example"))
                .andExpect(status().isForbidden());
    }

    @Test
    void tokenDeadlineFailsClosedWithoutCodeRetry() throws Exception {
        var pending = authorize(session());
        tokenEntered = new java.util.concurrent.CountDownLatch(1);
        tokenRelease = new java.util.concurrent.CountDownLatch(1);
        long start = System.nanoTime();
        try {
            mvc.perform(
                            get("/login/oauth2/code/las-sso")
                                    .session(pending.session)
                                    .param("state", pending.state)
                                    .param("code", pending.code))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_STATE_UNAVAILABLE"));
            assertThat(tokenEntered.getCount()).isZero();
            assertThat(Duration.ofNanos(System.nanoTime() - start))
                    .isLessThan(Duration.ofSeconds(4));
            assertThat(TOKEN_CALLS).hasValue(1);
            assertThat(count("local_login_sessions")).isZero();
        } finally {
            tokenRelease.countDown();
        }
        // A fresh browser authorization must still succeed; never resend the timed-out code.
        login();
        assertThat(TOKEN_CALLS).hasValue(2);
        assertThat(count("local_login_sessions")).isOne();
    }

    @Test
    void missingIdTokenStillDurablyReceivesKnownCredentialsWithoutLogin() throws Exception {
        var pending = authorize(session());
        missingId = true;
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(pending.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isServiceUnavailable());
        assertThat(TOKEN_CALLS).hasValue(1);
        assertThat(count("local_login_sessions")).isZero();
        assertThat(count("token_revocation_tasks")).isOne();
    }

    @Test
    void sessionEndedDuringCodeExchangeCannotReviveAndQueuesReturnedCredentials() throws Exception {
        var pending = authorize(session());
        tokenEntered = new java.util.concurrent.CountDownLatch(1);
        tokenRelease = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var callback =
                    executor.submit(
                            () ->
                                    mvc.perform(
                                                    get("/login/oauth2/code/las-sso")
                                                            .session(pending.session)
                                                            .param("state", pending.state)
                                                            .param("code", pending.code))
                                            .andReturn());
            assertThat(tokenEntered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            pending.session.invalidate();
            tokenRelease.countDown();
            assertThat(
                            callback.get(5, java.util.concurrent.TimeUnit.SECONDS)
                                    .getResponse()
                                    .getStatus())
                    .isEqualTo(401);
        } finally {
            tokenRelease.countDown();
        }
        assertThat(count("local_login_sessions")).isZero();
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(TOKEN_CALLS).hasValue(1);
    }

    @Test
    void concurrentGlobalCallbackConsumesStateOnlyOnce() throws Exception {
        var login = login();
        String proof = proof(login.session);
        var result =
                mvc.perform(
                                post("/api/auth/logout/global")
                                        .session(login.session)
                                        .header("Origin", "https://log.example")
                                        .param("_csrf", proof))
                        .andReturn();
        var anonymous = (MockHttpSession) result.getRequest().getSession(false);
        String state =
                query(URI.create(result.getResponse().getHeader("Location")).getRawQuery())
                        .get("state");
        var ready = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> callback =
                    () -> {
                        ready.await();
                        return mvc.perform(
                                        get("/logged-out").session(anonymous).param("state", state))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    };
            var a = executor.submit(callback);
            var b = executor.submit(callback);
            ready.countDown();
            assertThat(
                            java.util.List.of(
                                    a.get(5, java.util.concurrent.TimeUnit.SECONDS),
                                    b.get(5, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(303, 400);
        }
    }

    @Test
    void codePkceNonceSignedIdentityAndReturnWorkWithoutDomainGrant() throws Exception {
        var login = login();
        assertThat(tokenBody)
                .contains(
                        "grant_type=authorization_code",
                        "code_verifier=",
                        "redirect_uri=https%3A%2F%2Flog.example%2Flogin%2Foauth2%2Fcode%2Flas-sso");
        mvc.perform(get("/api/auth/session").session(login.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.sub").value(SUBJECT.toString()))
                .andExpect(jsonPath("$.user.username").value("Fixture"));
        mvc.perform(get("/api/v1/members").session(login.session))
                .andExpect(status().isForbidden());
        assertThat(independentIdentity().sid()).isEqualTo(login.sid().toString());
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(TOKEN_CALLS).hasValue(1);
    }

    @Test
    void wrongNonceAndCallbackReplayCannotEstablishLogin() throws Exception {
        var pending = authorize(session());
        wrongNonce = true;
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(pending.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(pending.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isUnauthorized());
        assertThat(TOKEN_CALLS).hasValue(1);
        assertThat(count("local_login_sessions")).isZero();
        assertThat(count("token_revocation_tasks")).isOne();
    }

    @Test
    void unsafeAndDuplicateReturnsAreRejectedBeforeProtocolNavigation() throws Exception {
        for (String target :
                new String[] {
                    "//evil.example", "/api/auth/logout", "/workspace?secret=x", "/workspace#x"
                }) {
            mvc.perform(get("/api/auth/login").param("returnTo", target))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/oauth2/authorization/las-sso").param("returnTo", "/", "/workspace"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void csrfIsSessionBoundMaskedAndCannotCrossOriginOrUseGetLogout() throws Exception {
        var session = session();
        String proof = proof(session);
        mvc.perform(
                        post("/api/auth/logout")
                                .session(session)
                                .header("Origin", "https://evil.example")
                                .param("_csrf", proof))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORIGIN_INVALID"));
        mvc.perform(
                        post("/api/auth/logout")
                                .session(session)
                                .header("Origin", "https://log.example"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_INVALID"));
        mvc.perform(
                        post("/api/auth/logout")
                                .session(new MockHttpSession())
                                .header("Origin", "https://log.example")
                                .param("_csrf", proof))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/logout").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/csrf").header("Sec-Fetch-Site", "cross-site"))
                .andExpect(status().isForbidden());
    }

    @Test
    void localLogoutCommitsCustodyAndWorkerAcknowledgesKnownToken() throws Exception {
        var login = login();
        String proof = proof(login.session);
        mvc.perform(
                        post("/api/auth/logout")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .param("_csrf", proof))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/signed-out"));
        assertThat(login.session.isInvalid()).isTrue();
        assertThat(endedLogins()).isOne();
        assertThat(count("token_revocation_tasks")).isOne();
        assertThat(scheduler.runBatch()).isOne();
        assertThat(REVOKE_CALLS.get()).isOne();
        assertThat(
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.token_revocation_tasks WHERE state='ACKNOWLEDGED' AND ciphertext IS NULL")
                                .query(Long.class)
                                .single())
                .isPositive();
    }

    @Test
    void globalLogoutCallbackIsBoundToNewAnonymousSessionAndConsumedOnce() throws Exception {
        var login = login();
        String proof = proof(login.session);
        var result =
                mvc.perform(
                                post("/api/auth/logout/global")
                                        .session(login.session)
                                        .header("Origin", "https://log.example")
                                        .param("_csrf", proof))
                        .andExpect(status().isSeeOther())
                        .andReturn();
        var anonymous = (MockHttpSession) result.getRequest().getSession(false);
        String state =
                query(URI.create(result.getResponse().getHeader("Location")).getRawQuery())
                        .get("state");
        assertThat(login.session.isInvalid()).isTrue();
        assertThat(anonymous).isNotSameAs(login.session);
        mvc.perform(get("/logged-out").session(new MockHttpSession()).param("state", state))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/logged-out").session(anonymous).param("state", state))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/signed-out"));
        mvc.perform(get("/logged-out").param("state", state)).andExpect(status().isBadRequest());
        assertThat(endedLogins()).isOne();
    }

    @Test
    void signedBackchannelHasNarrowCsrfExceptionAndEndsCurrentLogin() throws Exception {
        var login = login();
        var sibling = login();
        backchannelEnd(login.sid());
        assertThat(endedLogins()).isOne();
        assertThat(cleanup.runBatch()).isOne();
        assertThat(login.session.isInvalid()).isTrue();
        assertThat(sibling.session.isInvalid()).isFalse();
        mvc.perform(get("/api/auth/session").session(sibling.session))
                .andExpect(jsonPath("$.authenticated").value(true));
        mvc.perform(post("/internal/oidc/not-a-protocol")).andExpect(status().isForbidden());
    }

    @Test
    void ordinaryLoginWithPasswordClaimsNeverCreatesRecentEvidence() throws Exception {
        var login = login();
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recent").value(false))
                .andExpect(jsonPath("$.authTime").doesNotExist());
        assertThat(count("local_password_reauthentication")).isZero();
    }

    @Test
    void reauthenticationUsesFreshSdkPkceNonceAndPreservesOriginalLogin() throws Exception {
        var login = login();
        String previousId = login.session.getId();
        String previousProof = proof(login.session);
        var before = independentIdentity();
        var pending = reauthorize(login);
        passwordTime = Instant.now().getEpochSecond();
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(pending.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "/workspace"));
        assertThat(login.session.getId()).isNotEqualTo(previousId);
        assertThat(independentIdentity()).isEqualTo(before);
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recent").value(true));
        assertThat(count("token_revocation_tasks")).isEqualTo(2);
        assertThat(
                        jdbc.sql("SELECT state FROM laslog.local_password_reauthentication")
                                .query(String.class)
                                .single())
                .isEqualTo("CONSUMED");
        mvc.perform(
                        post("/api/auth/logout")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .param("_csrf", previousProof))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_INVALID"));
        mvc.perform(get("/api/v1/members").session(login.session))
                .andExpect(status().isForbidden());
    }

    @Test
    void actualTomcatPasswordCallbackRotatesCookieWithoutReplacingLoginCustody() throws Exception {
        try (var http = browserHttp()) {
            String base = browserBase();
            var start =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(base + "/oauth2/authorization/las-sso"))
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            String cookie = start.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
            var params =
                    query(
                            URI.create(start.headers().firstValue("Location").orElseThrow())
                                    .getRawQuery());
            UUID sid = UUID.randomUUID();
            String code = issueCode(params, sid);
            var initial =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(
                                                    base
                                                            + "/login/oauth2/code/las-sso?code="
                                                            + code
                                                            + "&state="
                                                            + java.net.URLEncoder.encode(
                                                                    params.get("state"),
                                                                    StandardCharsets.UTF_8)))
                                    .header("Cookie", cookie)
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(initial.statusCode()).isEqualTo(302);
            cookie = initial.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
            var before = independentIdentity();
            var csrf =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(base + "/api/auth/csrf"))
                                    .header("Cookie", cookie)
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            String proof = json.readTree(csrf.body()).get("token").stringValue();
            var reauth =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(base + "/api/auth/reauthenticate"))
                                    .header("Cookie", cookie)
                                    .header("Origin", "https://log.example")
                                    .header("Content-Type", "application/x-www-form-urlencoded")
                                    .POST(
                                            java.net.http.HttpRequest.BodyPublishers.ofString(
                                                    "_csrf="
                                                            + java.net.URLEncoder.encode(
                                                                    proof, StandardCharsets.UTF_8)
                                                            + "&returnTo=%2Fworkspace"))
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(reauth.statusCode()).isEqualTo(303);
            var authorization =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(
                                                    base
                                                            + reauth.headers()
                                                                    .firstValue("Location")
                                                                    .orElseThrow()))
                                    .header("Cookie", cookie)
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            params =
                    query(
                            URI.create(authorization.headers().firstValue("Location").orElseThrow())
                                    .getRawQuery());
            assertThat(params).containsEntry("prompt", "login").containsEntry("max_age", "0");
            code = issueCode(params, sid);
            passwordTime = Instant.now().getEpochSecond();
            var completed =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(
                                                    base
                                                            + "/login/oauth2/code/las-sso?code="
                                                            + code
                                                            + "&state="
                                                            + java.net.URLEncoder.encode(
                                                                    params.get("state"),
                                                                    StandardCharsets.UTF_8)))
                                    .header("Cookie", cookie)
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(completed.statusCode()).isEqualTo(302);
            String rotated = completed.headers().firstValue("Set-Cookie").orElseThrow();
            assertThat(rotated).contains("Secure", "HttpOnly", "SameSite=Lax");
            assertThat(rotated.split(";", 2)[0]).isNotEqualTo(cookie);
            var evidence =
                    http.send(
                            java.net.http.HttpRequest.newBuilder(
                                            URI.create(base + "/api/auth/recent-password"))
                                    .header("Cookie", rotated.split(";", 2)[0])
                                    .GET()
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
            assertThat(evidence.statusCode()).isEqualTo(200);
            assertThat(json.readTree(evidence.body()).get("recent").booleanValue()).isTrue();
            assertThat(independentIdentity()).isEqualTo(before);
            assertThat(count("token_revocation_tasks")).isEqualTo(2);
        }
    }

    @Test
    void reauthenticationEvidenceCannotTransferToAnotherBrowserOfSameSubject() throws Exception {
        var first = login();
        var second = login();
        var pending = reauthorize(first);
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(second.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isUnauthorized());
        assertThat(TOKEN_CALLS).hasValue(2);
        passwordTime = Instant.now().getEpochSecond();
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(first.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/api/auth/recent-password").session(first.session))
                .andExpect(jsonPath("$.recent").value(true));
        mvc.perform(get("/api/auth/recent-password").session(second.session))
                .andExpect(jsonPath("$.recent").value(false));
    }

    @Test
    void missingPasswordEvidenceFailsWithoutReplacingHealthyOriginalLogin() throws Exception {
        var login = login();
        var before = independentIdentity();
        var pending = reauthorize(login);
        passwordTime = null;
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/session").session(login.session))
                .andExpect(jsonPath("$.authenticated").value(true));
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(jsonPath("$.recent").value(false));
        assertThat(independentIdentity()).isEqualTo(before);
        assertThat(count("token_revocation_tasks")).isEqualTo(2);
    }

    @Test
    void malformedSignedAuthTimeCannotBeCoercedIntoPasswordEvidence() throws Exception {
        var login = login();
        var pending = reauthorize(login);
        passwordTime = Long.toString(Instant.now().getEpochSecond());
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(jsonPath("$.recent").value(false));
        assertThat(count("token_revocation_tasks")).isEqualTo(2);
    }

    @Test
    void wrongSidCannotSwitchTheInitiatingSsoSession() throws Exception {
        var login = login();
        var pending = reauthorize(login);
        returnedSid = UUID.randomUUID();
        passwordTime = Instant.now().getEpochSecond();
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isForbidden());
        assertThat(login.session.isInvalid()).isTrue();
        assertThat(endedLogins()).isOne();
        assertThat(count("local_password_reauthentication")).isZero();
    }

    @Test
    void wrongNonceOnPasswordFlowLeavesNoEvidenceAndRetainsOnlyOriginalLogin() throws Exception {
        var login = login();
        var pending = reauthorize(login);
        wrongNonce = true;
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/session").session(login.session))
                .andExpect(jsonPath("$.authenticated").value(true));
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(jsonPath("$.recent").value(false));
        assertThat(count("token_revocation_tasks")).isEqualTo(2);
    }

    @Test
    void concurrentPasswordCallbacksOnlyOneExchangesAndConsumes() throws Exception {
        var login = login();
        var pending = reauthorize(login);
        passwordTime = Instant.now().getEpochSecond();
        tokenEntered = new java.util.concurrent.CountDownLatch(1);
        tokenRelease = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var first =
                    executor.submit(
                            () ->
                                    mvc.perform(
                                                    get("/login/oauth2/code/las-sso")
                                                            .session(login.session)
                                                            .param("state", pending.state)
                                                            .param("code", pending.code))
                                            .andReturn());
            assertThat(tokenEntered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            mvc.perform(
                            get("/login/oauth2/code/las-sso")
                                    .session(login.session)
                                    .param("state", pending.state)
                                    .param("code", pending.code))
                    .andExpect(status().isServiceUnavailable());
            tokenRelease.countDown();
            assertThat(
                            first.get(5, java.util.concurrent.TimeUnit.SECONDS)
                                    .getResponse()
                                    .getStatus())
                    .isEqualTo(302);
        } finally {
            tokenRelease.countDown();
        }
        assertThat(TOKEN_CALLS).hasValue(2);
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(jsonPath("$.recent").value(true));
    }

    @Test
    void expiredPasswordTransactionRefusesBeforeSendingCode() throws Exception {
        var login = login();
        var pending = reauthorize(login);
        jdbc.sql(
                        "UPDATE laslog.local_password_reauthentication SET created_at=created_at-interval '5 minutes',expires_at=expires_at-interval '5 minutes'")
                .update();
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isServiceUnavailable());
        assertThat(TOKEN_CALLS).hasValue(1);
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(jsonPath("$.recent").value(false));
    }

    @Test
    void sidLogoutDuringPendingPasswordFlowCannotRepopulateEvidence() throws Exception {
        var login = login();
        var pending = reauthorize(login);
        backchannelEnd(login.sid());
        assertThat(endedLogins()).isOne();
        // Submit the original browser's callback before the cleanup worker has invalidated its
        // container.
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isServiceUnavailable());
        assertThat(count("local_password_reauthentication")).isZero();
        assertThat(TOKEN_CALLS).hasValue(1);
    }

    @Test
    void wrongFactorOrFutureAuthTimeIsNotPasswordReentryEvidence() throws Exception {
        var login = login();
        var pending = reauthorize(login);
        passwordFactor = false;
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isForbidden());
        pending = reauthorize(login);
        passwordFactor = true;
        passwordTime = Instant.now().plusSeconds(30).getEpochSecond();
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(jsonPath("$.recent").value(false));
    }

    @Test
    void callbackAccountMismatchEndsInitiatingLoginAndQueuesBothCodeResults() throws Exception {
        var login = login();
        var pending = reauthorize(login);
        returnedSubject = UUID.randomUUID();
        passwordTime = Instant.now().getEpochSecond();
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", pending.state)
                                .param("code", pending.code))
                .andExpect(status().isForbidden());
        assertThat(login.session.isInvalid()).isTrue();
        assertThat(endedLogins()).isOne();
        assertThat(count("local_password_reauthentication")).isZero();
        assertThat(count("token_revocation_tasks")).isEqualTo(2);
    }

    @Test
    void replacedAndReplayedPasswordCallbacksNeverExchangeOrRestoreEvidence() throws Exception {
        var login = login();
        var old = reauthorize(login);
        var current = reauthorize(login);
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", old.state)
                                .param("code", old.code))
                .andExpect(status().isServiceUnavailable());
        assertThat(TOKEN_CALLS).hasValue(1);
        passwordTime = Instant.now().getEpochSecond();
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", current.state)
                                .param("code", current.code))
                .andExpect(status().is3xxRedirection());
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", current.state)
                                .param("code", current.code))
                .andExpect(status().isServiceUnavailable());
        assertThat(TOKEN_CALLS).hasValue(2);
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(jsonPath("$.recent").value(true));
    }

    @Test
    void logoutDuringPasswordExchangePreventsEvidenceAndLateIdentityResurrection()
            throws Exception {
        var login = login();
        var pending = reauthorize(login);
        passwordTime = Instant.now().getEpochSecond();
        tokenEntered = new java.util.concurrent.CountDownLatch(1);
        tokenRelease = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var callback =
                    executor.submit(
                            () ->
                                    mvc.perform(
                                                    get("/login/oauth2/code/las-sso")
                                                            .session(login.session)
                                                            .param("state", pending.state)
                                                            .param("code", pending.code))
                                            .andReturn());
            assertThat(tokenEntered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            mvc.perform(
                            post("/api/auth/logout")
                                    .session(login.session)
                                    .header("Origin", "https://log.example")
                                    .param("_csrf", proof(login.session)))
                    .andExpect(status().isSeeOther());
            tokenRelease.countDown();
            assertThat(
                            callback.get(5, java.util.concurrent.TimeUnit.SECONDS)
                                    .getResponse()
                                    .getStatus())
                    .isBetween(400, 599);
        } finally {
            tokenRelease.countDown();
        }
        assertThat(endedLogins()).isOne();
        assertThat(count("local_password_reauthentication")).isZero();
        assertThat(count("token_revocation_tasks")).isEqualTo(2);
    }

    @Test
    void startRequiresCsrfOriginAuthenticationAndSafeReturn() throws Exception {
        mvc.perform(post("/api/auth/reauthenticate").header("Origin", "https://log.example"))
                .andExpect(status().isForbidden());
        var login = login();
        mvc.perform(
                        post("/api/auth/reauthenticate")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .param("_csrf", proof(login.session))
                                .param("returnTo", "//evil.example"))
                .andExpect(status().isBadRequest());
        assertThat(count("local_password_reauthentication")).isZero();
    }

    @Test
    void workspacePasswordDestinationsPersistAndUnsafeOrDuplicateReturnsNeverStart()
            throws Exception {
        var login = login();
        UUID loginId =
                jdbc.sql("SELECT login_id FROM laslog.local_login_sessions")
                        .query(UUID.class)
                        .single();
        for (String target : org.las.log.api.BrowserReturnPaths.PASSWORD) {
            mvc.perform(
                            post("/api/auth/reauthenticate")
                                    .session(login.session)
                                    .header("Origin", "https://log.example")
                                    .param("_csrf", proof(login.session))
                                    .param("returnTo", target))
                    .andExpect(status().isSeeOther());
            assertThat(
                            jdbc.sql(
                                            "SELECT return_path FROM laslog.local_password_reauthentication WHERE login_id=:id")
                                    .param("id", loginId)
                                    .query(String.class)
                                    .single())
                    .isEqualTo(target);
        }
        UUID transaction =
                jdbc.sql("SELECT transaction_id FROM laslog.local_password_reauthentication")
                        .query(UUID.class)
                        .single();
        for (String target :
                new String[] {
                    "//evil.example",
                    "https://evil.example",
                    "/minecraft-confirm",
                    "/login",
                    "/logged-out",
                    "/oauth2/authorization/las-sso",
                    "/me/security?execute=true",
                    "/admin/audit#secret",
                    "/api/auth/logout"
                }) {
            mvc.perform(
                            post("/api/auth/reauthenticate")
                                    .session(login.session)
                                    .header("Origin", "https://log.example")
                                    .param("_csrf", proof(login.session))
                                    .param("returnTo", target))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(
                        post("/api/auth/reauthenticate")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .param("_csrf", proof(login.session))
                                .param("returnTo", "/me/security", "/admin/audit"))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        post("/api/auth/reauthenticate")
                                .session(login.session)
                                .header("Origin", "null")
                                .param("_csrf", proof(login.session))
                                .param("returnTo", "/me/security"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORIGIN_INVALID"));
        assertThat(
                        jdbc.sql(
                                        "SELECT transaction_id FROM laslog.local_password_reauthentication")
                                .query(UUID.class)
                                .single())
                .isEqualTo(transaction);
        assertThat(
                        jdbc.sql("SELECT login_id FROM laslog.local_login_sessions")
                                .query(UUID.class)
                                .single())
                .isEqualTo(loginId);
    }

    @Test
    void passwordCompletionReturnsToNewSecurityPageWithoutReplacingLogin() throws Exception {
        var login = login();
        mvc.perform(
                        post("/api/auth/reauthenticate")
                                .session(login.session)
                                .header("Origin", "https://log.example")
                                .param("_csrf", proof(login.session))
                                .param("returnTo", "/me/security"))
                .andExpect(status().isSeeOther());
        var authorization =
                mvc.perform(get("/oauth2/authorization/las-sso").session(login.session))
                        .andExpect(status().is3xxRedirection())
                        .andReturn();
        var params =
                query(URI.create(authorization.getResponse().getHeader("Location")).getRawQuery());
        assertThat(params).containsEntry("prompt", "login").containsEntry("max_age", "0");
        String code = issueCode(params, login.sid());
        passwordTime = Instant.now().getEpochSecond();
        mvc.perform(
                        get("/login/oauth2/code/las-sso")
                                .session(login.session)
                                .param("state", params.get("state"))
                                .param("code", code))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", "/me/security"));
        mvc.perform(get("/api/auth/recent-password").session(login.session))
                .andExpect(jsonPath("$.recent").value(true));
        assertThat(count("local_login_sessions")).isOne();
    }

    private Login reauthorize(Login login) throws Exception {
        var session = login.session();
        mvc.perform(
                        post("/api/auth/reauthenticate")
                                .session(session)
                                .header("Origin", "https://log.example")
                                .param("_csrf", proof(session)))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/oauth2/authorization/las-sso"));
        var result =
                mvc.perform(get("/oauth2/authorization/las-sso").session(session))
                        .andExpect(status().is3xxRedirection())
                        .andReturn();
        var params = query(URI.create(result.getResponse().getHeader("Location")).getRawQuery());
        assertThat(params.get("prompt")).isEqualTo("login");
        assertThat(params.get("max_age")).isEqualTo("0");
        assertThat(params.get("code_challenge_method")).isEqualTo("S256");
        return new Login(session, params.get("state"), issueCode(params, login.sid()), login.sid());
    }

    private Login login() throws Exception {
        var pending = authorize(session());
        var result =
                mvc.perform(
                                get("/login/oauth2/code/las-sso")
                                        .session(pending.session)
                                        .param("state", pending.state)
                                        .param("code", pending.code))
                        .andExpect(status().is3xxRedirection())
                        .andExpect(header().string("Location", "/workspace"))
                        .andReturn();
        return new Login(
                (MockHttpSession) result.getRequest().getSession(false),
                pending.state,
                pending.code,
                pending.sid);
    }

    private Login authorize(MockHttpSession session) throws Exception {
        var result =
                mvc.perform(
                                get("/oauth2/authorization/las-sso")
                                        .session(session)
                                        .param("returnTo", "/workspace"))
                        .andExpect(status().is3xxRedirection())
                        .andReturn();
        var params = query(URI.create(result.getResponse().getHeader("Location")).getRawQuery());
        assertThat(params.get("code_challenge_method")).isEqualTo("S256");
        UUID sid = UUID.randomUUID();
        return new Login(
                (MockHttpSession) result.getRequest().getSession(false),
                params.get("state"),
                issueCode(params, sid),
                sid);
    }

    private String proof(MockHttpSession session) throws Exception {
        var result =
                mvc.perform(get("/api/auth/csrf").session(session))
                        .andExpect(status().isOk())
                        .andReturn();
        var proof = json.readTree(result.getResponse().getContentAsString());
        assertThat(proof.get("headerName").stringValue()).isEqualTo("X-CSRF-TOKEN");
        assertThat(proof.get("parameterName").stringValue()).isEqualTo("_csrf");
        return proof.get("token").stringValue();
    }

    private MockHttpSession session() {
        // MockMvc doesn't dispatch container Session ID listeners. Reproduce that
        // event explicitly; actual servlet-cookie acceptance is a separate gate.
        return new MockHttpSession() {
            @Override
            public String changeSessionId() {
                String old = getId();
                String next = super.changeSessionId();
                var listener =
                        (org.springframework.boot.web.servlet.ServletListenerRegistrationBean<?>)
                                context.getBean("lasSsoSessionLifecycleListener");
                ((jakarta.servlet.http.HttpSessionIdListener) listener.getListener())
                        .sessionIdChanged(new jakarta.servlet.http.HttpSessionEvent(this), old);
                return next;
            }
        };
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private long endedLogins() {
        return jdbc.sql("SELECT count(*) FROM laslog.local_login_sessions WHERE state='ENDED'")
                .query(Long.class)
                .single();
    }

    private LoginIdentity independentIdentity() {
        return jdbc.sql(
                        "SELECT login_id,browser_binding,sso_sid,security_epoch,absolute_expires_at FROM laslog.local_login_sessions WHERE state='ACTIVE'")
                .query(
                        (row, index) ->
                                new LoginIdentity(
                                        row.getObject("login_id", UUID.class),
                                        row.getObject("browser_binding", UUID.class),
                                        row.getString("sso_sid"),
                                        row.getString("security_epoch"),
                                        row.getObject(
                                                "absolute_expires_at",
                                                java.time.OffsetDateTime.class)))
                .single();
    }

    private void backchannelEnd(UUID sid) throws Exception {
        Instant now = Instant.now();
        String token =
                signed(
                        key,
                        new JWTClaimsSet.Builder()
                                .issuer(issuer)
                                .audience(CLIENT)
                                .issueTime(Date.from(now))
                                .expirationTime(Date.from(now.plusSeconds(120)))
                                .jwtID(UUID.randomUUID().toString())
                                .claim("sid", sid.toString())
                                .claim(
                                        "events",
                                        Map.of(
                                                "http://schemas.openid.net/event/backchannel-logout",
                                                Map.of()))
                                .build(),
                        "logout+jwt");
        mvc.perform(
                        post("/internal/oidc/backchannel-logout")
                                .contentType("application/x-www-form-urlencoded")
                                .param("logout_token", token))
                .andExpect(status().isNoContent());
    }

    private static String issueCode(Map<String, String> authorization, UUID sid) {
        String code = UUID.randomUUID().toString();
        CODES.put(code, new Grant(authorization.get("nonce"), sid));
        return code;
    }

    private static HttpClient browserHttp() {
        return HttpClient.newBuilder()
                .sslContext(tls.trust())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    private String browserBase() {
        return "https://127.0.0.1:" + port;
    }

    private record Login(MockHttpSession session, String state, String code, UUID sid) {}

    private record Grant(String nonce, UUID sid) {}

    private record LoginIdentity(
            UUID id,
            UUID binding,
            String sid,
            String epoch,
            java.time.OffsetDateTime absoluteDeadline) {}
}
