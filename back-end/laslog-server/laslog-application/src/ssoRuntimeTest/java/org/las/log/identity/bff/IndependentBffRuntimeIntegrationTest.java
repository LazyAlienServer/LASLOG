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
import java.util.Map;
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
            "laslog.sso.access.enabled=true",
            "laslog.sso.enabled=true",
            "laslog.sso.session.idle-timeout=P14D",
            "laslog.sso.session.absolute-timeout=P30D",
            "laslog.sso.revocation-sync.poll-interval=PT1S",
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
            "laslog.sso.revocation.cleanup-batch=10",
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
    private static final String LOGIN_CONTEXT = "X-Laslog-Login-Context";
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
            var original = login(http, ready);
            var sibling = login(http, authorize(http));
            assertThat(sibling.cookie()).isNotEqualTo(original.cookie());
            String marker = assertLocalIdentity(http, original);
            String siblingMarker = assertLocalIdentity(http, sibling);
            assertThat(siblingMarker).isNotEqualTo(marker);
            var csrf =
                    http.send(
                            browserRequest("/api/auth/csrf", original.cookie())
                                    .header(LOGIN_CONTEXT, marker)
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            assertThat(csrf.statusCode()).isEqualTo(200);
            assertThat(csrf.headers().firstValue(LOGIN_CONTEXT)).contains(marker);
            var first = reauthenticate(http, original, body(csrf).path("token").stringValue());
            assertThat(first.cookie()).isNotEqualTo(original.cookie());
            assertThat(assertLocalIdentity(http, first)).isEqualTo(marker);
            assertThat(
                            get(http, "/api/auth/session", original.cookie(), null)
                                    .headers()
                                    .firstValue(LOGIN_CONTEXT))
                    .isEmpty();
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
                    .isEqualTo(3); // Two logins and one reauthentication, never a refresh.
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
        var callback = callback(http, pendingCookie, sid, authorization);
        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(location(callback).getPath()).isEqualTo("/workspace");
        String browserCookie = cookie(callback);
        assertThat(browserCookie).isNotEqualTo(pendingCookie);
        return new Browser(sid, browserCookie);
    }

    private Browser reauthenticate(HttpClient http, Browser browser, String proof)
            throws Exception {
        var response =
                http.send(
                        browserRequest("/api/auth/reauthenticate", browser.cookie())
                                .header("Origin", IndependentSessionIssuer.ORIGIN)
                                .header("Content-Type", "application/x-www-form-urlencoded")
                                .POST(
                                        HttpRequest.BodyPublishers.ofString(
                                                "_csrf="
                                                        + URLEncoder.encode(proof, UTF_8)
                                                        + "&returnTo=%2Fworkspace"))
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(303);
        var start = get(http, location(response).toString(), browser.cookie(), null);
        assertThat(start.statusCode()).isEqualTo(302);
        var authorization = query(location(start).getRawQuery());
        assertThat(authorization).containsEntry("prompt", "login").containsEntry("max_age", "0");
        var callback = callback(http, browser.cookie(), browser.sid(), authorization);
        assertThat(callback.statusCode()).isEqualTo(302);
        assertThat(location(callback).getPath()).isEqualTo("/workspace");
        String rotated = cookie(callback);
        var recent = get(http, "/api/auth/recent-password", rotated, null);
        assertThat(recent.statusCode()).isEqualTo(200);
        assertThat(body(recent).path("recent").booleanValue()).isTrue();
        return new Browser(browser.sid(), rotated);
    }

    private HttpResponse<String> callback(
            HttpClient http, String cookie, UUID sid, Map<String, String> authorization)
            throws Exception {
        UUID code = issuer.issueCode(sid, authorization);
        return get(
                http,
                "/login/oauth2/code/las-sso?code="
                        + code
                        + "&state="
                        + URLEncoder.encode(authorization.get("state"), UTF_8),
                cookie,
                null);
    }

    private String assertLocalIdentity(HttpClient http, Browser browser) throws Exception {
        var session = get(http, "/api/auth/session", browser.cookie(), null);
        assertThat(session.statusCode()).isEqualTo(200);
        var identity = body(session);
        assertThat(identity.path("authenticated").booleanValue()).isTrue();
        assertThat(identity.path("user").path("sub").stringValue())
                .isEqualTo(issuer.subject().toString());
        String marker = session.headers().firstValue(LOGIN_CONTEXT).orElseThrow();
        var entry = get(http, ENTRY, browser.cookie(), null);
        assertThat(entry.statusCode()).isEqualTo(200);
        assertThat(entry.headers().firstValue(LOGIN_CONTEXT)).contains(marker);
        assertThat(body(entry).path("data").path("relationship").stringValue())
                .isEqualTo("UNENTERED");
        return marker;
    }

    private static void assertAuthenticationRequired(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(body(response).path("error").path("code").stringValue())
                .isEqualTo("AUTHENTICATION_REQUIRED");
    }

    private HttpRequest.Builder browserRequest(String path, String cookie) {
        var request =
                HttpRequest.newBuilder(URI.create("https://127.0.0.1:" + port + path))
                        .timeout(Duration.ofSeconds(4));
        if (cookie != null) request.header("Cookie", cookie);
        return request;
    }

    private HttpResponse<String> get(
            HttpClient http, String path, String cookie, String machineCredential)
            throws Exception {
        var request = browserRequest(path, cookie);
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
