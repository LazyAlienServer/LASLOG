package org.las.log.identity.session.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.time.Clock;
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
import org.las.log.identity.session.LogoutReplayCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.TokenSnapshotCipher;
import org.las.log.identity.session.TokenSnapshot;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.identity.session.infrastructure.persistence.LogoutReplayMapper;
import org.las.sso.client.LasSsoBackChannelSessionStore;
import org.las.sso.client.LasSsoLogoutReplayStore;
import org.las.sso.client.LasSsoClientAutoConfiguration;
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
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(classes = {LasLogApplication.class, CustodySdkBackChannelIntegrationTest.Fixture.class}, properties = {
        "laslog.sso-session-adapters.enabled=true", "laslog.sso-session-adapters.idle-lifetime=PT60S",
        "laslog.sso-session-adapters.absolute-lifetime=PT180S", "laslog.sso-backchannel.enabled=true",
        "laslog.sso-backchannel.lease=PT5S", "laslog.sso-backchannel.replay-retention=PT10M",
        "laslog.sso-backchannel.sid-retention=PT10M"})
@Testcontainers(disabledWithoutDocker = true)
@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CustodySdkBackChannelIntegrationTest {
    @Container @ServiceConnection static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.4-alpine");
    @Autowired ApplicationContext context;
    @Autowired JdbcClient jdbc;
    @Autowired MutableClock clock;
    @Autowired CustodyAuthorizedClientRepository clients;
    @Autowired LasSsoBackChannelSessionStore sessions;
    @Autowired LasSsoLogoutReplayStore replay;
    @Autowired LogoutReplayCustody replayCustody;
    @Autowired SessionTokenCustody custody;
    @Autowired SessionCustodyMapper mapper;
    @Autowired LogoutReplayMapper replayMapper;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ClientRegistrationRepository registrations;
    @Autowired Decoder decoder;
    private MockMvc mvc;
    private static final String ISSUER = "https://auth.example";
    private static final String DIGEST = "a".repeat(43);
    @BeforeEach void reset() {
        SecurityContextHolder.clearContext();
        jdbc.sql("TRUNCATE laslog.local_password_reauthentication,laslog.oidc_logout_replay,laslog.oidc_session_logout_guards,laslog.session_refresh_result_receipts,"
                + "laslog.token_revocation_jobs,laslog.session_token_refresh_intents,laslog.session_authorized_clients,laslog.local_login_sessions").update();
        decoder.verifier = null;
        mvc = MockMvcBuilders.standaloneSetup(context.getBean("lasSsoBackChannelLogoutController")).build();
    }
    @Test void actualSdkControllerUsesDurableBeansAndRepeatedDeliveryExecutesOnlyOnce() throws Exception {
        assertThat(context.getBeansOfType(LasSsoBackChannelSessionStore.class)).hasSize(1);
        assertThat(sessions).isInstanceOf(CustodyBackChannelSessionStore.class);
        assertThat(replay).isInstanceOf(CustodyLogoutReplayStore.class);
        var local = login("sid", UUID.randomUUID());
        decoder.token = logoutToken("jti", "sid");
        mvc.perform(post("/internal/oidc/backchannel-logout").contentType("application/x-www-form-urlencoded").param("logout_token", "signed-fixture"))
                .andExpect(status().isNoContent());
        assertThat(local.session.isInvalid()).isTrue();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(jdbc.sql("SELECT state FROM laslog.oidc_logout_replay").query(String.class).single()).isEqualTo("SUCCEEDED");
        mvc.perform(post("/internal/oidc/backchannel-logout").contentType("application/x-www-form-urlencoded").param("logout_token", "signed-fixture"))
                .andExpect(status().isNoContent());
        assertThat(count("token_revocation_jobs")).isOne();
        mvc.perform(post("/internal/oidc/backchannel-logout").contentType("application/x-www-form-urlencoded").param("logout_token", "different-fixture"))
                .andExpect(status().isBadRequest());
    }
    @Test void sidScopeEndsAllItsLoginsButNotAnotherSidOfSameSubject() {
        UUID subject = UUID.randomUUID();
        var a = login("same", subject); var b = login("same", subject); var c = login("other", subject);
        assertThat(sessions.invalidate("same", subject.toString())).isEqualTo(2);
        assertThat(a.session.isInvalid()).isTrue(); assertThat(b.session.isInvalid()).isTrue();
        assertThat(c.session.isInvalid()).isFalse();
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", c.auth, c.request)).isNotNull();
        assertThat(count("token_revocation_jobs")).isEqualTo(2);
    }
    @Test void revokeBeforeCallbackRefusesLateInitialSaveAndRepairsKnownMaterial() {
        sessions.invalidate("before", null);
        var auth = auth("before", UUID.randomUUID()); var session = new MockHttpSession();
        assertThatThrownBy(() -> clients.saveAuthorizedClient(client(auth), auth, request(session), new MockHttpServletResponse()))
                .isInstanceOf(SecurityStateException.class);
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("session_authorized_clients")).isZero();
        custody.recoverInvalidated();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(jdbc.sql("SELECT state FROM laslog.local_login_sessions").query(String.class).single()).isEqualTo("ENDED");
    }
    @Test void unregisterAndRotationNeverDeleteStableDurableOwnership() {
        var local = login("rotate", UUID.randomUUID());
        String oldId = local.session.getId(); sessions.unregister(oldId);
        assertThat(clients.<OAuth2AuthorizedClient>loadAuthorizedClient("las-sso", local.auth, local.request)).isNotNull();
        local.session.setAttribute("SPRING_SECURITY_CONTEXT", SecurityContextHolder.createEmptyContext());
        ((org.springframework.security.core.context.SecurityContext)local.session.getAttribute("SPRING_SECURITY_CONTEXT")).setAuthentication(local.auth);
        local.session.changeSessionId();
        listener().sessionIdChanged(new HttpSessionEvent(local.session), oldId);
        sessions.invalidate("rotate", local.auth.getName());
        assertThat(local.session.isInvalid()).isTrue();
        assertThat(count("token_revocation_jobs")).isOne();
    }
    @Test void failureNeverWritesSuccessfulReceiptAndIdenticalRetryCommits() throws Exception {
        var local = login("failure", UUID.randomUUID()); decoder.token = logoutToken("retry", "failure");
        jdbc.sql("ALTER TABLE laslog.token_revocation_jobs ADD CONSTRAINT fixture_reject_job CHECK(false)").update();
        try {
            mvc.perform(post("/internal/oidc/backchannel-logout").contentType("application/x-www-form-urlencoded").param("logout_token", "retry-fixture"))
                    .andExpect(status().isServiceUnavailable());
            assertThat(local.session.isInvalid()).isTrue();
            assertThat(jdbc.sql("SELECT state FROM laslog.oidc_logout_replay").query(String.class).single()).isEqualTo("READY");
            assertThat(count("session_authorized_clients")).isOne();
        } finally { jdbc.sql("ALTER TABLE laslog.token_revocation_jobs DROP CONSTRAINT fixture_reject_job").update(); }
        mvc.perform(post("/internal/oidc/backchannel-logout").contentType("application/x-www-form-urlencoded").param("logout_token", "retry-fixture"))
                .andExpect(status().isNoContent());
        assertThat(count("session_authorized_clients")).isZero(); assertThat(count("token_revocation_jobs")).isOne();
    }
    @Test void digestConflictPersistsAfterFailedExecutionAndAcceptOnlyCannotRecordSuccess() {
        assertThatThrownBy(() -> replay.process(ISSUER, "conflict", DIGEST, deadline(), () -> { throw new IllegalStateException("secret"); }))
                .isInstanceOf(SecurityStateException.class).hasNoCause();
        assertThat(replay.process(ISSUER, "conflict", "b".repeat(43), deadline(), () -> { throw new AssertionError(); }))
                .isEqualTo(LasSsoLogoutReplayStore.Result.CONFLICT);
        assertThatThrownBy(() -> replay.accept(ISSUER, "accept", DIGEST, deadline())).isInstanceOf(SecurityStateException.class);
        assertThat(count("oidc_logout_replay")).isOne();
    }
    @Test void independentReplayInstancesHaveOneLeaseOwnerAndCrashLeaseCanBeReclaimed() {
        var independent = new LogoutReplayCustody(replayMapper, transactions, clock, java.time.Duration.ofSeconds(5),
                java.time.Duration.ofMinutes(10));
        var first = replayCustody.claim(ISSUER, "las-sso", "lease", DIGEST, deadline());
        assertThat(first.state()).isEqualTo(LogoutReplayCustody.State.CLAIMED);
        assertThat(independent.claim(ISSUER, "las-sso", "lease", DIGEST, deadline()).state())
                .isEqualTo(LogoutReplayCustody.State.IN_PROGRESS);
        clock.time = clock.time.plusSeconds(5);
        var next = independent.claim(ISSUER, "las-sso", "lease", DIGEST, deadline());
        assertThat(next.state()).isEqualTo(LogoutReplayCustody.State.CLAIMED);
        assertThat(replayCustody.finish(ISSUER, "las-sso", "lease", first.leaseId(), true)).isFalse();
        assertThat(replayCustody.finish(ISSUER, "las-sso", "lease", next.leaseId(), true)).isTrue();
        assertThat(replayCustody.claim(ISSUER, "las-sso", "lease", DIGEST, deadline()).state())
                .isEqualTo(LogoutReplayCustody.State.SUCCESS);
    }
    @Test void executionPastLeaseCannotReportSuccessAndIdempotentRetryRunsAgain() {
        AtomicInteger executions = new AtomicInteger();
        var result = replay.process(ISSUER, "expired", DIGEST, deadline(), () -> { executions.incrementAndGet(); clock.time = clock.time.plusSeconds(5); });
        assertThat(result).isEqualTo(LasSsoLogoutReplayStore.Result.IN_PROGRESS);
        assertThat(replay.process(ISSUER, "expired", DIGEST, deadline(), executions::incrementAndGet))
                .isEqualTo(LasSsoLogoutReplayStore.Result.SUCCESS);
        assertThat(executions).hasValue(2);
    }
    @Test void invalidSidSubjectRegistrationOrIssuerCannotRegisterOrReplayAnotherScope() {
        var local = login("owner", UUID.randomUUID());
        assertThatThrownBy(() -> sessions.register("wrong", local.auth.getName(), local.session)).isInstanceOf(SecurityStateException.class);
        assertThat(local.session.isInvalid()).isTrue();
        assertThatThrownBy(() -> replay.process("https://wrong.example", "x", DIGEST, deadline(), () -> { }))
                .isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(() -> sessions.invalidate(null, local.auth.getName())).isInstanceOf(SecurityStateException.class);
    }
    @Test void pendingRefreshReturnedAfterBackChannelCannotReopenLogin() {
        var local = login("refresh", UUID.randomUUID());
        var attempt = clients.beginRefresh(clients.refreshHandle(local.auth, local.request));
        sessions.invalidate("refresh", local.auth.getName());
        var previous = attempt.previous();
        var result = new TokenSnapshot(new TokenSnapshot.Token("late-access", clock.time, clock.time.plusSeconds(300)),
                new TokenSnapshot.Token("late-refresh", clock.time, clock.time.plusSeconds(800)), previous.scopes(), previous.principalName(), "Bearer");
        assertThat(clients.completeRefresh(attempt, result)).isFalse();
        assertThat(count("session_authorized_clients")).isZero(); assertThat(count("token_revocation_jobs")).isEqualTo(2);
    }
    @Test @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void restartPreservesSidBarrierAndReplaySuccessButNeverBrowserLogin() {
        var local = login("restart", UUID.randomUUID());
        replay.process(ISSUER, "restart-jti", DIGEST, deadline(), () -> sessions.invalidate("restart", null));
        var next = new SessionTokenCustody(mapper,new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32])),transactions,new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos()));
        next.start();
        assertThat(local.session.isInvalid()).isTrue();
        assertThat(jdbc.sql("SELECT revoked_until > :now FROM laslog.oidc_session_logout_guards")
                .param("now", java.time.OffsetDateTime.ofInstant(clock.time, ZoneOffset.UTC)).query(Boolean.class).single()).isTrue();
        assertThat(replay.process(ISSUER, "restart-jti", DIGEST, deadline(), () -> { throw new AssertionError(); }))
                .isEqualTo(LasSsoLogoutReplayStore.Result.SUCCESS);
        var owner = auth("restart", UUID.randomUUID());
        assertThatThrownBy(() -> next.establishInitial("fresh-after-restart", ISSUER, UUID.fromString(owner.getName()), "restart",
                clock.time.plusSeconds(60), clock.time.plusSeconds(180), "las-sso",
                new TokenSnapshot(new TokenSnapshot.Token("fresh-at", clock.time, clock.time.plusSeconds(300)), null,
                        Set.of("openid"), owner.getName(), "Bearer"))).isInstanceOf(SecurityStateException.class);
    }
    @Test void expiredTokenRetentionCannotExecuteAndRecordsNeverResetConflictBinding() {
        assertThatThrownBy(() -> replay.process(ISSUER, "expired-input", DIGEST, clock.time, () -> { throw new AssertionError(); }))
                .isInstanceOf(SecurityStateException.class);
        replay.process(ISSUER, "bound", DIGEST, deadline(), () -> { });
        clock.time = clock.time.plusSeconds(601);
        assertThat(replay.process(ISSUER, "bound", "b".repeat(43), deadline(), () -> { throw new AssertionError(); }))
                .isEqualTo(LasSsoLogoutReplayStore.Result.CONFLICT);
    }
    @Test void concurrentReplayCallsReserveOnlyOneExecutionWithActualWait() throws Exception {
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var executions = new AtomicInteger();
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var first = executor.submit(() -> replay.process(ISSUER, "concurrent", DIGEST, deadline(), () -> {
                executions.incrementAndGet(); entered.countDown(); await(release);
            }));
            await(entered);
            assertThat(replay.process(ISSUER, "concurrent", DIGEST, deadline(), () -> { throw new AssertionError(); }))
                    .isEqualTo(LasSsoLogoutReplayStore.Result.IN_PROGRESS);
            release.countDown();
            assertThat(first.get(10, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(LasSsoLogoutReplayStore.Result.SUCCESS);
        }
        assertThat(executions).hasValue(1);
    }
    @Test void realGuardLockSerializesLogoutBeforeLateRegistration() throws Exception {
        var local = login("guard-race", UUID.randomUUID());
        try (var connection = java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement("SELECT sid FROM laslog.oidc_session_logout_guards WHERE sid='guard-race' FOR UPDATE")) {
                statement.executeQuery().close();
            }
            var logout = executor.submit(() -> sessions.invalidate("guard-race", null));
            awaitPgLock("oidc_session_logout_guards");
            try (var statement = connection.prepareStatement("UPDATE laslog.oidc_session_logout_guards SET revoked_until=? WHERE sid='guard-race'")) {
                statement.setObject(1, java.time.OffsetDateTime.ofInstant(clock.time.plusSeconds(600), ZoneOffset.UTC));
                statement.executeUpdate();
            }
            connection.commit();
            logout.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(local.session.isInvalid()).isTrue();
        var lateAuth = auth("guard-race", UUID.randomUUID()); var late = new MockHttpSession();
        assertThatThrownBy(() -> clients.saveAuthorizedClient(client(lateAuth), lateAuth, request(late), new MockHttpServletResponse()))
                .isInstanceOf(SecurityStateException.class);
        assertThat(late.isInvalid()).isTrue();
        assertThat(count("session_authorized_clients")).isZero();
        custody.recoverInvalidated();
    }
    @Test void replayExpiryIsRecheckedAfterActualPostgresLockWait() throws Exception {
        var claimed = replayCustody.claim(ISSUER, "las-sso", "lock-expiry", DIGEST, deadline());
        replayCustody.finish(ISSUER, "las-sso", "lock-expiry", claimed.leaseId(), false);
        var expiry = clock.time.plusSeconds(1);
        try (var connection = java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement("SELECT jti FROM laslog.oidc_logout_replay WHERE jti='lock-expiry' FOR UPDATE")) {
                statement.executeQuery().close();
            }
            var claim = executor.submit(() -> replayCustody.claim(ISSUER, "las-sso", "lock-expiry", DIGEST, expiry));
            awaitPgLock("oidc_logout_replay"); clock.time = expiry; connection.commit();
            assertThatThrownBy(() -> claim.get(10, java.util.concurrent.TimeUnit.SECONDS)).hasCauseInstanceOf(SecurityStateException.class);
        }
        assertThat(jdbc.sql("SELECT state FROM laslog.oidc_logout_replay").query(String.class).single()).isEqualTo("READY");
    }
    @Test void logoutNamespaceNeverEndsOtherIssuerOrRegistration() {
        var local = login("isolated", UUID.randomUUID());
        var otherRegistration = custody.establishInitial("other-registration", ISSUER, UUID.randomUUID(), "isolated",
                clock.time.plusSeconds(60), clock.time.plusSeconds(180), "another-client",
                new TokenSnapshot(new TokenSnapshot.Token("other-client-at", clock.time, clock.time.plusSeconds(300)), null, Set.of("openid")));
        var otherIssuer = custody.establishInitial("other-issuer", "https://another.example", UUID.randomUUID(), "isolated",
                clock.time.plusSeconds(60), clock.time.plusSeconds(180), "las-sso",
                new TokenSnapshot(new TokenSnapshot.Token("other-issuer-at", clock.time, clock.time.plusSeconds(300)), null, Set.of("openid")));
        sessions.invalidate("isolated", null);
        assertThat(local.session.isInvalid()).isTrue();
        assertThat(custody.load(otherRegistration, "another-client")).isPresent();
        assertThat(custody.load(otherIssuer, "las-sso")).isPresent();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(replayCustody.claim(ISSUER, "another-client", "same-jti", DIGEST, deadline()).state())
                .isEqualTo(LogoutReplayCustody.State.CLAIMED);
        assertThat(replayCustody.claim(ISSUER, "las-sso", "same-jti", DIGEST, deadline()).state())
                .isEqualTo(LogoutReplayCustody.State.CLAIMED);
    }
    @Test void expiredSidBarrierAllowsNewLoginButCannotReviveEndedOne() {
        var old = login("expires-marker", UUID.randomUUID()); sessions.invalidate("expires-marker", null);
        clock.time = clock.time.plusSeconds(600);
        var fresh = login("expires-marker", UUID.randomUUID());
        assertThat(fresh.session.isInvalid()).isFalse();
        assertThat(old.session.isInvalid()).isTrue();
        assertThat(count("session_authorized_clients")).isOne();
        assertThat(count("token_revocation_jobs")).isOne();
    }
    @Test void sdkRejectsNonceBeforeReplayOrLocalInvalidation() throws Exception {
        var local = login("bad-token", UUID.randomUUID());
        decoder.token = Jwt.withTokenValue("bad-fixture").header("alg","RS256").header("typ","logout+jwt")
                .issuer(ISSUER).audience(List.of("backchannel-fixture")).issuedAt(clock.time).expiresAt(clock.time.plusSeconds(120))
                .jti("bad").claim("sid","bad-token").claim("nonce","forbidden")
                .claim("events",Map.of("http://schemas.openid.net/event/backchannel-logout",Map.of())).build();
        mvc.perform(post("/internal/oidc/backchannel-logout").contentType("application/x-www-form-urlencoded").param("logout_token","bad"))
                .andExpect(status().isBadRequest());
        assertThat(local.session.isInvalid()).isFalse();
        assertThat(count("oidc_logout_replay")).isZero();
    }
    @Test void realRs256DecoderAndSdkEnvelopePrecedeDurableExecution() throws Exception {
        var generator = java.security.KeyPairGenerator.getInstance("RSA"); generator.initialize(2048);
        var keys = generator.generateKeyPair();
        var verifier = org.springframework.security.oauth2.jwt.NimbusJwtDecoder
                .withPublicKey((java.security.interfaces.RSAPublicKey)keys.getPublic()).validateType(false).build();
        verifier.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
                new org.springframework.security.oauth2.jwt.JwtTimestampValidator(),
                new org.springframework.security.oauth2.jwt.JwtIssuerValidator(ISSUER),
                new org.springframework.security.oauth2.jwt.JwtTypeValidator("logout+jwt")));
        decoder.verifier = verifier;
        var signed = new com.nimbusds.jwt.SignedJWT(new com.nimbusds.jose.JWSHeader.Builder(com.nimbusds.jose.JWSAlgorithm.RS256)
                .type(new com.nimbusds.jose.JOSEObjectType("logout+jwt")).build(),
                new com.nimbusds.jwt.JWTClaimsSet.Builder().issuer(ISSUER).audience("backchannel-fixture")
                .jwtID("signed-jti").issueTime(java.util.Date.from(clock.time)).expirationTime(java.util.Date.from(clock.time.plusSeconds(120)))
                .claim("sid", "real-signature").claim("events", Map.of("http://schemas.openid.net/event/backchannel-logout", Map.of())).build());
        signed.sign(new com.nimbusds.jose.crypto.RSASSASigner((java.security.interfaces.RSAPrivateKey)keys.getPrivate()));
        var token = signed.serialize();
        var local = login("real-signature", UUID.randomUUID());
        String[] segments = token.split("\\.");
        String tampered = segments[0]+"."+java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sid\":\"forged\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8))+"."+segments[2];
        mvc.perform(post("/internal/oidc/backchannel-logout").contentType("application/x-www-form-urlencoded")
                .param("logout_token",tampered)).andExpect(status().isBadRequest());
        assertThat(local.session.isInvalid()).isFalse(); assertThat(count("oidc_logout_replay")).isZero();
        mvc.perform(post("/internal/oidc/backchannel-logout").contentType("application/x-www-form-urlencoded")
                .param("logout_token",token)).andExpect(status().isNoContent());
        assertThat(local.session.isInvalid()).isTrue(); assertThat(count("token_revocation_jobs")).isOne();
        assertThat(jdbc.sql("SELECT content_digest FROM laslog.oidc_logout_replay").query(String.class).single())
                .doesNotContain(token).hasSize(43);
    }
    @Test void actualSdkSuccessUnregisterThenRegisterPreservesDurableClient() throws Exception {
        var local = login("success-reindex", UUID.randomUUID());
        AtomicInteger complete = new AtomicInteger();
        var sdk = context.getBean(org.las.sso.client.LasSsoClientProperties.class);
        var logout = context.getBean(org.las.sso.client.LasSsoCurrentApplicationLogoutHandler.class);
        var errors = context.getBean(org.las.sso.client.LasSsoClientErrorHandler.class);
        new org.las.sso.client.LasSsoAuthenticationSuccessHandler(sdk,sessions,logout,errors,
                (request,response,principal)->complete.incrementAndGet())
                .onAuthenticationSuccess(local.request,new MockHttpServletResponse(),local.auth);
        assertThat(complete).hasValue(1); assertThat(local.session.isInvalid()).isFalse();
        assertThat(count("session_authorized_clients")).isOne(); assertThat(count("token_revocation_jobs")).isZero();
    }
    @Test void invalidBackChannelPolicyHasNoImplicitLeaseOrRetention() {
        assertThatThrownBy(()->new CustodyBackChannelProperties(true,null,java.time.Duration.ofMinutes(5),java.time.Duration.ofMinutes(5)))
                .isInstanceOf(SecurityStateException.class);
        assertThatThrownBy(()->new CustodyBackChannelProperties(true,java.time.Duration.ofSeconds(5),java.time.Duration.ofSeconds(60),
                java.time.Duration.ofMinutes(5))).isInstanceOf(SecurityStateException.class);
    }
    @Test void physicalContainerFailureCannotCreateSuccessAndIsRetriedAfterDurableEnd() {
        var auth = auth("physical-failure", UUID.randomUUID());
        var session = new FailingSession(); var request = request(session);
        clients.saveAuthorizedClient(client(auth), auth, request, new MockHttpServletResponse());
        sessions.register("physical-failure", auth.getName(), session);
        assertThatThrownBy(() -> replay.process(ISSUER, "physical-failure-jti", DIGEST, deadline(),
                () -> sessions.invalidate("physical-failure", null))).isInstanceOf(SecurityStateException.class);
        assertThat(session.isInvalid()).isFalse();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isOne();
        assertThat(jdbc.sql("SELECT state FROM laslog.oidc_logout_replay").query(String.class).single()).isEqualTo("READY");
        assertThat(replay.process(ISSUER, "physical-failure-jti", DIGEST, deadline(),
                () -> sessions.invalidate("physical-failure", null))).isEqualTo(LasSsoLogoutReplayStore.Result.SUCCESS);
        assertThat(session.isInvalid()).isTrue();
        assertThat(count("token_revocation_jobs")).isOne();
    }
    @Test void successfulInvalidationButFailedReceiptCommitReexecutesAfterLeaseWithoutReopening() {
        var local = login("receipt-failure", UUID.randomUUID());
        jdbc.sql("ALTER TABLE laslog.oidc_logout_replay ADD CONSTRAINT fixture_reject_success CHECK(state <> 'SUCCEEDED')").update();
        try {
            assertThatThrownBy(() -> replay.process(ISSUER, "receipt-failure-jti", DIGEST, deadline(),
                    () -> sessions.invalidate("receipt-failure", null))).isInstanceOf(SecurityStateException.class).hasNoCause();
            assertThat(local.session.isInvalid()).isTrue();
            assertThat(count("token_revocation_jobs")).isOne();
            assertThat(jdbc.sql("SELECT state FROM laslog.oidc_logout_replay").query(String.class).single()).isEqualTo("RUNNING");
        } finally { jdbc.sql("ALTER TABLE laslog.oidc_logout_replay DROP CONSTRAINT fixture_reject_success").update(); }
        assertThat(replay.process(ISSUER, "receipt-failure-jti", DIGEST, deadline(), () -> { throw new AssertionError(); }))
                .isEqualTo(LasSsoLogoutReplayStore.Result.IN_PROGRESS);
        clock.time = clock.time.plusSeconds(5);
        assertThat(replay.process(ISSUER, "receipt-failure-jti", DIGEST, deadline(),
                () -> sessions.invalidate("receipt-failure", null))).isEqualTo(LasSsoLogoutReplayStore.Result.SUCCESS);
        assertThat(count("token_revocation_jobs")).isOne();
    }
    @Test void competingNewSaveAndLogoutAlwaysEndUsableSidAuthorization() throws Exception {
        var auth = auth("save-invalidate-race", UUID.randomUUID());
        var session = new MockHttpSession(); var req = request(session);
        var initial = client(auth);
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var save = executor.submit(() -> {
                await(start);
                try { clients.saveAuthorizedClient(initial, auth, req, new MockHttpServletResponse());
                    sessions.register("save-invalidate-race", auth.getName(), session); }
                catch (SecurityStateException exception) { /* losing initial attempt is refused */ }
            });
            var invalidate = executor.submit(() -> { await(start); sessions.invalidate("save-invalidate-race", null); });
            start.countDown(); save.get(10,java.util.concurrent.TimeUnit.SECONDS); invalidate.get(10,java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(session.isInvalid()).isTrue();
        custody.recoverInvalidated();
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM laslog.local_login_sessions WHERE state='ACTIVE'").query(Long.class).single()).isZero();
    }
    @Test void upgradingV6PreservesCiphertextAndCreatesEmptyReplayBarriers() throws Exception {
        String database = "backchannel_upgrade_"+UUID.randomUUID().toString().replace("-", "");
        try (var connection = java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword());
                var statement=connection.createStatement()) { statement.execute("CREATE DATABASE "+database); }
        String url="jdbc:postgresql://"+POSTGRES.getHost()+":"+POSTGRES.getMappedPort(5432)+"/"+database;
        try {
            org.flywaydb.core.Flyway.configure().dataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()).target("6").load().migrate();
            var fixture=JdbcClient.create(new org.springframework.jdbc.datasource.DriverManagerDataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()));
            UUID login=UUID.randomUUID(), generation=UUID.randomUUID(); byte[] ciphertext=new byte[17];
            fixture.sql("""
                INSERT INTO laslog.local_login_sessions(login_id,process_generation,issuer,subject,sso_sid,http_session_digest,
                    created_at,idle_expires_at,absolute_expires_at,state)
                VALUES (:login,:generation,'https://auth.example',:subject,'legacy-sid',:digest,now(),now()+interval '1 minute',
                    now()+interval '3 minutes','ACTIVE')
                """).param("login",login).param("generation",generation).param("subject",UUID.randomUUID()).param("digest","a".repeat(64)).update();
            fixture.sql("INSERT INTO laslog.session_authorized_clients(login_id,registration_id,process_generation,key_id,nonce,ciphertext) "
                    +"VALUES (:login,'las-sso',:generation,'fixture',:nonce,:ciphertext)")
                    .param("login",login).param("generation",generation).param("nonce",new byte[12]).param("ciphertext",ciphertext).update();
            org.flywaydb.core.Flyway.configure().dataSource(url,POSTGRES.getUsername(),POSTGRES.getPassword()).load().migrate();
            assertThat(fixture.sql("SELECT ciphertext FROM laslog.session_authorized_clients").query(byte[].class).single()).isEqualTo(ciphertext);
            assertThat(fixture.sql("SELECT count(*) FROM laslog.oidc_logout_replay").query(Long.class).single()).isZero();
            assertThat(fixture.sql("SELECT count(*) FROM laslog.oidc_session_logout_guards").query(Long.class).single()).isZero();
            assertThat(fixture.sql("SELECT count(*) FROM laslog.local_login_sessions WHERE sso_registration_id IS NULL").query(Long.class).single()).isOne();
            assertThat(fixture.sql("SELECT count(*) FROM public.flyway_schema_history WHERE version='7' AND success").query(Long.class).single()).isOne();
        } finally {
            try(var connection=java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword());
                    var statement=connection.createStatement()) { statement.execute("DROP DATABASE "+database+" WITH (FORCE)"); }
        }
    }
    private static class FailingSession extends MockHttpSession {
        boolean fail=true;
        @Override public void invalidate() {
            if (fail) { fail=false; throw new IllegalStateException("fixture container unavailable"); }
            super.invalidate();
        }
    }
    private void awaitPgLock(String table) throws InterruptedException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (jdbc.sql("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE :query)")
                    .param("query", "%"+table+"%").query(Boolean.class).single()) return;
            Thread.sleep(10);
        }
        throw new AssertionError("actual PostgreSQL lock wait not observed");
    }
    private static void await(java.util.concurrent.CountDownLatch latch) {
        try { if (!latch.await(5, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("fixture timeout"); }
        catch (InterruptedException exception) { Thread.currentThread().interrupt(); throw new IllegalStateException(); }
    }
    private Instant deadline() { return clock.time.plusSeconds(120); }
    private long count(String table) { return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single(); }
    private CustodySessionLifecycleListener listener() {
        return (CustodySessionLifecycleListener)((ServletListenerRegistrationBean<?>)context.getBean("lasSsoSessionLifecycleListener")).getListener();
    }
    private record Local(MockHttpSession session, MockHttpServletRequest request, OAuth2AuthenticationToken auth) { }
    private Local login(String sid, UUID subject) {
        var auth = auth(sid, subject); var session = new MockHttpSession(); var request = request(session);
        clients.saveAuthorizedClient(client(auth), auth, request, new MockHttpServletResponse());
        sessions.register(sid, subject.toString(), session);
        return new Local(session, request, auth);
    }
    private OAuth2AuthenticationToken auth(String sid, UUID subject) {
        var id = new OidcIdToken("id-fixture", clock.time, clock.time.plusSeconds(900),
                Map.of("iss", ISSUER, "sub", subject.toString(), "sid", sid, "aud", List.of("backchannel-fixture")));
        var user = new DefaultOidcUser(Set.of(new OidcUserAuthority(id)), id, "sub");
        return new OAuth2AuthenticationToken(user, user.getAuthorities(), "las-sso");
    }
    private OAuth2AuthorizedClient client(OAuth2AuthenticationToken auth) {
        return new OAuth2AuthorizedClient(registrations.findByRegistrationId("las-sso"), auth.getName(),
                new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "access-fixture", clock.time, clock.time.plusSeconds(900), Set.of("openid")),
                new OAuth2RefreshToken("refresh-fixture", clock.time, clock.time.plusSeconds(86400)));
    }
    private Jwt logoutToken(String jti, String sid) {
        return Jwt.withTokenValue("verified-fixture").header("alg", "RS256").header("typ", "logout+jwt")
                .issuer(ISSUER).audience(List.of("backchannel-fixture")).issuedAt(clock.time).expiresAt(clock.time.plusSeconds(120))
                .jti(jti).claim("sid", sid).claim("events", Map.of("http://schemas.openid.net/event/backchannel-logout", Map.of())).build();
    }
    private static MockHttpServletRequest request(MockHttpSession session) { var req = new MockHttpServletRequest(); req.setSession(session); return req; }
    static class MutableClock extends Clock {
        volatile Instant time = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return time; }
    }
    static class Decoder implements JwtDecoder {
        volatile Jwt token; volatile JwtDecoder verifier;
        @Override public Jwt decode(String value) { return verifier == null ? token : verifier.decode(value); }
    }
    @TestConfiguration(proxyBeanMethods = false)
    @Import({CustodySessionAdapterConfiguration.class, CustodyBackChannelConfiguration.class, FixedSdkConfigurationImport.class})
    static class Fixture {
        @Bean(name="custodySessionClock") MutableClock clock() { return new MutableClock(); }
        @Bean @org.springframework.context.annotation.Primary org.las.log.time.TimeAuthority sdkTime(MutableClock clock){return new org.las.log.time.TimeAuthority(clock,()->java.time.Duration.between(java.time.Instant.EPOCH,clock.instant()).toNanos());}
        @Bean(initMethod="start") SessionTokenCustody fixtureCustody(SessionCustodyMapper mapper, PlatformTransactionManager tm, org.las.log.time.TimeAuthority authority) {
            return new SessionTokenCustody(mapper,new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32])),tm,authority);
        }
        @Bean ClientRegistrationRepository registrations() {
            return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("las-sso")
                    .clientId("backchannel-fixture").clientSecret("fixture-only-secret")
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE).redirectUri("https://log.example/callback")
                    .authorizationUri(ISSUER+"/authorize").tokenUri(ISSUER+"/token").jwkSetUri(ISSUER+"/jwks")
                    .issuerUri(ISSUER).scope("openid").userNameAttributeName("sub").build());
        }
        @Bean(name="lasSsoLogoutTokenDecoder") Decoder decoder() { return new Decoder(); }
        @Bean LasSsoRevocationTaskSink sink() { return (registration,token,hint)-> { }; }
    }
}
