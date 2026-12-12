package org.las.log.identity.session.sdk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.HttpSessionEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.las.log.config.MyBatisPersistenceConfiguration;
import org.las.log.config.WorkStorageHealthConfiguration;
import org.las.log.identity.c2.FormalStreamStore;
import org.las.log.identity.session.LocalLoginHandle;
import org.las.log.identity.session.LogoutReplayCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.TokenSnapshotCipher;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.time.TimeAuthority;
import org.las.sso.client.IndependentSdkFixture;
import org.las.sso.client.LasSsoClientProperties;
import org.las.sso.client.LasSsoIndependentSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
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
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(
        classes = {IndependentSdkFixture.Context.class, IndependentPgFixture.Beans.class},
        properties = {
            "laslog.bff.enabled=true",
            "laslog.sso-backchannel.enabled=true",
            "laslog.sso-backchannel.replay-retention=PT10M"
        },
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
class CustodySdkSessionIntegrationTest extends IndependentPgFixture {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @Autowired
    @Qualifier("lasSsoSessionLifecycleListener")
    ServletListenerRegistrationBean<CustodySessionLifecycleListener> lifecycle;

    @Autowired SessionCustodyMapper mapper;
    @Autowired PlatformTransactionManager transactions;
    @Autowired TimeAuthority time;
    @Autowired SessionTokenCustody custody;
    @Autowired ClientRegistrationRepository registrations;
    @Autowired LasSsoClientProperties properties;

    @Test
    void onlyAnSdkAdmittedRequestCanUseIndependentLoginAndNoClientIsStored() throws Exception {
        var local = login(UUID.randomUUID());
        var next = local.request();
        assertThat(clients.passwordCallbackLogin(local.auth(), next)).isEqualTo(local.handle());
        assertThatThrownBy(() -> clients.currentLogin(local.auth(), next))
                .isInstanceOf(SecurityStateException.class);
        assertThat(CustodyAuthorizedClientRepository.confirmedEnded(next)).isFalse();
        assertThat(IndependentSdkFixture.admit(sdk, next, local.auth())).isTrue();
        assertThat(clients.currentLogin(local.auth(), next)).isEqualTo(local.handle());
        assertThat(clients.persistentDeadline(next)).isEqualTo(clock.instant().plusSeconds(180));
        assertThat(
                        clients.<OAuth2AuthorizedClient>loadAuthorizedClient(
                                REGISTRATION, local.auth(), next))
                .isNull();
        var client =
                new OAuth2AuthorizedClient(
                        registrations.findByRegistrationId(REGISTRATION),
                        local.auth().getName(),
                        new OAuth2AccessToken(
                                OAuth2AccessToken.TokenType.BEARER,
                                "unexpected-token",
                                clock.instant(),
                                clock.instant().plusSeconds(120),
                                Set.of("openid")));
        assertThatThrownBy(
                        () ->
                                clients.saveAuthorizedClient(
                                        client, local.auth(), next, new MockHttpServletResponse()))
                .isInstanceOf(SecurityStateException.class);
        assertThat(count("session_authorized_clients")).isZero();
        assertThat(count("token_revocation_jobs")).isZero();
    }

    @Test
    void rotationPreservesExactLoginAndContainerDestructionEndsOnlyThatBinding() throws Exception {
        var local = login(UUID.randomUUID());
        var other = login(UUID.randomUUID());
        String oldId = local.session().getId();
        local.session().changeSessionId();
        var event = new HttpSessionEvent(local.session());
        lifecycle.getListener().sessionIdChanged(event, oldId);
        var next = local.request();
        assertThat(IndependentSdkFixture.admit(sdk, next, local.auth())).isTrue();
        var rotated = clients.currentLogin(local.auth(), next);
        assertThat(rotated.loginId()).isEqualTo(local.handle().loginId());
        assertThat(custody.owns(rotated, local.session().getId())).isTrue();
        assertThat(custody.isActive(local.handle())).isFalse();
        lifecycle.getListener().sessionDestroyed(event);
        assertThatThrownBy(() -> clients.currentLogin(local.auth(), next))
                .isInstanceOf(SecurityStateException.class);
        assertThat(CustodyAuthorizedClientRepository.confirmedEnded(next)).isTrue();
        local.session().invalidate();
        assertThat(state(local.handle())).isEqualTo("ENDED");
        assertThat(state(other.handle())).isEqualTo("ACTIVE");
        assertThat(count("token_revocation_jobs")).isZero();
    }

    @Test
    void rotationStorageFailureInvalidatesContainerAndDoesNotRestoreLogin() throws Exception {
        var local = login(UUID.randomUUID());
        String oldId = local.session().getId();
        local.session().changeSessionId();
        jdbc.sql(
                        "ALTER TABLE laslog.local_login_sessions ADD CONSTRAINT fixture_reject_digest CHECK (http_session_digest='"
                                + local.handle().httpSessionDigest()
                                + "')")
                .update();
        try {
            assertThatThrownBy(
                            () ->
                                    lifecycle
                                            .getListener()
                                            .sessionIdChanged(
                                                    new HttpSessionEvent(local.session()), oldId))
                    .isInstanceOf(SecurityStateException.class);
            assertThat(local.session().isInvalid()).isTrue();
            assertThat(state(local.handle())).isEqualTo("ENDED");
        } finally {
            jdbc.sql(
                            "ALTER TABLE laslog.local_login_sessions DROP CONSTRAINT fixture_reject_digest")
                    .update();
        }
    }

    @Test
    void exactIdleExpiryIsRefusedBeforeItCanBeRenewed() throws Exception {
        var local = login(UUID.randomUUID());
        clock.time = clock.time.plusSeconds(60);
        var next = local.request();
        assertThat(IndependentSdkFixture.admit(sdk, next, local.auth())).isFalse();
        assertThat(CustodyAuthorizedClientRepository.confirmedEnded(next)).isTrue();
        assertThatThrownBy(() -> clients.currentLogin(local.auth(), next))
                .isInstanceOf(SecurityStateException.class);
        assertThat(
                        jdbc.sql(
                                        "SELECT absolute_expires_at FROM laslog.local_login_sessions WHERE login_id=:id")
                                .param("id", local.handle().loginId())
                                .query(OffsetDateTime.class)
                                .single()
                                .toInstant())
                .isEqualTo(clock.time.plusSeconds(120));
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void restartEndsDurableLoginAndRejectsRetainedBrowser() throws Exception {
        var local = login(UUID.randomUUID());
        var restarted =
                new SessionTokenCustody(mapper, cipher(), transactions, time, null, () -> formal);
        restarted.start();
        var restartedClients =
                new CustodyAuthorizedClientRepository(restarted, registrations, REGISTRATION);
        var restartedSdk =
                IndependentSdkFixture.session(
                        properties,
                        registrations,
                        new IndependentBrowserSessionAdapter(
                                restartedClients, restarted, replay, ISSUER, RECIPIENT),
                        clock);
        assertThat(IndependentSdkFixture.admit(restartedSdk, local.request(), local.auth()))
                .isFalse();
        assertThat(state(local.handle())).isEqualTo("ENDED");
        assertThat(count("local_login_sessions")).isOne();
        assertThat(count("token_revocation_jobs")).isZero();
    }
}

/** Shared real-PG authority; only Spring's already-verified OIDC input is a fixture. */
abstract class IndependentPgFixture {
    static final String ISSUER = "https://auth.example";
    static final String RECIPIENT = "adapter-fixture";
    static final String REGISTRATION = "las-sso";
    static final String EPOCH = "adapter-fixture-epoch";
    static final FormalStreamStore.Scope SCOPE = new FormalStreamStore.Scope(ISSUER, RECIPIENT);
    @Autowired JdbcClient jdbc;
    @Autowired MutableClock clock;
    @Autowired FormalStreamStore formal;
    @Autowired LogoutReplayCustody replay;
    @Autowired CustodyAuthorizedClientRepository clients;
    @Autowired IndependentBrowserSessionAdapter adapter;
    @Autowired LasSsoIndependentSession sdk;

    @BeforeEach
    void initialize() {
        clock.time = Instant.now().truncatedTo(ChronoUnit.MICROS);
        jdbc.sql(
                        "TRUNCATE laslog.local_password_reauthentication,laslog.oidc_logout_replay,laslog.independent_bcl_sid_guards,"
                                + "laslog.token_revocation_jobs,laslog.session_refresh_result_receipts,laslog.session_token_refresh_intents,"
                                + "laslog.session_authorized_clients,laslog.local_login_sessions")
                .update();
        var genesis = formal.initialize(SCOPE, EPOCH);
        assertThat(
                        formal.observeHead(SCOPE, genesis, new FormalStreamStore.Head(EPOCH, 1, 0))
                                .caughtUp())
                .isTrue();
    }

    @AfterEach
    void clearContexts() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    Local login(UUID sid) throws Exception {
        var attempt = callback(sid, UUID.randomUUID());
        complete(attempt);
        return new Local(
                attempt.session(),
                attempt.auth(),
                clients.currentLogin(attempt.auth(), attempt.request()));
    }

    Callback callback(UUID sid, UUID subject) throws Exception {
        var claim =
                new JWTClaimsSet.Builder()
                        .issuer(ISSUER)
                        .audience(RECIPIENT)
                        .subject(subject.toString())
                        .claim("sid", sid.toString())
                        .claim("las_security_epoch", EPOCH)
                        .build();
        var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claim);
        token.sign(new MACSigner(new byte[32]));
        var id =
                new OidcIdToken(
                        token.serialize(),
                        clock.instant(),
                        clock.instant().plusSeconds(900),
                        claim.getClaims());
        var user = new DefaultOidcUser(Set.of(new OidcUserAuthority(id)), id, "sub");
        var auth = new OAuth2AuthenticationToken(user, user.getAuthorities(), REGISTRATION);
        var session = new MockHttpSession();
        var request = request(session);
        clients.verifiedIndependentCheckpoint(
                request, clients.captureIndependentLogin(ISSUER, RECIPIENT));
        clients.verifiedInitialPersistent(request, true);
        return new Callback(session, request, auth);
    }

    void complete(Callback attempt) {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(attempt.request()));
        try {
            IndependentSdkFixture.establish(sdk, attempt.request(), attempt.auth());
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    static MockHttpServletRequest request(MockHttpSession session) {
        var request = new MockHttpServletRequest();
        request.setSession(session);
        return request;
    }

    long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    String state(LocalLoginHandle handle) {
        return jdbc.sql("SELECT state FROM laslog.local_login_sessions WHERE login_id=:id")
                .param("id", handle.loginId())
                .query(String.class)
                .single();
    }

    record Callback(
            MockHttpSession session,
            MockHttpServletRequest request,
            OAuth2AuthenticationToken auth) {}

    record Local(MockHttpSession session, OAuth2AuthenticationToken auth, LocalLoginHandle handle) {
        MockHttpServletRequest request() {
            return IndependentPgFixture.request(session);
        }
    }

    static TokenSnapshotCipher cipher() {
        return new TokenSnapshotCipher("fixture", Map.of("fixture", new byte[32]));
    }

    static final class MutableClock extends Clock {
        volatile Instant time = Instant.now().truncatedTo(ChronoUnit.MICROS);

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return time;
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Import({
        MyBatisPersistenceConfiguration.class,
        WorkStorageHealthConfiguration.class,
        CustodySessionAdapterConfiguration.class,
        CustodyBackChannelConfiguration.class
    })
    static class Beans {
        @Bean
        MutableClock clock() {
            return new MutableClock();
        }

        @Bean
        TimeAuthority time(MutableClock clock) {
            return new TimeAuthority(clock, System::nanoTime);
        }

        @Bean(initMethod = "start")
        SessionTokenCustody custody(
                SessionCustodyMapper mapper,
                PlatformTransactionManager tx,
                TimeAuthority time,
                ObjectProvider<FormalStreamStore> formal) {
            return new SessionTokenCustody(mapper, cipher(), tx, time, null, formal::getObject);
        }

        @Bean
        FormalStreamStore formal(DataSource dataSource, SessionTokenCustody custody) {
            return new FormalStreamStore(dataSource, custody);
        }

        @Bean
        ClientRegistrationRepository registrations() {
            return new InMemoryClientRegistrationRepository(
                    ClientRegistration.withRegistrationId(REGISTRATION)
                            .clientId(RECIPIENT)
                            .clientSecret("fixture-only-secret")
                            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                            .redirectUri("https://log.example/callback")
                            .authorizationUri(ISSUER + "/authorize")
                            .tokenUri(ISSUER + "/token")
                            .jwkSetUri(ISSUER + "/jwks")
                            .issuerUri(ISSUER)
                            .scope("openid")
                            .userNameAttributeName("sub")
                            .build());
        }

        @Bean
        LasSsoClientProperties properties() {
            return new LasSsoClientProperties(
                    REGISTRATION,
                    null,
                    null,
                    null,
                    null,
                    null,
                    Duration.ofSeconds(180),
                    LasSsoClientProperties.SessionMode.INDEPENDENT,
                    Duration.ofSeconds(60));
        }

        @Bean
        IndependentBrowserSessionAdapter adapter(
                CustodyAuthorizedClientRepository clients,
                SessionTokenCustody custody,
                LogoutReplayCustody replay) {
            return new IndependentBrowserSessionAdapter(
                    clients, custody, replay, ISSUER, RECIPIENT);
        }

        @Bean
        LasSsoIndependentSession sdk(
                LasSsoClientProperties properties,
                ClientRegistrationRepository registrations,
                IndependentBrowserSessionAdapter adapter,
                MutableClock clock) {
            return IndependentSdkFixture.session(properties, registrations, adapter, clock);
        }
    }
}
