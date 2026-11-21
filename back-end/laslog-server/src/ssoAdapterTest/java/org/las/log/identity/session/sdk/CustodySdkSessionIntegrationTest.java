package org.las.log.identity.session.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.http.HttpSessionEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.TokenSnapshotCipher;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.sso.client.LasSsoAuthenticationSuccessHandler;
import org.las.sso.client.LasSsoAuthorizedClientRepository;
import org.las.sso.client.LasSsoBackChannelSessionStore;
import org.las.sso.client.LasSsoClientAutoConfiguration;
import org.las.sso.client.LasSsoClientErrorHandler;
import org.las.sso.client.LasSsoClientProperties;
import org.las.sso.client.LasSsoCurrentApplicationLogoutHandler;
import org.las.sso.client.LasSsoRevocationTaskSink;
import org.las.sso.client.LasSsoSessionLifecycleListener;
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
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** SDK public APIs invoked with fixture identities; no OP, browser login or permissive route. */
@SpringBootTest(classes = {LasLogApplication.class, CustodySdkSessionIntegrationTest.Fixture.class}, properties = {
        "laslog.sso-session-adapters.enabled=true",
        "laslog.sso-session-adapters.idle-lifetime=PT60S",
        "laslog.sso-session-adapters.absolute-lifetime=PT180S"})
