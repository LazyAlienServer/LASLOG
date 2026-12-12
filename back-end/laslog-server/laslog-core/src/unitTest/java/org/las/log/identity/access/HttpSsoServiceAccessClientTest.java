package org.las.log.identity.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class HttpSsoServiceAccessClientTest {

    private HttpServer server;
    private final List<HttpClient> clients = new ArrayList<>();

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
        clients.forEach(HttpClient::close);
    }

    @Test
    void acceptsOnlyStrictVerifiedSuccessPayload() throws Exception {
        UUID subject = UUID.randomUUID();
        AtomicReference<String> credentials = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/principals/" + subject + "/service-access", exchange -> {
            credentials.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = ("{\"issuer\":\"https://auth.example\",\"subject\":\"" + subject
                    + "\",\"decision\":\"ALLOWED\",\"reason\":\"ACTIVE\",\"stateEpoch\":\"epoch-a\",\"stateVersion\":3,"
                    + "\"changedAt\":\"2026-10-02T00:00:00Z\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
        var properties = new SsoAccessProperties(true, "https://auth.example",
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "laslog-client", "secret", Duration.ofSeconds(2));
        var client = new HttpSsoServiceAccessClient(http(), properties);

        SsoAccessState state = client.query(subject);
        assertThat(state.version()).isEqualTo(3);
        assertThat(state.stateEpoch()).isEqualTo("epoch-a");
        assertThat(credentials.get()).isEqualTo("Basic " + Base64.getEncoder()
                .encodeToString("laslog-client:secret".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsRedirectsUnknownFieldsAndOversizedBodies() throws Exception {
        UUID subject = UUID.randomUUID();
        AtomicReference<String> payload = new AtomicReference<>("redirect");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/principals/" + subject + "/service-access", exchange -> {
            byte[] body = "redirect".equals(payload.get()) ? new byte[0] : payload.get().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if ("redirect".equals(payload.get())) {
                exchange.getResponseHeaders().set("Location", "https://evil.example");
                exchange.sendResponseHeaders(302, -1);
            } else {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            }
        });
        server.start();
        var properties = new SsoAccessProperties(true, "https://auth.example",
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "client", "secret", Duration.ofSeconds(2));
        var client = new HttpSsoServiceAccessClient(http(), properties);
        assertThatThrownBy(() -> client.query(subject)).isInstanceOf(SsoStateUnavailableException.class);

        payload.set("{\"issuer\":\"https://auth.example\",\"subject\":\"" + subject
                + "\",\"decision\":\"ALLOWED\",\"reason\":\"ACTIVE\",\"stateEpoch\":\"epoch-a\",\"stateVersion\":1,"
                + "\"changedAt\":\"2026-10-02T00:00:00Z\",\"extra\":true}");
        assertThatThrownBy(() -> client.query(subject)).isInstanceOf(SsoStateUnavailableException.class);
        payload.set("x".repeat(17 * 1024));
        assertThatThrownBy(() -> client.query(subject)).isInstanceOf(SsoStateUnavailableException.class);
    }

    @Test
    void rejectsWrongIdentityMalformedShapesDuplicatesAndTrailingTokens() throws Exception {
        UUID subject = UUID.randomUUID();
        String valid = payload(subject);
        var response = new AtomicReference<>(valid);
        serve(subject, response, 200, "application/json");
        try (var http = HttpClient.newHttpClient()) {
            var client = client(http, Duration.ofSeconds(2));
            for (String body : List.of(
                    valid.replace("https://auth.example", "https://evil.example"),
                    valid.replace(subject.toString(), UUID.randomUUID().toString()),
                    valid.replace("\"stateEpoch\":\"epoch-a\",", ""),
                    valid.replace("\"epoch-a\"", "null"),
                    valid.replace("\"epoch-a\"", "123"),
                    valid.replace("epoch-a", " "),
                    valid.replace("epoch-a", "x".repeat(65)),
                    valid.replace("\"stateEpoch\":\"epoch-a\"", "\"stateEpoch\":\"epoch-a\",\"stateEpoch\":\"epoch-b\""),
                    valid.replace("\"stateVersion\":3", "\"stateVersion\":\"3\""),
                    valid.replace("\"stateVersion\":3", "\"stateVersion\":3.0"),
                    valid.replace("\"stateVersion\":3", "\"stateVersion\":9223372036854775808"),
                    valid.replace("\"stateVersion\":3", "\"stateVersion\":0"),
                    valid.replace("\"stateVersion\":3", "\"stateVersion\":-1"),
                    valid.replace("\"stateVersion\":3", "\"stateVersion\":true"),
                    valid.replace("\"stateVersion\":3", "\"stateVersion\":null"),
                    valid.replace("\"ALLOWED\"", "\"UNKNOWN\""),
                    valid.replace("\"ACTIVE\"", "\"UNKNOWN\""),
                    valid.replace("\"ACTIVE\"", "\"ACCOUNT_FROZEN\""),
                    valid.replace("\"changedAt\":\"2026-10-02T00:00:00Z\"", "\"changedAt\":null"),
                    valid.replace("2026-10-02T00:00:00Z", "2026-10-02T08:00:00+08:00"),
                    valid.replace("\"reason\":\"ACTIVE\",", ""),
                    valid.replace("\"reason\":\"ACTIVE\"", "\"reason\":\"ACTIVE\",\"reason\":\"ACTIVE\""),
                    valid + " {}", "null", "[]", "{invalid")) {
                response.set(body);
                assertThatThrownBy(() -> client.query(subject)).isInstanceOf(SsoStateUnavailableException.class)
                        .hasMessage("SSO account state could not be confirmed.");
            }
        }
    }

    @Test
    void validDenialAndUnknownSubjectStayDifferentFromUnavailable() throws Exception {
        UUID subject = UUID.randomUUID();
        var response = new AtomicReference<>(payload(subject).replace("ALLOWED", "DENIED").replace("ACTIVE", "ACCOUNT_FROZEN"));
        serve(subject, response, 200, "application/json;charset=UTF-8");
        try (var http = HttpClient.newHttpClient()) {
            var client = client(http, Duration.ofSeconds(2));
            assertThat(client.query(subject).reason()).isEqualTo(SsoAccessState.Reason.ACCOUNT_FROZEN);
            response.set(payload(subject).replace("ALLOWED", "DENIED").replace("ACTIVE", "PRINCIPAL_NOT_FOUND")
                    .replace("\"stateVersion\":3", "\"stateVersion\":0")
                    .replace("\"2026-10-02T00:00:00Z\"", "null"));
            assertThat(client.query(subject).reason()).isEqualTo(SsoAccessState.Reason.PRINCIPAL_NOT_FOUND);
        }
    }

    @Test
    void httpAuthenticationAndServiceErrorsAreUnavailableNotAccountDenial() throws Exception {
        UUID subject = UUID.randomUUID();
        for (int code : List.of(401, 403, 404, 429, 500, 503)) {
            serve(subject, new AtomicReference<>(payload(subject)), code, "application/json");
            try (var http = HttpClient.newHttpClient()) {
                assertThatThrownBy(() -> client(http, Duration.ofSeconds(2)).query(subject))
                        .isInstanceOf(SsoStateUnavailableException.class);
            }
            server.stop(0);
        }
    }

    @Test
    void bodyDeadlineCoversStallsAfterHeadersAndDoesNotFollowRedirect() throws Exception {
        UUID subject = UUID.randomUUID();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor(); var http = HttpClient.newHttpClient()) {
            server.setExecutor(executor);
            server.createContext("/internal/v1/principals/" + subject + "/service-access", exchange -> {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, 0);
                try (var body = exchange.getResponseBody()) {
                    body.write('{');
                    body.flush();
                    Thread.sleep(1500);
                    body.write('}');
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (java.io.IOException ignored) {
                    // The consumer canceled the bounded request.
                }
            });
            server.start();
            long started = System.nanoTime();
            assertThatThrownBy(() -> client(http, Duration.ofMillis(200)).query(subject))
                    .isInstanceOf(SsoStateUnavailableException.class);
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(1));
            try (var redirecting = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS).build()) {
                assertThatThrownBy(() -> new HttpSsoServiceAccessClient(redirecting, properties(Duration.ofSeconds(2))))
                        .isInstanceOf(IllegalArgumentException.class);
            }
        }
    }

    @Test
    void rejectsUnexpectedContentTypeAndNonUtf8Charset() throws Exception {
        UUID subject = UUID.randomUUID();
        serve(subject, new AtomicReference<>(payload(subject)), 200, "text/html");
        try (var http = HttpClient.newHttpClient()) {
            assertThatThrownBy(() -> client(http, Duration.ofSeconds(2)).query(subject))
                    .isInstanceOf(SsoStateUnavailableException.class);
        }
        server.stop(0);
        serve(subject, new AtomicReference<>(payload(subject)), 200, "application/json;charset=ISO-8859-1");
        try (var http = HttpClient.newHttpClient()) {
            assertThatThrownBy(() -> client(http, Duration.ofSeconds(2)).query(subject))
                    .isInstanceOf(SsoStateUnavailableException.class);
        }
    }

    @Test
    void configurationRejectsUnsafeUrisAndDoesNotPrintSecrets() {
        assertThatThrownBy(() -> new SsoAccessProperties(true, "https://auth.example",
                URI.create("http://remote.example"), "client", "secret", Duration.ofSeconds(2)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SsoAccessProperties(true, "https://auth.example",
                URI.create("https://user:pass@auth.example"), "client", "secret", Duration.ofSeconds(2)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SsoAccessProperties(true, "https://auth.example?other=true",
                URI.create("https://auth.example"), "client", "secret", Duration.ofSeconds(2)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SsoAccessProperties(true, "https://auth.example",
                URI.create("https://auth.example"), "client", "secret", Duration.ofSeconds(60)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new SsoAccessProperties(true, "https://auth.example", URI.create("https://auth.example"),
                "client", "canary-secret", Duration.ofSeconds(2)).toString()).doesNotContain("canary-secret");
        assertThat(new SsoAccessProperties(false, null, null, null, null, null).enabled()).isFalse();
    }

    @Test void upstream429HasBoundedSafeRetryAfterWithoutAnyAutomaticRetry() throws Exception {
        UUID subject=UUID.randomUUID();var retry=new AtomicReference<>("10");var calls=new java.util.concurrent.atomic.AtomicInteger();
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/internal/v1/principals/"+subject+"/service-access",exchange->{calls.incrementAndGet();exchange.getResponseHeaders().set("Retry-After",retry.get());exchange.sendResponseHeaders(429,-1);exchange.close();});server.start();
        var client=client(http(),Duration.ofSeconds(2));
        assertThatThrownBy(()->client.query(subject)).isInstanceOfSatisfying(SsoStateUnavailableException.class,error->{assertThat(error.kind()).isEqualTo(SsoStateUnavailableException.Kind.RATE_LIMITED);assertThat(error.retryAfter()).isEqualTo(Duration.ofSeconds(10));});
        retry.set("999999");assertThatThrownBy(()->client.query(subject)).isInstanceOfSatisfying(SsoStateUnavailableException.class,error->assertThat(error.retryAfter()).isEqualTo(Duration.ofHours(24)));
        retry.set("malformed-private-response");assertThatThrownBy(()->client.query(subject)).isInstanceOfSatisfying(SsoStateUnavailableException.class,error->{assertThat(error.retryAfter()).isEqualTo(Duration.ofSeconds(1));assertThat(error.getMessage()).doesNotContain("private");});
        assertThat(calls).hasValue(3);
    }

    private HttpSsoServiceAccessClient client(HttpClient http, Duration timeout) {
        return new HttpSsoServiceAccessClient(http, properties(timeout));
    }

    private HttpClient http() {
        HttpClient http = HttpClient.newHttpClient();
        clients.add(http);
        return http;
    }

    private SsoAccessProperties properties(Duration timeout) {
        return new SsoAccessProperties(true, "https://auth.example",
                URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "client", "secret", timeout);
    }

    private void serve(UUID subject, AtomicReference<String> response, int status, String type) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/principals/" + subject + "/service-access", exchange -> {
            byte[] body = response.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", type);
            exchange.sendResponseHeaders(status, body.length);
            try (var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
    }

    private static String payload(UUID subject) {
        return "{\"issuer\":\"https://auth.example\",\"subject\":\"" + subject
                + "\",\"decision\":\"ALLOWED\",\"reason\":\"ACTIVE\",\"stateEpoch\":\"epoch-a\",\"stateVersion\":3,"
                + "\"changedAt\":\"2026-10-02T00:00:00Z\"}";
    }
}
