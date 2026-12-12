package org.las.log.identity.bff;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.las.log.identity.bff.OidcTestSupport.query;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.las.log.LasLogApplication;
import org.las.log.gateway.GatewayCredentials;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.platform.deletion.IndependentLedgerFixture;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A real Tomcat/SDK/PostgreSQL RP with only the external OP replaced. */
@SpringBootTest(
        classes = {LasLogApplication.class, IndependentBffRuntimeIntegrationTest.TestClock.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "server.address=127.0.0.1",
            "server.ssl.enabled=true",
            "laslog.onboarding.enabled=true",
            "laslog.sso-access.enabled=true",
            "laslog.bff.enabled=true",
            "las.sso.client.session-mode=independent",
            "las.sso.client.session-idle-lifetime=P14D",
            "las.sso.client.session-absolute-lifetime=P30D",
            "laslog.formal-stream.enabled=true",
            "laslog.formal-stream.poll-interval=PT1S",
            "laslog.bff.scopes=openid",
            "laslog.bff.http-timeout=PT2S",
            "laslog.bff.refresh-before-expiry=PT30S",
            "laslog.bff.logout-state-ttl=PT60S",
            "laslog.bff.worker-interval=PT5M",
            "laslog.bff.worker-batch=2",
            "laslog.security-state.enabled=true",
            "laslog.security-state.active-key-id=fixture",
            "laslog.security-state.token-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.sso-session-adapters.enabled=true",
            "laslog.sso-session-adapters.idle-lifetime=PT60S",
            "laslog.sso-session-adapters.absolute-lifetime=PT180S",
            "laslog.sso-refresh.enabled=true",
            "laslog.sso-refresh.timeout=PT2S",
            "laslog.sso-backchannel.enabled=true",
            "laslog.sso-backchannel.lease=PT5S",
            "laslog.sso-backchannel.replay-retention=PT180S",
            "laslog.sso-backchannel.sid-retention=PT360S",
            "laslog.sso-revocation.enabled=true",
            "laslog.sso-revocation.timeout=PT2S",
            "laslog.sso-revocation.lease=PT5S",
            "laslog.sso-revocation.max-attempts=3",
            "laslog.sso-revocation.backoff=PT2S",
            "laslog.sso-revocation.max-backoff=PT8S",
            "laslog.sso-revocation.receipt-retention=PT30S",
            "laslog.sso-revocation.failed-secret-retention=PT10S",
            "laslog.sso-revocation.cleanup-batch=10",
            "laslog.gateway.enabled=true",
            "laslog.gateway.active-digest-key-id=fixture",
            "laslog.gateway.digest-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        })
@Isolated("The real outbound clients share the default JSSE context during this fixture")
@DirtiesContext
@Testcontainers(disabledWithoutDocker = true)
class IndependentBffRuntimeIntegrationTest {
    private static final String ENTRY = "/api/v1/entry-state";
    private static final String GATEWAY = "/api/v1/gateway/service";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static volatile Duration utcAdjustment = Duration.ZERO;
    private static IndependentSessionIssuer issuer;

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    @LocalServerPort int port;
    @Autowired GatewayCredentials gatewayCredentials;
    @Autowired GatewayMapper gateways;

    @DynamicPropertySource
    static void endpoints(DynamicPropertyRegistry registry) throws Exception {
        IndependentLedgerFixture.configure(POSTGRES, registry);
        issuer = new IndependentSessionIssuer();
        issuer.configure(registry);
    }

    @AfterAll
    static void closeIssuer() throws Exception {
        if (issuer != null) issuer.close();
    }

    @Test
    void localIdentitySurvivesOpEligibilityOutageButNotExactRevocationAndCannotActAsMachine()
            throws Exception {
        try (var http =
                HttpClient.newBuilder()
                        .sslContext(issuer.trust())
                        .connectTimeout(Duration.ofSeconds(3))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build()) {
            // The first authorization can succeed only after a real authenticated HEAD establishes
            // the initial prefix.
            var ready =
                    await().atMost(Duration.ofSeconds(8))
                            .until(() -> authorize(http), response -> response.statusCode() != 503);
            var first = login(http, ready);
            var sibling = login(http, authorize(http));
            assertThat(sibling.cookie()).isNotEqualTo(first.cookie());
            int eligibilityBefore = issuer.eligibilityRequests();
            assertThat(eligibilityBefore).isPositive();
            issuer.stopEligibility();
            // Expire the minute-long eligibility observation without sleeping or altering any
            // persisted login.
            utcAdjustment = Duration.ofSeconds(90);
            assertLocalIdentity(http, first);

            var cookieAsMachine = get(http, GATEWAY, first.cookie(), null);
            assertAuthenticationRequired(cookieAsMachine);
            assertThat(cookieAsMachine.headers().firstValue("Set-Cookie")).isEmpty();

            // Provision only a gateway credential, not an SSO principal, session, or formal-stream
            // checkpoint.
            UUID gateway = UUID.randomUUID();
            var credential = gatewayCredentials.issue(gateway);
            Instant now = Instant.now();
            assertThat(
                            gateways.insert(
                                    new GatewayMapper.Row(
                                            gateway,
                                            "Isolated test gateway",
                                            "ACTIVE",
                                            0,
                                            1,
                                            credential.keyId(),
                                            credential.digest(),
                                            now,
                                            now,
                                            null)))
                    .isOne();
            var machine = get(http, GATEWAY, first.cookie(), credential.token());
            assertThat(machine.statusCode()).isEqualTo(200);
            assertThat(body(machine).path("data").path("gatewayId").stringValue())
                    .isEqualTo(gateway.toString());
            assertThat(machine.headers().firstValue("Set-Cookie")).isEmpty();
            assertAuthenticationRequired(get(http, ENTRY, null, credential.token()));
            assertLocalIdentity(http, first);

            assertThat(issuer.revokeAndAwaitAcknowledgment(first.sid()))
                    .as("the RP acknowledged the committed formal participation revocation")
                    .isTrue();
            var rejected = get(http, ENTRY, first.cookie(), null);
            assertThat(rejected.statusCode()).isEqualTo(401);
            assertThat(body(rejected).path("error").path("code").stringValue())
                    .isIn("AUTHENTICATION_REQUIRED", "SESSION_EXPIRED");
            assertLocalIdentity(http, sibling); // Same subject, different signed participation.
            assertThat(issuer.tokenRequests())
                    .isEqualTo(2); // Only the two authorization-code exchanges, never a refresh.
            assertThat(issuer.eligibilityRequests()).isEqualTo(eligibilityBefore);
        }
    }

    private HttpResponse<String> authorize(HttpClient http) throws Exception {
        return get(http, "/oauth2/authorization/las-sso?returnTo=%2Fworkspace", null, null);
    }

    private Browser login(HttpClient http, HttpResponse<String> start) throws Exception {
        assertThat(start.statusCode()).isEqualTo(302);
        String pendingCookie = cookie(start);
        var authorization = query(location(start).getRawQuery());
        assertThat(authorization)
                .containsEntry("redirect_uri", IndependentSessionIssuer.CALLBACK)
                .containsEntry("code_challenge_method", "S256");
        UUID sid = UUID.randomUUID();
        UUID code = issuer.issueCode(sid, authorization);
        var callback =
                get(
                        http,
                        "/login/oauth2/code/las-sso?code="
                                + code
                                + "&state="
                                + URLEncoder.encode(authorization.get("state"), UTF_8),
                        pendingCookie,
                        null);
        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(location(callback).getPath()).isEqualTo("/workspace");
        String browserCookie = cookie(callback);
        assertThat(browserCookie).isNotEqualTo(pendingCookie);
        return new Browser(sid, browserCookie);
    }

    private void assertLocalIdentity(HttpClient http, Browser browser) throws Exception {
        var session = get(http, "/api/auth/session", browser.cookie(), null);
        assertThat(session.statusCode()).isEqualTo(200);
        var identity = body(session);
        assertThat(identity.path("authenticated").booleanValue()).isTrue();
        assertThat(identity.path("user").path("sub").stringValue())
                .isEqualTo(issuer.subject().toString());
        var entry = get(http, ENTRY, browser.cookie(), null);
        assertThat(entry.statusCode()).isEqualTo(200);
        assertThat(body(entry).path("data").path("relationship").stringValue())
                .isEqualTo("UNENTERED");
    }

    private static void assertAuthenticationRequired(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(body(response).path("error").path("code").stringValue())
                .isEqualTo("AUTHENTICATION_REQUIRED");
    }

    private HttpResponse<String> get(
            HttpClient http, String path, String cookie, String machineCredential)
            throws Exception {
        var request =
                HttpRequest.newBuilder(URI.create("https://127.0.0.1:" + port + path))
                        .timeout(Duration.ofSeconds(4));
        if (cookie != null) request.header("Cookie", cookie);
        if (machineCredential != null)
            request.header("Authorization", "Bearer " + machineCredential);
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private static URI location(HttpResponse<String> response) {
        return URI.create(response.headers().firstValue("Location").orElseThrow());
    }

    private static String cookie(HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").stream()
                .filter(value -> value.startsWith("__Host-laslog_session="))
                .findFirst()
                .orElseThrow()
                .split(";", 2)[0];
    }

    private static JsonNode body(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    private record Browser(UUID sid, String cookie) {}

    @TestConfiguration(proxyBeanMethods = false)
    static class TestClock {
        // The SDK compares the full callback URL with the registered public origin.
        // Model the fixed edge authority without accepting caller-supplied forwarding headers.
        @Bean
        WebServerFactoryCustomizer<TomcatServletWebServerFactory> publicAuthority() {
            return factory ->
                    factory.addConnectorCustomizers(
                            connector -> {
                                connector.setProxyName(
                                        URI.create(IndependentSessionIssuer.ORIGIN).getHost());
                                connector.setProxyPort(443);
                            });
        }

        @Bean
        @Primary
        TimeAuthority adjustedTimeAuthority() {
            return new TimeAuthority(
                    new Clock() {
                        @Override
                        public Instant instant() {
                            return Instant.now().plus(utcAdjustment);
                        }

                        @Override
                        public ZoneId getZone() {
                            return ZoneOffset.UTC;
                        }

                        @Override
                        public Clock withZone(ZoneId zone) {
                            return this;
                        }
                    },
                    System::nanoTime);
        }
    }
}