@Testcontainers(disabledWithoutDocker = true)
@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CustodySdkSessionIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.4-alpine");
    @Autowired ApplicationContext context;
    @Autowired SessionCustodyMapper mapper;
    @Autowired JdbcClient jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ClientRegistrationRepository registrations;
    @Autowired LasSsoClientProperties sdk;
    @Autowired LasSsoBackChannelSessionStore indexes;
    @Autowired LasSsoCurrentApplicationLogoutHandler sdkLogout;
    @Autowired LasSsoClientErrorHandler errors;
    @Autowired SessionTokenCustody configuredCustody;
    @Autowired MutableClock clock;
    private final TokenSnapshotCipher cipher = new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32]));
    private SessionTokenCustody custody;
    private CustodyAuthorizedClientRepository clients;
    private CustodySessionLifecycleListener lifecycle;

    @BeforeEach
    void reset() {
        SecurityContextHolder.clearContext();
        jdbc.sql("TRUNCATE laslog.local_password_reauthentication,laslog.session_refresh_result_receipts,laslog.token_revocation_jobs,laslog.session_token_refresh_intents,"
                + "laslog.session_authorized_clients,laslog.local_login_sessions").update();
        custody = configuredCustody;
        clients = context.getBean(CustodyAuthorizedClientRepository.class);
        lifecycle = (CustodySessionLifecycleListener) ((ServletListenerRegistrationBean<?>)
                context.getBean("lasSsoSessionLifecycleListener")).getListener();
    }

    @Test
    void autoConfigurationActuallyUsesCustomRepositoryAndLifecycleBean() {
        assertThat(context.getBeansOfType(LasSsoAuthorizedClientRepository.class)).hasSize(1);
        assertThat(context.getBean(LasSsoAuthorizedClientRepository.class)).isInstanceOf(CustodyAuthorizedClientRepository.class);
        var listener = (ServletListenerRegistrationBean<?>) context.getBean("lasSsoSessionLifecycleListener");
        assertThat(listener.getListener()).isInstanceOf(CustodySessionLifecycleListener.class);
        assertThat(context.getBean(LasSsoCurrentApplicationLogoutHandler.class)).isSameAs(sdkLogout);
        assertThat(context.getBeansOfType(org.springframework.security.web.SecurityFilterChain.class)).hasSize(1);
        var auth = authentication(UUID.randomUUID(), "bean-owned-sid");
        var request = request(new MockHttpSession());
        LasSsoAuthorizedClientRepository selected = context.getBean(LasSsoAuthorizedClientRepository.class);
        selected.saveAuthorizedClient(client(auth, "actual-bean"), auth, request, new MockHttpServletResponse());
        sdkLogout.logout(request, new MockHttpServletResponse(), auth);
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void saveBeforeSdkSuccessUnregisterDoesNotEndFreshCustody() throws Exception {
        var auth = authentication(UUID.randomUUID(), "sdk-success");
        var request = request(new MockHttpSession());
        clients.saveAuthorizedClient(client(auth, "success"), auth, request, new MockHttpServletResponse());
        AtomicInteger delegateCalls = new AtomicInteger();
        var logout = new LasSsoCurrentApplicationLogoutHandler(registrations, clients, sdk, fixtureSink());
        new LasSsoAuthenticationSuccessHandler(sdk, indexes, logout, errors,
                (req, res, principal) -> delegateCalls.incrementAndGet())
                .onAuthenticationSuccess(request, new MockHttpServletResponse(), auth);
        assertThat(delegateCalls).hasValue(1);
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", auth, request)).isNotNull();
        assertThat(count("token_revocation_jobs")).isZero();
    }

    @Test
    void independentBrowsersRoundTripCompleteClientWithoutPlaintextStorage() {
        UUID subject = UUID.randomUUID();
        var auth = authentication(subject, "same-sso-sid");
        var first = request(new MockHttpSession());
        var second = request(new MockHttpSession());
        clients.saveAuthorizedClient(client(auth, "first"), auth, first, new MockHttpServletResponse());
        clients.saveAuthorizedClient(client(auth, "second"), auth, second, new MockHttpServletResponse());
        OAuth2AuthorizedClient loaded = clients.loadAuthorizedClient("las-sso", auth, first);
        assertThat(loaded.getPrincipalName()).isEqualTo(subject.toString());
        assertThat(loaded.getClientRegistration()).isSameAs(registrations.findByRegistrationId("las-sso"));
        assertThat(loaded.getAccessToken().getTokenType()).isEqualTo(OAuth2AccessToken.TokenType.BEARER);
        assertThat(loaded.getAccessToken().getScopes()).containsExactlyInAnyOrder("openid", "profile");
        assertThat(loaded.getRefreshToken().getExpiresAt()).isEqualTo(clock.time.plusSeconds(86400));
        OAuth2AuthorizedClient other = clients.loadAuthorizedClient("las-sso", auth, second);
        assertThat(other.getAccessToken().getTokenValue()).isEqualTo("second-access-secret");
        for (byte[] encrypted : jdbc.sql("SELECT ciphertext FROM laslog.session_authorized_clients").query(byte[].class).list()) {
            assertThat(new String(encrypted, java.nio.charset.StandardCharsets.ISO_8859_1))
                    .doesNotContain("access-secret", "refresh-secret");
        }
        assertThat(count("local_login_sessions")).isEqualTo(2);
    }

    @Test
    void successfulIdRotationPreservesLoginAndCiphertextWithSdkReindex() {
        var auth = authentication(UUID.randomUUID(), "rotate-sid");
        MockHttpSession session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "rotate"), auth, request, new MockHttpServletResponse());
        session.setAttribute("SPRING_SECURITY_CONTEXT", SecurityContextHolder.createEmptyContext());
        ((org.springframework.security.core.context.SecurityContext) session.getAttribute("SPRING_SECURITY_CONTEXT"))
                .setAuthentication(auth);
        UUID loginId = jdbc.sql("SELECT login_id FROM laslog.local_login_sessions").query(UUID.class).single();
        byte[] ciphertext = jdbc.sql("SELECT ciphertext FROM laslog.session_authorized_clients").query(byte[].class).single();
        String oldId = session.getId();
        session.changeSessionId();
        lifecycle.sessionIdChanged(new HttpSessionEvent(session), oldId);
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", auth, request)).isNotNull();
        assertThat(jdbc.sql("SELECT login_id FROM laslog.local_login_sessions").query(UUID.class).single()).isEqualTo(loginId);
        assertThat(jdbc.sql("SELECT ciphertext FROM laslog.session_authorized_clients").query(byte[].class).single()).isEqualTo(ciphertext);
        assertThat(count("token_revocation_jobs")).isZero();
    }

    @Test
    void copiedBindingCannotAuthorizeAnotherHttpSession() {
        var auth = authentication(UUID.randomUUID(), "copy-sid");
        var session = new MockHttpSession();
        var first = request(session);
        clients.saveAuthorizedClient(client(auth, "copy"), auth, first, new MockHttpServletResponse());
        var copy = new MockHttpSession();
        session.getAttributeNames().asIterator().forEachRemaining(name -> copy.setAttribute(name, session.getAttribute(name)));
        assertThatThrownBy(() -> clients.loadAuthorizedClient("las-sso", auth, request(copy)))
                .isInstanceOf(SecurityStateException.class).hasNoCause();
        assertThat(copy.isInvalid()).isTrue();
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", auth, first)).isNotNull();
        assertThat(count("session_authorized_clients")).isOne();
    }

    @Test
    void wrongSubjectNeverReadsTokensAndEndsLocalSession() {
        var auth = authentication(UUID.randomUUID(), "mismatch-sid");
        var request = request(new MockHttpSession());
        clients.saveAuthorizedClient(client(auth, "owner"), auth, request, new MockHttpServletResponse());
        assertThatThrownBy(() -> clients.loadAuthorizedClient("las-sso",
                authentication(UUID.randomUUID(), "mismatch-sid"), request)).isInstanceOf(SecurityStateException.class);
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void delayedSaveAfterLogoutCannotCreateAnotherSessionOrLogin() {
        var auth = authentication(UUID.randomUUID(), "late-save");
        var session = new MockHttpSession();
        var request = request(session);
        var client = client(auth, "late-save");
        clients.saveAuthorizedClient(client, auth, request, new MockHttpServletResponse());
        sdkLogout.logout(request, new MockHttpServletResponse(), auth);
        assertThatThrownBy(() -> clients.saveAuthorizedClient(client, auth, request, new MockHttpServletResponse()))
                .isInstanceOf(SecurityStateException.class);
        assertThat(request.getSession(false)).isNull();
        assertThat(count("local_login_sessions")).isOne();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void simultaneousInitialSavesEstablishOnlyOneStableLogin() throws Exception {
        var auth = authentication(UUID.randomUUID(), "initial-race");
        var session = new MockHttpSession();
        var client = client(auth, "initial-race");
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> initialSaveAfter(start, client, auth, session));
            var second = executor.submit(() -> initialSaveAfter(start, client, auth, session));
            start.countDown();
            first.get(10, java.util.concurrent.TimeUnit.SECONDS);
            second.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(count("local_login_sessions")).isOne();
        assertThat(count("session_authorized_clients")).isOne();
        assertThat(count("token_revocation_jobs")).isZero();
    }

    private void initialSaveAfter(java.util.concurrent.CountDownLatch start, OAuth2AuthorizedClient client,
            OAuth2AuthenticationToken auth, MockHttpSession session) {
        try {
            if (!start.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException();
            clients.saveAuthorizedClient(client, auth, request(session), new MockHttpServletResponse());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException();
        }
    }

    @Test
    void concurrentSaveAndSdkLogoutCannotLeaveUsableAuthorization() throws Exception {
        var auth = authentication(UUID.randomUUID(), "concurrent-exit");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "concurrent-exit"), auth, request, new MockHttpServletResponse());
        var client = client(auth, "concurrent-exit");
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var save = executor.submit(() -> {
                try {
                    if (!start.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException();
                    clients.saveAuthorizedClient(client, auth, request, new MockHttpServletResponse());
                } catch (SecurityStateException | IllegalStateException ignored) { /* losing save refuses */ }
                catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new IllegalStateException(); }
            });
            var logout = executor.submit(() -> {
                try {
                    if (!start.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException();
                    sdkLogout.logout(request, new MockHttpServletResponse(), auth);
                } catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new IllegalStateException(); }
            });
            start.countDown();
            save.get(10, java.util.concurrent.TimeUnit.SECONDS);
            logout.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        custody.recoverInvalidated();
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(jdbc.sql("SELECT state FROM laslog.local_login_sessions").query(String.class).single()).isEqualTo("ENDED");
        assertThat(count("token_revocation_jobs")).isGreaterThanOrEqualTo(1);
    }

    @Test
    void anonymousReadCreatesNoSessionAndWrongRegistrationCannotReadOwnedTokens() {
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", null, new MockHttpServletRequest()))
                .isNull();
        assertThat(count("local_login_sessions")).isZero();
        var auth = authentication(UUID.randomUUID(), "wrong-registration");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "wrong-registration"), auth, request, new MockHttpServletResponse());
        assertThatThrownBy(() -> clients.loadAuthorizedClient("other", auth, request))
                .isInstanceOf(SecurityStateException.class).hasNoCause();
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void exactIdleExpiryCannotBeExtendedByTheNextRequest() {
        var auth = authentication(UUID.randomUUID(), "idle-expiry");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "idle-expiry"), auth, request, new MockHttpServletResponse());
        clock.time = clock.time.plusSeconds(60);
        assertThatThrownBy(() -> clients.loadAuthorizedClient("las-sso", auth, request))
                .isInstanceOf(SecurityStateException.class);
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void removalClearsHttpSessionEvenWithoutSdkLogoutHandler() {
        var auth = authentication(UUID.randomUUID(), "removal");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "removal"), auth, request, new MockHttpServletResponse());
        clients.removeAuthorizedClient("las-sso", auth, request, new MockHttpServletResponse());
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", auth, request)).isNull();
    }

    @Test
    void failedInitialReadRetainsReceivedTokensBeforeSaveIsAttempted() {
        var auth = authentication(UUID.randomUUID(), "first-read-fault");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "first-read"), auth, request, new MockHttpServletResponse());
        jdbc.sql("ALTER TABLE laslog.session_authorized_clients RENAME TO fixture_unavailable_clients").update();
        try {
            assertThatThrownBy(() -> clients.saveAuthorizedClient(client(auth, "received-before-read"), auth,
                    request, new MockHttpServletResponse())).isInstanceOf(SecurityStateException.class);
            assertThat(session.isInvalid()).isTrue();
        } finally {
            jdbc.sql("ALTER TABLE laslog.fixture_unavailable_clients RENAME TO session_authorized_clients").update();
        }
        custody.recoverInvalidated();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isEqualTo(2);
        var snapshots = jdbc.sql("SELECT login_id,process_generation,key_id,nonce,ciphertext FROM laslog.token_revocation_jobs")
                .query((row, index) -> cipher.decrypt(row.getObject("process_generation", UUID.class),
                        row.getObject("login_id", UUID.class), "las-sso",
                        new org.las.log.identity.session.EncryptedTokenSnapshot(row.getString("key_id"),
                                row.getBytes("nonce"), row.getBytes("ciphertext")))).list();
        assertThat(snapshots.stream().map(value -> value.accessToken().value()))
                .containsExactlyInAnyOrder("first-read-access-secret", "received-before-read-access-secret");
    }

    @Test
    void repeatedIdenticalSaveIsIdempotentButReplacementNeedsRefreshIntent() {
        var auth = authentication(UUID.randomUUID(), "save-sid");
        var request = request(new MockHttpSession());
        var client = client(auth, "initial");
        clients.saveAuthorizedClient(client, auth, request, new MockHttpServletResponse());
        clients.saveAuthorizedClient(client, auth, request, new MockHttpServletResponse());
        assertThat(count("session_authorized_clients")).isOne();
        assertThatThrownBy(() -> clients.saveAuthorizedClient(client(auth, "replacement"), auth, request,
                new MockHttpServletResponse())).isInstanceOf(SecurityStateException.class);
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void sdkLogoutHasCommittedRevocationIntentBeforeSinkAndOnlyEndsOneBrowser() {
        var auth = authentication(UUID.randomUUID(), "logout-sid");
        var first = request(new MockHttpSession());
        var second = request(new MockHttpSession());
        clients.saveAuthorizedClient(client(auth, "logout-one"), auth, first, new MockHttpServletResponse());
        clients.saveAuthorizedClient(client(auth, "logout-two"), auth, second, new MockHttpServletResponse());
        AtomicInteger submissions = new AtomicInteger();
        var logout = new LasSsoCurrentApplicationLogoutHandler(registrations, clients, sdk,
                (LasSsoRevocationTaskSink) (registration, token, hint) -> {
                    assertThat(count("token_revocation_jobs")).isOne();
                    assertThat(((MockHttpSession) first.getSession(false))).isNull();
                    assertThat(hint).isEqualTo("refresh_token");
                    submissions.incrementAndGet();
                });
        logout.logout(first, new MockHttpServletResponse(), auth);
        assertThat(submissions).hasValue(1);
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", auth, second)).isNotNull();
        assertThat(count("session_authorized_clients")).isOne();
    }

    @Test
    void destructionWithoutLogoutQueuesTokensAndIsIdempotent() {
        var auth = authentication(UUID.randomUUID(), "destroy-sid");
        var session = new MockHttpSession();
        clients.saveAuthorizedClient(client(auth, "destroy"), auth, request(session), new MockHttpServletResponse());
        lifecycle.sessionDestroyed(new HttpSessionEvent(session));
        session.invalidate();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void logoutStorageFailureStillEndsHttpSessionAndRepairsKnownTokens() {
        var auth = authentication(UUID.randomUUID(), "fault-sid");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "fault"), auth, request, new MockHttpServletResponse());
        jdbc.sql("ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT fixture_reject CHECK(false)").update();
        try {
            new LasSsoCurrentApplicationLogoutHandler(registrations, clients, sdk, fixtureSink())
                    .logout(request, new MockHttpServletResponse(), auth);
            assertThat(session.isInvalid()).isTrue();
            assertThat(count("session_authorized_clients")).isOne();
            assertThat(count("token_revocation_jobs")).isZero();
        } finally {
            jdbc.sql("ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT fixture_reject").update();
        }
        custody.recoverInvalidated();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void firstEstablishmentDatabaseFailureRetainsInitialClientAndRecoveryNeverCreatesActiveLogin() {
        var auth = authentication(UUID.randomUUID(), "establish-first-read");
        var session = new MockHttpSession();
        var client = client(auth, "first-establish");
        jdbc.sql("ALTER TABLE laslog.bff_process_generation RENAME TO fixture_unavailable_marker").update();
        try {
            assertThatThrownBy(() -> clients.saveAuthorizedClient(client, auth, request(session), new MockHttpServletResponse()))
                    .isInstanceOf(SecurityStateException.class).hasNoCause();
            assertThat(session.isInvalid()).isTrue();
            assertThat(count("local_login_sessions")).isZero();
        } finally {
            jdbc.sql("ALTER TABLE laslog.fixture_unavailable_marker RENAME TO bff_process_generation").update();
        }
        custody.recoverInvalidated();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(jdbc.sql("SELECT state FROM laslog.local_login_sessions").query(String.class).single()).isEqualTo("ENDED");
        custody.recoverInvalidated();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void failedInitialSaveEndsLocalSessionAndReceivedTokensRemainRecoverable() {
        var auth = authentication(UUID.randomUUID(), "initial-fault");
        var session = new MockHttpSession();
        jdbc.sql("ALTER TABLE laslog.session_authorized_clients ADD CONSTRAINT fixture_reject_initial CHECK(false)").update();
        try {
            assertThatThrownBy(() -> clients.saveAuthorizedClient(client(auth, "initial-fault"), auth,
                    request(session), new MockHttpServletResponse())).isInstanceOf(SecurityStateException.class).hasNoCause();
            assertThat(session.isInvalid()).isTrue();
            assertThat(count("session_authorized_clients")).isZero();
            assertThat(count("token_revocation_jobs")).isZero();
        } finally {
            jdbc.sql("ALTER TABLE laslog.session_authorized_clients DROP CONSTRAINT fixture_reject_initial").update();
        }
        custody.recoverInvalidated();
        assertThat(count("token_revocation_jobs")).isOne();
        custody.recoverInvalidated();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void rotationStorageFailureInvalidatesHttpSessionAndNeverReloadsLogin() {
        var auth = authentication(UUID.randomUUID(), "rotation-fault");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "rotate-fault"), auth, request, new MockHttpServletResponse());
        String oldId = session.getId();
        session.changeSessionId();
        jdbc.sql("ALTER TABLE laslog.local_login_sessions ADD CONSTRAINT fixture_reject_digest CHECK (http_session_digest='"
                + jdbc.sql("SELECT http_session_digest FROM laslog.local_login_sessions").query(String.class).single() + "')").update();
        try {
            assertThatThrownBy(() -> lifecycle.sessionIdChanged(new HttpSessionEvent(session), oldId))
                    .isInstanceOf(SecurityStateException.class);
            assertThat(session.isInvalid()).isTrue();
        } finally {
            jdbc.sql("ALTER TABLE laslog.local_login_sessions DROP CONSTRAINT fixture_reject_digest").update();
        }
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    void idleTouchDoesNotAdvanceAbsoluteDeadlineAndExactExpiryEndsLogin() {
        var auth = authentication(UUID.randomUUID(), "expiry-sid");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "expiry"), auth, request, new MockHttpServletResponse());
        Instant absolute = clock.time.plusSeconds(180);
        for (int index = 0; index < 3; index++) {
            clock.time = clock.time.plusSeconds(50);
            assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", auth, request)).isNotNull();
        }
        assertThat(jdbc.sql("SELECT absolute_expires_at FROM laslog.local_login_sessions").query(java.time.OffsetDateTime.class)
                .single().toInstant()).isEqualTo(absolute);
        clock.time = absolute;
        assertThatThrownBy(() -> clients.loadAuthorizedClient("las-sso", auth, request)).isInstanceOf(SecurityStateException.class);
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void restartRejectsRetainedHttpSessionBindingAndCannotEstablishAgainOnRead() {
        var auth = authentication(UUID.randomUUID(), "restart-sid");
        var session = new MockHttpSession();
        var request = request(session);
        clients.saveAuthorizedClient(client(auth, "restart"), auth, request, new MockHttpServletResponse());
        var next = new SessionTokenCustody(mapper,cipher,transactions,new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos()));
        next.start();
        assertThatThrownBy(() -> repository(next).loadAuthorizedClient("las-sso", auth, request))
                .isInstanceOf(SecurityStateException.class);
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("local_login_sessions")).isOne();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
    }

    private CustodyAuthorizedClientRepository repository(SessionTokenCustody store) {
        return new CustodyAuthorizedClientRepository(store, registrations, "las-sso",
                new CustodySessionAdapterProperties(true, Duration.ofSeconds(60), Duration.ofSeconds(180)), clock);
    }
    private OAuth2AuthenticationToken authentication(UUID subject, String sid) {
        var token = new OidcIdToken("fixture-id-token", clock.time, clock.time.plusSeconds(900),
                Map.of("iss", "https://auth.example", "sub", subject.toString(), "sid", sid, "aud", List.of("laslog-fixture")));
        var user = new DefaultOidcUser(Set.of(new OidcUserAuthority(token)), token, "sub");
        return new OAuth2AuthenticationToken(user, user.getAuthorities(), "las-sso");
    }
    private OAuth2AuthorizedClient client(OAuth2AuthenticationToken auth, String label) {
        return new OAuth2AuthorizedClient(registrations.findByRegistrationId("las-sso"), auth.getName(),
                new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, label + "-access-secret", clock.time,
                        clock.time.plusSeconds(900), Set.of("openid", "profile")),
                new OAuth2RefreshToken(label + "-refresh-secret", clock.time, clock.time.plusSeconds(86400)));
    }
    private static MockHttpServletRequest request(MockHttpSession session) {
        var request = new MockHttpServletRequest();
        request.setSession(session);
        return request;
    }
    private long count(String table) { return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single(); }
    private static LasSsoRevocationTaskSink fixtureSink() { return (registration, token, hint) -> { }; }
    private static final class MutableClock extends Clock {
        Instant time = Instant.parse("2026-10-11T00:00:00.123456Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return time; }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Import({CustodySessionAdapterConfiguration.class, FixedSdkConfigurationImport.class})
    static class Fixture {
        @Bean(name = "custodySessionClock") MutableClock clock() { return new MutableClock(); }
        @Bean @org.springframework.context.annotation.Primary org.las.log.time.TimeAuthority sdkTime(MutableClock clock){return new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos());}
        @Bean(initMethod = "start") SessionTokenCustody fixtureCustody(SessionCustodyMapper mapper,
                PlatformTransactionManager tm, org.las.log.time.TimeAuthority authority) {
            return new SessionTokenCustody(mapper,new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32])),tm,authority);
        }
        @Bean ClientRegistrationRepository fixtureRegistrations() {
            ClientRegistration registration = ClientRegistration.withRegistrationId("las-sso")
                    .clientId("laslog-fixture").clientSecret("fixture-only-not-a-runtime-secret")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .redirectUri("https://log.example/login/oauth2/code/las-sso")
                    .authorizationUri("https://auth.example/oauth2/authorize").tokenUri("https://auth.example/oauth2/token")
                    .jwkSetUri("https://auth.example/oauth2/jwks").issuerUri("https://auth.example")
                    .scope("openid", "profile").userNameAttributeName("sub").build();
            return new InMemoryClientRegistrationRepository(registration);
        }
        @Bean LasSsoRevocationTaskSink fixtureRevocations() { return fixtureSink(); }
    }
}
