package org.las.log.identity.session.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.HttpSessionEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.session.EncryptedTokenSnapshot;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.TokenSnapshot;
import org.las.log.identity.session.TokenSnapshotCipher;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.sso.client.LasSsoAuthorizedClientRefresher;
import org.las.sso.client.LasSsoAuthorizedClientRefreshFilter;
import org.las.sso.client.LasSsoClientAutoConfiguration;
import org.las.sso.client.LasSsoClientErrorHandler;
import org.las.sso.client.LasSsoClientProperties;
import org.las.sso.client.LasSsoCurrentApplicationLogoutHandler;
import org.las.sso.client.LasSsoRevocationTaskSink;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Real loopback token endpoint + PostgreSQL; fixtures never authenticate a human or start SSO. */
@SpringBootTest(classes = {LasLogApplication.class, CustodySdkRefreshIntegrationTest.Fixture.class}, properties = {
        "laslog.sso-session-adapters.enabled=true", "laslog.sso-session-adapters.idle-lifetime=PT60S",
        "laslog.sso-session-adapters.absolute-lifetime=PT180S",
        "laslog.sso-refresh.enabled=true", "laslog.sso-refresh.timeout=PT2S"})
@Testcontainers(disabledWithoutDocker = true)
@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CustodySdkRefreshIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.4-alpine");
    @Autowired ApplicationContext context;
    @Autowired JdbcClient jdbc;
    @Autowired SessionCustodyMapper mapper;
    @Autowired PlatformTransactionManager transactions;
    @Autowired SessionTokenCustody custody;
    @Autowired CustodyAuthorizedClientRepository clients;
    @Autowired LasSsoAuthorizedClientRefresher refresher;
    @Autowired LasSsoClientProperties sdk;
    @Autowired LasSsoCurrentApplicationLogoutHandler logout;
    @Autowired LasSsoClientErrorHandler errors;
    @Autowired Registrations registrations;
    @Autowired MutableClock clock;
    private final TokenSnapshotCipher cipher = new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32]));
    private HttpServer server;
    private java.util.concurrent.ExecutorService httpExecutor;
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> submitted = new AtomicReference<>();
    private final AtomicReference<String> credential = new AtomicReference<>();
    private final AtomicReference<Endpoint> endpoint = new AtomicReference<>();
    private final AtomicReference<Throwable> serverFailure = new AtomicReference<>();
    @FunctionalInterface interface Endpoint { void respond(HttpExchange exchange) throws Exception; }

    @BeforeEach
    void reset() throws Exception {
        SecurityContextHolder.clearContext();
        jdbc.sql("TRUNCATE laslog.local_password_reauthentication,laslog.session_refresh_result_receipts,laslog.token_revocation_jobs,laslog.session_token_refresh_intents,"
                + "laslog.session_authorized_clients,laslog.local_login_sessions").update();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpExecutor = java.util.concurrent.Executors.newCachedThreadPool();
        server.setExecutor(httpExecutor);
        endpoint.set(exchange -> send(exchange, 200, valid("new-access", "new-refresh")));
        server.createContext("/oauth2/token", exchange -> {
            try {
                calls.incrementAndGet();
                submitted.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                credential.set(exchange.getRequestHeaders().getFirst("Authorization"));
                endpoint.get().respond(exchange);
            } catch (Throwable failure) { serverFailure.set(failure); }
            finally { exchange.close(); }
        });
        server.start();
        registrations.set("http://127.0.0.1:" + server.getAddress().getPort() + "/oauth2/token");
    }
    @AfterEach
    void stop() {
        SecurityContextHolder.clearContext();
        if (server != null) server.stop(0);
        if (httpExecutor != null) httpExecutor.shutdownNow();
        assertThat(serverFailure.get()).isNull();
    }

    @Test
    void actualSdkRefresherBeanSendsCommittedIntentAndStoresCurrentRevision() throws Exception {
        assertThat(context.getBeansOfType(LasSsoAuthorizedClientRefresher.class)).hasSize(1);
        assertThat(refresher).isInstanceOf(CustodyAuthorizedClientRefresher.class);
        var auth = auth(UUID.randomUUID(), "refresh-success");
        var request = establish(auth, "original", clock.time.plusSeconds(30));
        UUID login = jdbc.sql("SELECT login_id FROM laslog.local_login_sessions").query(UUID.class).single();
        endpoint.set(exchange -> {
            assertThat(jdbc.sql("SELECT state FROM laslog.session_token_refresh_intents").query(String.class).single()).isEqualTo("PENDING");
            assertThat(jdbc.sql("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE state='idle in transaction' "
                    + "AND datname=current_database())").query(Boolean.class).single()).isFalse();
            assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", auth, request)).isNull();
            send(exchange, 200, valid("new-access", "new-refresh"));
        });
        refresher.refresh(auth, request, new MockHttpServletResponse());
        OAuth2AuthorizedClient result = clients.loadAuthorizedClient("las-sso", auth, request);
        assertThat(result.getAccessToken().getTokenValue()).isEqualTo("new-access");
        assertThat(result.getRefreshToken().getTokenValue()).isEqualTo("new-refresh");
        assertThat(result.getPrincipalName()).isEqualTo(auth.getName());
        assertThat(jdbc.sql("SELECT revision FROM laslog.session_authorized_clients WHERE login_id=:id")
                .param("id", login).query(Long.class).single()).isOne();
        assertThat(count("session_refresh_result_receipts")).isOne();
        assertThat(calls).hasValue(1);
        assertThat(URLDecoder.decode(submitted.get(), StandardCharsets.UTF_8)).contains("grant_type=refresh_token", "refresh_token=original-refresh-secret");
        assertThat(credential.get()).isEqualTo("Basic " + Base64.getEncoder().encodeToString(
                "refresh-fixture:fixture-only-secret".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void freshAccessTokenCreatesNoIntentOrNetworkCall() {
        var auth = auth(UUID.randomUUID(), "fresh");
        var request = establish(auth, "fresh", clock.time.plusSeconds(600));
        refresher.refresh(auth, request, new MockHttpServletResponse());
        assertThat(calls).hasValue(0);
        assertThat(count("session_token_refresh_intents")).isZero();
    }

    @Test
    void missingRefreshCredentialRefusesWithoutNetworkAndSdkFilterEndsSession() throws Exception {
        var auth = auth(UUID.randomUUID(), "missing-refresh");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(new OAuth2AuthorizedClient(registrations.findByRegistrationId("las-sso"), auth.getName(),
                new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "no-rt-access", clock.time,
                        clock.time.plusSeconds(10), Set.of("openid"))), auth, request, new MockHttpServletResponse());
        SecurityContextHolder.getContext().setAuthentication(auth);
        var response = new MockHttpServletResponse();
        sdkFilter().doFilter(request, response, (req, res) -> { throw new AssertionError("must not pass protected use"); });
        assertThat(session.isInvalid()).isTrue();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(calls).hasValue(0);
    }

    @Test
    void sameLoginConcurrentRequestsAndIdRotationUseOnlyOneRefresh() throws Exception {
        var auth = auth(UUID.randomUUID(), "single-flight");
        var session = new MockHttpSession();
        var first = establish(auth, "single-flight", clock.time.plusSeconds(20), session);
        session.setAttribute("SPRING_SECURITY_CONTEXT", SecurityContextHolder.createEmptyContext());
        ((org.springframework.security.core.context.SecurityContext) session.getAttribute("SPRING_SECURITY_CONTEXT")).setAuthentication(auth);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        endpoint.set(exchange -> { entered.countDown(); await(release); send(exchange, 200, valid("merged-access", "merged-refresh")); });
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var leader = executor.submit(() -> refresher.refresh(auth, first, new MockHttpServletResponse()));
            await(entered);
            String oldId = session.getId();
            session.changeSessionId();
            listener().sessionIdChanged(new HttpSessionEvent(session), oldId);
            var joined = new CountDownLatch(1);
            var followerThread = new AtomicReference<Thread>();
            var follower = executor.submit(() -> {
                followerThread.set(Thread.currentThread());
                joined.countDown();
                refresher.refresh(auth, request(session), new MockHttpServletResponse());
            });
            await(joined);
            boolean awaitingFlight = false;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            while (System.nanoTime() < deadline) {
                awaitingFlight = java.util.Arrays.stream(followerThread.get().getStackTrace())
                        .anyMatch(frame -> frame.getClassName().equals(CompletableFuture.class.getName())
                                && frame.getMethodName().equals("timedGet"));
                if (awaitingFlight) break;
                Thread.sleep(5);
            }
            assertThat(awaitingFlight).isTrue();
            release.countDown();
            leader.get(5, TimeUnit.SECONDS);
            follower.get(5, TimeUnit.SECONDS);
        }
        assertThat(calls).hasValue(1);
        assertThat(count("session_token_refresh_intents")).isOne();
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", auth, request(session))).isNotNull();
    }

    @Test
    void independentBrowsersNeverCoalesceBySubject() throws Exception {
        var auth = auth(UUID.randomUUID(), "same-sso-sid");
        var first = establish(auth, "browser-a", clock.time.plusSeconds(20));
        var second = establish(auth, "browser-b", clock.time.plusSeconds(20));
        var entered = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        endpoint.set(exchange -> { entered.countDown(); await(release); send(exchange, 200, valid("browser-access", "browser-refresh")); });
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> refresher.refresh(auth, first, new MockHttpServletResponse()));
            var b = executor.submit(() -> refresher.refresh(auth, second, new MockHttpServletResponse()));
            await(entered); release.countDown();
            a.get(5, TimeUnit.SECONDS); b.get(5, TimeUnit.SECONDS);
        }
        assertThat(calls).hasValue(2);
        assertThat(count("session_token_refresh_intents")).isEqualTo(2);
    }

    @Test
    void sdkFilterPassesSuccessfulRefreshOnlyAfterFreshClientReload() throws Exception {
        var auth = auth(UUID.randomUUID(), "sdk-filter-success");
        var request = establish(auth, "old", clock.time.plusSeconds(20));
        SecurityContextHolder.getContext().setAuthentication(auth);
        AtomicInteger protectedCalls = new AtomicInteger();
        sdkFilter().doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            OAuth2AuthorizedClient saved = clients.loadAuthorizedClient("las-sso", auth, request);
            assertThat(saved.getAccessToken().getTokenValue()).isEqualTo("new-access");
            assertThat(jdbc.sql("SELECT state FROM laslog.session_token_refresh_intents").query(String.class).single()).isEqualTo("APPLIED");
            protectedCalls.incrementAndGet();
        });
        assertThat(protectedCalls).hasValue(1);
        assertThat(calls).hasValue(1);
    }

    @Test
    void expiredRefreshCredentialCreatesNoIntentAndEndsLogin() {
        var auth = auth(UUID.randomUUID(), "expired-rt");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(new OAuth2AuthorizedClient(registrations.findByRegistrationId("las-sso"), auth.getName(),
                new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "expired-rt-access", clock.time.minusSeconds(30),
                        clock.time.plusSeconds(10), Set.of("openid")),
                new OAuth2RefreshToken("expired-refresh", clock.time.minusSeconds(30), clock.time)), auth, request, new MockHttpServletResponse());
        assertSafeFailure(() -> refresher.refresh(auth, request, new MockHttpServletResponse()));
        assertThat(calls).hasValue(0);
        assertThat(count("session_token_refresh_intents")).isZero();
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void malformedSuccessCannotExpandScopesOrInventAnAccessDeadline() {
        for (String payload : List.of(
                "{\"access_token\":\"bad\",\"token_type\":\"Bearer\",\"expires_in\":900,\"scope\":\"openid admin\"}",
                "{\"access_token\":\"bad\",\"token_type\":\"Bearer\",\"expires_in\":\"900\"}",
                "{\"access_token\":\"bad\",\"token_type\":\"MAC\",\"expires_in\":900}",
                "{\"access_token\":\"bad\",\"token_type\":\"Bearer\",\"expires_in\":0}")) {
            var auth = auth(UUID.randomUUID(), UUID.randomUUID().toString());
            var request = establish(auth, "old", clock.time.plusSeconds(20));
            endpoint.set(exchange -> send(exchange, 200, payload));
            assertSafeFailure(() -> refresher.refresh(auth, request, new MockHttpServletResponse()));
        }
        assertThat(calls).hasValue(4);
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("session_refresh_result_receipts")).isZero();
    }

    @Test
    void logoutWhileRemoteCallWaitsQueuesReturnedTokensWithoutReopening() throws Exception {
        var auth = auth(UUID.randomUUID(), "remote-logout");
        var session = new MockHttpSession();
        var request = establish(auth, "old", clock.time.plusSeconds(20), session);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        endpoint.set(exchange -> { entered.countDown(); await(release); send(exchange, 200, valid("late-access", "late-refresh")); });
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var refresh = executor.submit(() -> refresher.refresh(auth, request, new MockHttpServletResponse()));
            await(entered);
            logout.logout(request, new MockHttpServletResponse(), auth);
            assertThat(session.isInvalid()).isTrue();
            release.countDown();
            assertThatThrownBy(() -> refresh.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(OAuth2AuthorizationException.class);
        }
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isEqualTo(2);
        assertThat(jobTokens()).containsExactlyInAnyOrder("old-access-secret", "late-access");
        assertThat(jdbc.sql("SELECT state FROM laslog.session_token_refresh_intents").query(String.class).single()).isEqualTo("QUEUED");
    }

    @Test
    void resultSaveFailureKeepsBothKnownSnapshotsForSameProcessRepair() {
        var auth = auth(UUID.randomUUID(), "save-fault");
        var session = new MockHttpSession();
        var request = establish(auth, "old", clock.time.plusSeconds(20), session);
        jdbc.sql("ALTER TABLE laslog.session_authorized_clients ADD CONSTRAINT fixture_no_refresh CHECK(revision=0)").update();
        try {
            assertSafeFailure(() -> refresher.refresh(auth, request, new MockHttpServletResponse()));
            assertThat(session.isInvalid()).isTrue();
        } finally { jdbc.sql("ALTER TABLE laslog.session_authorized_clients DROP CONSTRAINT fixture_no_refresh").update(); }
        custody.recoverInvalidated();
        assertThat(jobTokens()).containsExactlyInAnyOrder("old-access-secret", "new-access");
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(calls).hasValue(1);
    }

    @Test
    void remoteSuccessBeforeFirstDatabaseReadFailureRetainsReturnedTokensForRepair() {
        var auth = auth(UUID.randomUUID(), "completion-first-read");
        var session = new MockHttpSession();
        var request = establish(auth, "old", clock.time.plusSeconds(20), session);
        endpoint.set(exchange -> {
            jdbc.sql("ALTER TABLE laslog.bff_process_generation RENAME TO fixture_missing_marker").update();
            send(exchange, 200, valid("received-access", "received-refresh"));
        });
        try {
            assertSafeFailure(() -> refresher.refresh(auth, request, new MockHttpServletResponse()));
            assertThat(session.isInvalid()).isTrue();
            assertThat(count("session_authorized_clients")).isOne();
        } finally { jdbc.sql("ALTER TABLE laslog.fixture_missing_marker RENAME TO bff_process_generation").update(); }
        custody.recoverInvalidated();
        assertThat(jobTokens()).containsExactlyInAnyOrder("old-access-secret", "received-access");
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(jdbc.sql("SELECT state FROM laslog.session_token_refresh_intents").query(String.class).single()).isEqualTo("QUEUED");
    }

    @Test
    void staleRevisionAfterHttpQueuesKnownResultInsteadOfReportingSuccess() {
        var auth = auth(UUID.randomUUID(), "stale-cas");
        var request = establish(auth, "old", clock.time.plusSeconds(20));
        endpoint.set(exchange -> {
            jdbc.sql("UPDATE laslog.session_authorized_clients SET revision=revision+1").update();
            send(exchange, 200, valid("stale-access", "stale-refresh"));
        });
        assertSafeFailure(() -> refresher.refresh(auth, request, new MockHttpServletResponse()));
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(jobTokens()).containsExactlyInAnyOrder("old-access-secret", "stale-access");
        assertThat(jdbc.sql("SELECT disposition FROM laslog.session_refresh_result_receipts").query(String.class).single()).isEqualTo("QUEUED");
    }

    @Test
    void committedIntentFailureDoesNotSendRefreshToken() {
        var auth = auth(UUID.randomUUID(), "intent-fault");
        var request = establish(auth, "old", clock.time.plusSeconds(20));
        jdbc.sql("ALTER TABLE laslog.session_token_refresh_intents ADD CONSTRAINT fixture_reject_intent CHECK(false)").update();
        try { assertSafeFailure(() -> refresher.refresh(auth, request, new MockHttpServletResponse())); }
        finally { jdbc.sql("ALTER TABLE laslog.session_token_refresh_intents DROP CONSTRAINT fixture_reject_intent").update(); }
        assertThat(calls).hasValue(0);
        assertThat(count("session_token_refresh_intents")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void remoteInvalidGrantHasFixedErrorAndEndsLocalLogin() {
        endpoint.set(exchange -> send(exchange, 400, "{\"error\":\"invalid_grant\",\"error_description\":\"secret-remote-description\"}"));
        var auth = auth(UUID.randomUUID(), "invalid-grant");
        var session = new MockHttpSession();
        var request = establish(auth, "old", clock.time.plusSeconds(20), session);
        assertThatThrownBy(() -> refresher.refresh(auth, request, new MockHttpServletResponse()))
                .isInstanceOfSatisfying(OAuth2AuthorizationException.class, failure -> {
                    assertThat(failure.getError().getErrorCode()).isEqualTo("invalid_grant");
                    assertThat(failure).hasNoCause();
                    assertThat(failure.getMessage()).doesNotContain("secret-remote-description");
                });
        assertThat(session.isInvalid()).isTrue();
        assertThat(jdbc.sql("SELECT state FROM laslog.session_token_refresh_intents").query(String.class).single()).isEqualTo("UNCERTAIN");
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void remoteUnavailableReturnsSdk503WithoutPassingProtectedUseOrRetainingLogin() throws Exception {
        endpoint.set(exchange -> send(exchange, 503, "{\"error\":\"temporarily_unavailable\"}"));
        var auth = auth(UUID.randomUUID(), "unavailable");
        var session = new MockHttpSession();
        var request = establish(auth, "old", clock.time.plusSeconds(20), session);
        SecurityContextHolder.getContext().setAuthentication(auth);
        var response = new MockHttpServletResponse();
        sdkFilter().doFilter(request, response, (req, res) -> { throw new AssertionError("no protected use"); });
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void slowBodyIsBoundedAndNeverRetriesRotatingCredential() throws Exception {
        var headers = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        endpoint.set(exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, 0);
            exchange.getResponseBody().write("{".getBytes(StandardCharsets.UTF_8));
            exchange.getResponseBody().flush();
            headers.countDown(); await(release);
        });
        var auth = auth(UUID.randomUUID(), "slow-body");
        var session = new MockHttpSession();
        var request = establish(auth, "old", clock.time.plusSeconds(20), session);
        long began = System.nanoTime();
        try { assertSafeFailure(() -> refresher.refresh(auth, request, new MockHttpServletResponse())); }
        finally { release.countDown(); }
        assertThat(headers.getCount()).isZero();
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began)).isLessThan(4500);
        assertThat(calls).hasValue(1);
        assertThat(session.isInvalid()).isTrue();
        assertThat(jdbc.sql("SELECT state FROM laslog.session_token_refresh_intents").query(String.class).single()).isEqualTo("UNCERTAIN");
    }

    @Test
    void redirectDoesNotForwardClientOrRefreshCredential() throws Exception {
        AtomicInteger redirected = new AtomicInteger();
        server.createContext("/steal", exchange -> { redirected.incrementAndGet(); exchange.close(); });
        endpoint.set(exchange -> {
            exchange.getResponseHeaders().set("Location", "/steal");
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(302, -1);
        });
        var auth = auth(UUID.randomUUID(), "redirect");
        assertSafeFailure(() -> refresher.refresh(auth, establish(auth, "old", clock.time.plusSeconds(20)), new MockHttpServletResponse()));
        assertThat(redirected).hasValue(0);
        assertThat(calls).hasValue(1);
    }

    @Test
    void oversizedAndDuplicateJsonAreRefusedWithSafeErrors() {
        var auth = auth(UUID.randomUUID(), "oversize");
        var first = establish(auth, "old", clock.time.plusSeconds(20));
        endpoint.set(exchange -> send(exchange, 200, "{\"access_token\":\"" + "x".repeat(140000) + "\"}"));
        assertSafeFailure(() -> refresher.refresh(auth, first, new MockHttpServletResponse()));
        var secondAuth = auth(UUID.randomUUID(), "duplicates");
        var second = establish(secondAuth, "other", clock.time.plusSeconds(20));
        endpoint.set(exchange -> send(exchange, 200, "{\"access_token\":\"a\",\"access_token\":\"b\",\"token_type\":\"Bearer\",\"expires_in\":900}"));
        assertSafeFailure(() -> refresher.refresh(secondAuth, second, new MockHttpServletResponse()));
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(calls).hasValue(2);
    }

    @Test
    void omittedRefreshTokenPreservesOldCredentialDeadlineAndScopes() {
        endpoint.set(exchange -> send(exchange, 200, "{\"access_token\":\"access-only\",\"token_type\":\"Bearer\",\"expires_in\":900}"));
        var auth = auth(UUID.randomUUID(), "omitted-rt");
        var request = establish(auth, "old", clock.time.plusSeconds(20));
        var deadline = clock.time.plusSeconds(86400);
        refresher.refresh(auth, request, new MockHttpServletResponse());
        OAuth2AuthorizedClient result = clients.loadAuthorizedClient("las-sso", auth, request);
        assertThat(result.getRefreshToken().getTokenValue()).isEqualTo("old-refresh-secret");
        assertThat(result.getRefreshToken().getExpiresAt()).isEqualTo(deadline);
        assertThat(result.getAccessToken().getScopes()).containsExactlyInAnyOrder("openid", "profile");
    }

    @Test
    void networkLatencyDoesNotExtendTokenOrSessionOrPasswordEvidence() throws Exception {
        var auth = auth(UUID.randomUUID(), "evidence");
        var originalId = ((org.springframework.security.oauth2.core.oidc.user.OidcUser) auth.getPrincipal()).getIdToken();
        var session = new MockHttpSession();
        var request = establish(auth, "old", clock.time.plusSeconds(20), session);
        Instant start = clock.time;
        Instant rtDeadline = start.plusSeconds(86400);
        endpoint.set(exchange -> {
            clock.time = start.plusSeconds(15);
            send(exchange, 200, "{\"access_token\":\"timed-access\",\"refresh_token\":\"timed-refresh\",\"token_type\":\"Bearer\","
                    + "\"expires_in\":900,\"scope\":\"openid profile\",\"id_token\":\"untrusted-new-password-evidence\"}");
        });
        refresher.refresh(auth, request, new MockHttpServletResponse());
        OAuth2AuthorizedClient result = clients.loadAuthorizedClient("las-sso", auth, request);
        assertThat(result.getAccessToken().getExpiresAt()).isEqualTo(start.plusSeconds(900));
        assertThat(result.getRefreshToken().getExpiresAt()).isEqualTo(rtDeadline);
        assertThat(((org.springframework.security.oauth2.core.oidc.user.OidcUser) auth.getPrincipal()).getIdToken()).isSameAs(originalId);
        assertThat(originalId.getClaimAsInstant("auth_time")).isEqualTo(start.minusSeconds(200).truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
        assertThat(jdbc.sql("SELECT absolute_expires_at FROM laslog.local_login_sessions").query(java.time.OffsetDateTime.class)
                .single().toInstant()).isEqualTo(start.plusSeconds(180));
    }

    @Test
    void responseAtAbsoluteDeadlineQueuesResultAndDoesNotRestoreLogin() {
        var auth = auth(UUID.randomUUID(), "expired-response");
        var session = new MockHttpSession();
        var request = establish(auth, "old", clock.time.plusSeconds(20), session);
        Instant deadline = clock.time.plusSeconds(180);
        endpoint.set(exchange -> { clock.time = deadline; send(exchange, 200, valid("expired-access", "expired-refresh")); });
        assertSafeFailure(() -> refresher.refresh(auth, request, new MockHttpServletResponse()));
        assertThat(session.isInvalid()).isTrue();
        assertThat(jobTokens()).containsExactlyInAnyOrder("old-access-secret", "expired-access");
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void processRestartDuringHttpQueuesKnownLateResultWithoutRestoringGeneration() throws Exception {
        var auth = auth(UUID.randomUUID(), "restart-during-http");
        var request = establish(auth, "old", clock.time.plusSeconds(20));
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        endpoint.set(exchange -> { entered.countDown(); await(release); send(exchange, 200, valid("restart-access", "restart-refresh")); });
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var refresh = executor.submit(() -> refresher.refresh(auth, request, new MockHttpServletResponse()));
            await(entered);
            new SessionTokenCustody(mapper,cipher,transactions,new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos())).start();
            release.countDown();
            assertThatThrownBy(() -> refresh.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(OAuth2AuthorizationException.class);
        }
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(jobTokens()).containsExactlyInAnyOrder("old-access-secret", "restart-access");
    }

    private void assertSafeFailure(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOf(OAuth2AuthorizationException.class).hasNoCause()
                .hasMessageNotContaining("refresh-secret").hasMessageNotContaining("fixture-only-secret");
    }
    private LasSsoAuthorizedClientRefreshFilter sdkFilter() {
        return new LasSsoAuthorizedClientRefreshFilter(sdk, refresher, clients, errors);
    }
    private CustodySessionLifecycleListener listener() {
        return (CustodySessionLifecycleListener) ((ServletListenerRegistrationBean<?>)
                context.getBean("lasSsoSessionLifecycleListener")).getListener();
    }
    private List<String> jobTokens() {
        return jdbc.sql("SELECT login_id,process_generation,key_id,nonce,ciphertext FROM laslog.token_revocation_jobs")
                .query((row, index) -> cipher.decrypt(row.getObject("process_generation", UUID.class),
                        row.getObject("login_id", UUID.class), "las-sso", new EncryptedTokenSnapshot(row.getString("key_id"),
                                row.getBytes("nonce"), row.getBytes("ciphertext"))).accessToken().value()).list();
    }
    private long count(String table) { return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single(); }
    private OAuth2AuthenticationToken auth(UUID subject, String sid) {
        var id = new OidcIdToken("original-id-fixture", clock.time, clock.time.plusSeconds(900),
                Map.of("iss", "https://auth.example", "sub", subject.toString(), "sid", sid,
                        "aud", List.of("refresh-fixture"), "auth_time", clock.time.minusSeconds(200).getEpochSecond()));
        var user = new DefaultOidcUser(Set.of(new OidcUserAuthority(id)), id, "sub");
        return new OAuth2AuthenticationToken(user, user.getAuthorities(), "las-sso");
    }
    private MockHttpServletRequest establish(OAuth2AuthenticationToken auth, String label, Instant expires) {
        return establish(auth, label, expires, new MockHttpSession());
    }
    private MockHttpServletRequest establish(OAuth2AuthenticationToken auth, String label, Instant expires, MockHttpSession session) {
        var request = request(session);
        clients.saveAuthorizedClient(new OAuth2AuthorizedClient(registrations.findByRegistrationId("las-sso"), auth.getName(),
                new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, label + "-access-secret", clock.time.minusSeconds(30),
                        expires, Set.of("openid", "profile")),
                new OAuth2RefreshToken(label + "-refresh-secret", clock.time.minusSeconds(30), clock.time.plusSeconds(86400))),
                auth, request, new MockHttpServletResponse());
        return request;
    }
    private static MockHttpServletRequest request(MockHttpSession session) {
        var request = new MockHttpServletRequest(); request.setSession(session); request.setRequestURI("/api/protected-fixture"); return request;
    }
    private static String valid(String at, String rt) {
        return "{\"access_token\":\"" + at + "\",\"refresh_token\":\"" + rt
                + "\",\"token_type\":\"Bearer\",\"expires_in\":900,\"scope\":\"openid profile\"}";
    }
    private static void send(HttpExchange exchange, int status, String json) throws Exception {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length); exchange.getResponseBody().write(bytes);
    }
    private static void await(CountDownLatch latch) throws InterruptedException {
        if (!latch.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("fixture wait expired");
    }
    static final class MutableClock extends Clock {
        volatile Instant time = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return time; }
    }
    static final class Registrations implements ClientRegistrationRepository {
        volatile ClientRegistration current;
        void set(String uri) {
            current = ClientRegistration.withRegistrationId("las-sso").clientId("refresh-fixture")
                    .clientSecret("fixture-only-secret").clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("https://log.example/login/oauth2/code/las-sso")
                    .authorizationUri("https://auth.example/oauth2/authorize").tokenUri(uri)
                    .jwkSetUri("https://auth.example/oauth2/jwks").issuerUri("https://auth.example")
                    .scope("openid", "profile").userNameAttributeName("sub").build();
        }
        @Override public ClientRegistration findByRegistrationId(String id) { return "las-sso".equals(id) ? current : null; }
    }
    @TestConfiguration(proxyBeanMethods = false)
    @Import({CustodySessionAdapterConfiguration.class, CustodyRefreshConfiguration.class, FixedSdkConfigurationImport.class})
    static class Fixture {
        @Bean(name = "custodySessionClock") MutableClock clock() { return new MutableClock(); }
        @Bean @org.springframework.context.annotation.Primary org.las.log.time.TimeAuthority sdkTime(MutableClock clock){return new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos());}
        @Bean(initMethod = "start") SessionTokenCustody fixtureCustody(SessionCustodyMapper mapper, PlatformTransactionManager tm, org.las.log.time.TimeAuthority authority) {
            return new SessionTokenCustody(mapper,new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32])),tm,authority);
        }
        @Bean Registrations registrations() { var value = new Registrations(); value.set("https://auth.example/oauth2/token"); return value; }
        @Bean LasSsoRevocationTaskSink sink() { return (registration, token, hint) -> { }; }
    }
}
