package org.las.log.gateway.login;

import static org.assertj.core.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.api.*;
import org.las.log.gateway.*;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Real HTTP + PostgreSQL + bounded name-profile HTTP fixture. No official game/SSO account is
 * simulated as real.
 */
@SpringBootTest(
        classes = {LasLogApplication.class, GatewayLoginIntegrationTest.TimeFixture.class},
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "laslog.gateway.enabled=true",
            "laslog.gateway.active-digest-key-id=fixture",
            "laslog.gateway.digest-keys.fixture=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "laslog.gateway.development-loopback-http=true",
            "laslog.gateway.login.enabled=true",
            "laslog.gateway.login.profile-timeout=PT1S",
            "laslog.gateway.login.profile-validity=PT20S",
            "laslog.gateway.login.attempt-validity=PT10S",
            "laslog.gateway.login.pending-connection-validity=PT30S",
            "laslog.gateway.login.maximum-profile-concurrency=2",
            "laslog.gateway.login.maximum-open-connections=3",
            "laslog.gateway.login.development-loopback-profile-http=true",
            "laslog.gateway.login.maintenance-interval=PT1H",
            "laslog.gateway.login.maintenance-batch=100"
        })
@Testcontainers(disabledWithoutDocker = true)
@org.springframework.test.annotation.DirtiesContext(
        classMode =
                org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class GatewayLoginIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    static final UUID PREMIUM = UUID.fromString("11111111-2222-4333-8444-555555555555");
    static final AtomicReference<String> MODE = new AtomicReference<>("ABSENT");
    static final AtomicInteger CALLS = new AtomicInteger();
    static final AtomicBoolean LEAK = new AtomicBoolean();
    static volatile CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
    static final ExecutorService PROFILE_THREADS = Executors.newCachedThreadPool();
    static final HttpServer PROFILES;

    static {
        try {
            PROFILES = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            PROFILES.setExecutor(PROFILE_THREADS);
            PROFILES.createContext(
                    "/profiles/",
                    exchange -> {
                        CALLS.incrementAndGet();
                        if (exchange.getRequestHeaders().containsKey("Authorization"))
                            LEAK.set(true);
                        String name =
                                exchange.getRequestURI().getPath().substring("/profiles/".length());
                        String mode = name.equals("W09BFail") ? "ERROR" : MODE.get();
                        if (mode.equals("HOLD")) {
                            entered.countDown();
                            try {
                                release.await(5, TimeUnit.SECONDS);
                            } catch (InterruptedException stopped) {
                                Thread.currentThread().interrupt();
                            }
                        }
                        int status =
                                mode.equals("ERROR")
                                        ? 503
                                        : mode.equals("ABSENT")
                                                ? 404
                                                : mode.equals("REDIRECT") ? 302 : 200;
                        if (mode.equals("REDIRECT"))
                            exchange.getResponseHeaders().set("Location", "/profiles/Trap");
                        String body =
                                mode.equals("WRONG_NAME")
                                        ? "{\"id\":\""
                                                + PREMIUM.toString().replace("-", "")
                                                + "\",\"name\":\"Wrong\"}"
                                        : mode.equals("DUPLICATE")
                                                ? "{\"id\":\"bad\",\"id\":\""
                                                        + PREMIUM.toString().replace("-", "")
                                                        + "\",\"name\":\""
                                                        + name
                                                        + "\"}"
                                                : mode.equals("OVERSIZED")
                                                        ? "x".repeat(17000)
                                                        : "{\"id\":\""
                                                                + PREMIUM.toString()
                                                                        .replace("-", "")
                                                                + "\",\"name\":\""
                                                                + name
                                                                + "\"}";
                        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "application/json");
                        try {
                            exchange.sendResponseHeaders(status, bytes.length);
                            try (var output = exchange.getResponseBody()) {
                                output.write(bytes);
                            }
                        } catch (java.io.IOException closed) {
                            exchange.close();
                        }
                    });
            PROFILES.start();
        } catch (Exception failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    @DynamicPropertySource
    static void profilePolicy(DynamicPropertyRegistry properties) {
        properties.add(
                "laslog.gateway.login.profile-base-uri",
                () -> "http://127.0.0.1:" + PROFILES.getAddress().getPort() + "/profiles/");
    }

    @AfterAll
    static void stop() {
        PROFILES.stop(0);
        PROFILE_THREADS.shutdownNow();
    }

    @LocalServerPort int port;
    @Autowired JdbcClient jdbc;
    @Autowired GatewayMapper gateways;
    @Autowired GatewayLoginMapper mapper;
    @Autowired GatewayCredentials secrets;
    @Autowired GatewayServiceIdentity identities;
    @Autowired GatewayLoginService service;
    @Autowired GatewayLoginCleanup cleanup;
    @Autowired MutableClock clock;
    @Autowired EntryMapper entry;
    @Autowired PlatformTransactionManager transactions;
    final JsonMapper json = JsonMapper.builder().build();
    HttpClient http;
    UUID gateway;
    String credential;

    @BeforeEach
    void setup() {
        MODE.set("ABSENT");
        CALLS.set(0);
        LEAK.set(false);
        entered = new CountDownLatch(1);
        release = new CountDownLatch(1);
        // Match maintain_activity: session rows before live arrivals, including when collection is
        // off.
        jdbc.sql(
                        "TRUNCATE laslog.activity_gateway_sessions,laslog.activity_live_arrivals,laslog.gateway_endpoint_admission_keys,laslog.gateway_endpoints,laslog.gateway_endpoint_inventories,laslog.minecraft_challenge_confirmations,laslog.minecraft_binding_challenges,laslog.minecraft_identity_links,laslog.gateway_login_operations,laslog.gateway_login_clock,laslog.gateway_private_purge_context,laslog.gateway_login_receipts,laslog.gateway_game_connections,laslog.gateway_native_observations,laslog.gateway_login_attempts,laslog.gateway_native_connections,laslog.gateway_server_scopes,laslog.gateway_mutation_receipts,laslog.gateway_service_principals,laslog.minecraft_name_routes,laslog.minecraft_retry_windows")
                .update();
        jdbc.sql("INSERT INTO laslog.gateway_login_clock VALUES(true,'1970-01-01T00:00:00Z')")
                .update();
        jdbc.sql("UPDATE laslog.platform_authority_gate SET initialized=true").update();
        gateway = UUID.randomUUID();
        var token = secrets.issue(gateway);
        credential = token.token();
        gateways.insert(
                new GatewayMapper.Row(
                        gateway,
                        "HTTP fixture gateway",
                        "ACTIVE",
                        0,
                        1,
                        token.keyId(),
                        token.digest(),
                        clock.instant(),
                        clock.instant(),
                        null));
        http =
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(3))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
    }

    @AfterEach
    void close() {
        release.countDown();
        http.shutdownNow();
    }

    @Test
    void actualOfflineAttemptOutcomeRegistrationReadAndEndUseOnlyServerIssuedIds()
            throws Exception {
        var attempt = attempt("W09Offline", "ABSENT", null);
        assertThat(attempt.get("selectedMode").stringValue()).isEqualTo("OFFLINE");
        assertThat(CALLS.get()).isOne();
        UUID id = UUID.fromString(attempt.get("attemptId").stringValue());
        assertThat(id.version()).isEqualTo(7);
        var identity = identity(attempt);
        var outcome = outcome(attempt, identity);
        assertThat(outcome.get("attemptId").stringValue()).isEqualTo(id.toString());
        var registered = register(attempt, identity);
        String connection = registered.get("connectionId").stringValue();
        assertThat(registered.get("confirmationRequirement").stringValue())
                .isEqualTo("BIND_IDENTITY");
        assertThat(UUID.fromString(connection).version()).isEqualTo(7);
        var state = get("/connections/" + connection, credential);
        assertThat(state.statusCode()).isEqualTo(200);
        assertThat(data(state).get("state").stringValue()).isEqualTo("AWAITING_CONFIRMATION");
        var ended =
                post(
                        "/connections/" + connection + "/end",
                        Map.of(
                                "operationId",
                                UUID.randomUUID(),
                                "nativeHandle",
                                identity.get("nativeHandle"),
                                "reason",
                                "NATIVE_CHANNEL_CLOSED"));
        assertThat(ended.statusCode()).isEqualTo(200);
        assertThat(data(get("/connections/" + connection, credential)).get("state").stringValue())
                .isEqualTo("ENDED");
        assertThat(mapper.attempt(id).state()).isEqualTo("ENDED");
        assertThat(LEAK.get()).isFalse();
    }

    @Test
    void closureHttpSeparatesBusinessEndFromPhysicalEvidenceAndHidesOtherGatewayFacts()
            throws Exception {
        var attempt = attempt("ClosureHttp", "ABSENT", null);
        var original = identity(attempt);
        outcome(attempt, original);
        var registration = register(attempt, original);
        String connection = registration.get("connectionId").stringValue(),
                handle = attempt.get("gatewayConnectionId").stringValue();
        assertThat(
                        data(get("/native-connections/" + handle + "/closure", credential))
                                .get("state")
                                .stringValue())
                .isEqualTo("UNKNOWN");
        post(
                "/connections/" + connection + "/end",
                Map.of(
                        "operationId",
                        UUID.randomUUID(),
                        "nativeHandle",
                        handle,
                        "reason",
                        "NATIVE_CHANNEL_CLOSED"));
        assertThat(
                        data(get("/native-connections/" + handle + "/closure", credential))
                                .get("state")
                                .stringValue())
                .isEqualTo("UNKNOWN");
        post(
                "/native-connections/" + handle + "/end",
                nativeEnd(UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED"));
        var accepted = get("/native-connections/" + handle + "/closure", credential);
        assertThat(accepted.statusCode()).isEqualTo(200);
        assertThat(accepted.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(data(accepted).get("state").stringValue()).isEqualTo("PHYSICAL_CLOSED");
        assertThat(data(accepted).get("acceptedAt").isString()).isTrue();
        UUID other = UUID.randomUUID();
        var token = secrets.issue(other);
        gateways.insert(
                new GatewayMapper.Row(
                        other,
                        "Other",
                        "ACTIVE",
                        0,
                        1,
                        token.keyId(),
                        token.digest(),
                        clock.instant(),
                        clock.instant(),
                        null));
        assertThat(
                        data(get("/native-connections/" + handle + "/closure", token.token()))
                                .get("state")
                                .stringValue())
                .isEqualTo("UNKNOWN");
    }

    @Test
    void uuidHintIgnoresOppositeLegacyRouteAndWindowButNeverEstablishesAuthentication()
            throws Exception {
        MODE.set("FOUND");
        route("w09hint", "OFFLINE", 1);
        window("w09hint");
        var premium = attempt("W09Hint", "CLIENT", PREMIUM);
        assertThat(premium.get("routingMethod").stringValue()).isEqualTo("UUID_HINT");
        assertThat(premium.get("selectedMode").stringValue()).isEqualTo("PREMIUM");
        assertThat(premium.get("expectedPremiumUuid").stringValue()).isEqualTo(PREMIUM.toString());
        assertThat(
                        mapper.result(
                                gateway,
                                UUID.fromString(premium.get("gatewayConnectionId").stringValue())))
                .isNull();
        route("w09other", "PREMIUM", 1);
        var offline = attempt("W09Other", "CLIENT", UUID.randomUUID());
        assertThat(offline.get("selectedMode").stringValue()).isEqualTo("OFFLINE");
        assertThat(count("minecraft_name_routes")).isEqualTo(2);
        assertThat(count("minecraft_retry_windows")).isOne();
    }

    @Test
    void uuidLookupUnavailableCannotFallBackToAnExistingOfflineRouteOrWindow() throws Exception {
        MODE.set("ERROR");
        route("w09hint", "OFFLINE", 1);
        window("w09hint");
        var response =
                post(
                        "/login-attempts",
                        hello(UUID.randomUUID(), UUID.randomUUID(), "W09Hint", "CLIENT", PREMIUM));
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(code(response)).isEqualTo("PROFILE_LOOKUP_UNAVAILABLE");
        assertThat(count("gateway_game_connections")).isZero();
    }

    @Test
    void legacyCurrentRouteWinsThenEffectiveWindowThenProfileAndKeepsExactCaseOfflineUuid()
            throws Exception {
        MODE.set("ERROR");
        route("w09legacy", "OFFLINE", 4);
        var routed = attempt("W09Legacy", "ABSENT", null);
        assertThat(CALLS.get()).isZero();
        assertThat(routed.get("decisionReason").stringValue()).isEqualTo("LEGACY_ROUTE");
        window("w09window");
        var retry = attempt("W09Window", "ABSENT", null);
        assertThat(retry.get("decisionReason").stringValue()).isEqualTo("LEGACY_RETRY_WINDOW");
        assertThat(CALLS.get()).isZero();
        var identity = identity(routed);
        outcome(routed, identity);
        var registered = register(routed, identity);
        assertThat(registered.get("effectiveUuid").stringValue())
                .isEqualTo(GatewayLoginService.offline("W09Legacy").toString());
        assertThat(GatewayLoginService.offline("W09Legacy"))
                .isNotEqualTo(GatewayLoginService.offline("w09legacy"));
    }

    @Test
    void invalidProvenanceOrMalformedJsonIsRejectedBeforeProfileIoOrAttemptCreation()
            throws Exception {
        for (String source : List.of("UNKNOWN", "SYNTHESIZED", "MALFORMED")) {
            var response =
                    post(
                            "/login-attempts",
                            hello(UUID.randomUUID(), UUID.randomUUID(), "W09Bad", source, null));
            assertThat(response.statusCode()).isEqualTo(422);
        }
        var wrong =
                post(
                        "/login-attempts",
                        hello(UUID.randomUUID(), UUID.randomUUID(), "W09Bad", "CLIENT", null));
        assertThat(wrong.statusCode()).isEqualTo(400);
        var impossible = hello(UUID.randomUUID(), UUID.randomUUID(), "W09Bad", "ABSENT", null);
        String impossibleJson =
                json.writeValueAsString(impossible)
                        .replace("\"clientProtocol\":758", "\"clientProtocol\":764");
        assertThat(
                        raw(
                                        "/login-attempts",
                                        impossibleJson,
                                        impossible.get("operationId").toString(),
                                        credential)
                                .statusCode())
                .isEqualTo(422);
        UUID operation = UUID.randomUUID();
        String valid =
                json.writeValueAsString(
                        hello(operation, UUID.randomUUID(), "W09Bad", "ABSENT", null));
        for (String body :
                List.of(
                        valid.replace("\"clientProtocol\":758", "\"clientProtocol\":\"758\""),
                        valid.replace("\"effectiveProtocol\":758", "\"effectiveProtocol\":758.0"),
                        valid.replace("\"hello\":", "\"actor\":\"admin\",\"hello\":"),
                        valid.replace(
                                "\"operationId\":", "\"operationId\":\"bad\",\"operationId\":"))) {
            var response = raw("/login-attempts", body, operation.toString(), credential);
            assertThat(response.statusCode()).isEqualTo(400);
        }
        assertThat(CALLS.get()).isZero();
        assertThat(count("gateway_login_attempts")).isZero();
    }

    @Test
    void duplicateAttemptIsStableAcrossConcurrentHttpRequestsAndNeverExtendsDeadline()
            throws Exception {
        UUID operation = UUID.randomUUID(), handle = UUID.randomUUID();
        var command = hello(operation, handle, "W09Twin", "ABSENT", null);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<JsonNode> request =
                    () -> {
                        start.await();
                        var result = post("/login-attempts", command);
                        assertThat(result.statusCode()).isEqualTo(201);
                        return data(result);
                    };
            var a = pool.submit(request);
            var b = pool.submit(request);
            start.countDown();
            assertThat(a.get(8, TimeUnit.SECONDS)).isEqualTo(b.get(8, TimeUnit.SECONDS));
        }
        assertThat(count("gateway_login_attempts")).isOne();
        var before = mapper.byNative(gateway, handle).expiresAt();
        clock.advance(Duration.ofSeconds(2));
        assertThat(post("/login-attempts", command).statusCode()).isEqualTo(201);
        assertThat(mapper.byNative(gateway, handle).expiresAt()).isEqualTo(before);
        var changed = hello(operation, handle, "W09Changed", "ABSENT", null);
        assertThat(post("/login-attempts", changed).statusCode()).isEqualTo(409);
    }

    @Test
    void closeBeforeCreateAndCloseDuringOfficialLookupBothFenceDelayedRouting() throws Exception {
        UUID handle = UUID.randomUUID();
        var close =
                post(
                        "/native-connections/" + handle + "/end",
                        nativeEnd(UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED"));
        assertThat(close.statusCode()).isEqualTo(200);
        assertThat(
                        post(
                                        "/login-attempts",
                                        hello(
                                                UUID.randomUUID(),
                                                handle,
                                                "W09Closed",
                                                "ABSENT",
                                                null))
                                .statusCode())
                .isEqualTo(409);
        assertThat(count("gateway_login_attempts")).isZero();
        MODE.set("HOLD");
        UUID late = UUID.randomUUID();
        try (var pool = Executors.newSingleThreadExecutor()) {
            var pending =
                    pool.submit(
                            () ->
                                    post(
                                            "/login-attempts",
                                            hello(
                                                    UUID.randomUUID(),
                                                    late,
                                                    "W09Late",
                                                    "ABSENT",
                                                    null)));
            assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(
                            post(
                                            "/native-connections/" + late + "/end",
                                            nativeEnd(UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED"))
                                    .statusCode())
                    .isEqualTo(200);
            release.countDown();
            var response = pending.get(5, TimeUnit.SECONDS);
            assertThat(response.statusCode()).isEqualTo(409);
            assertThat(code(response)).isEqualTo("CONNECTION_ENDED");
        }
        assertThat(mapper.byNative(gateway, late).state()).isEqualTo("ENDED");
        assertThat(count("gateway_game_connections")).isZero();
    }

    @Test
    void finalIdentityMustEqualOriginalNativeFactAndNativePremiumMustMatchHint() throws Exception {
        MODE.set("FOUND");
        var attempt = attempt("W09Premium", "CLIENT", PREMIUM);
        var wrong = identity(attempt);
        wrong.put("uuid", UUID.randomUUID());
        var response =
                post(
                        "/login-attempts/" + attempt.get("attemptId").stringValue() + "/outcome",
                        Map.of("operationId", UUID.randomUUID(), "identity", wrong));
        assertThat(code(response)).isEqualTo("IDENTITY_EVIDENCE_MISMATCH");
        var actual = identity(attempt);
        outcome(attempt, actual);
        var command = registration(attempt, actual);
        ((Map<String, Object>) command.get("effective")).put("uuid", UUID.randomUUID());
        assertThat(code(post("/connections", command))).isEqualTo("IDENTITY_EVIDENCE_MISMATCH");
        assertThat(count("gateway_game_connections")).isZero();
    }

    @Test
    void crossGatewayOwnershipAndRevokedOrRotatedCredentialAreCheckedBeforeReplay()
            throws Exception {
        var attempt = attempt("W09Owner", "ABSENT", null);
        UUID second = UUID.randomUUID();
        var secondSecret = secrets.issue(second);
        gateways.insert(
                new GatewayMapper.Row(
                        second,
                        "Other",
                        "ACTIVE",
                        0,
                        1,
                        secondSecret.keyId(),
                        secondSecret.digest(),
                        clock.instant(),
                        clock.instant(),
                        null));
        var request = Map.of("operationId", UUID.randomUUID(), "identity", identity(attempt));
        var response =
                raw(
                        "/login-attempts/" + attempt.get("attemptId").stringValue() + "/outcome",
                        json.writeValueAsString(request),
                        request.get("operationId").toString(),
                        secondSecret.token());
        assertThat(response.statusCode()).isEqualTo(404);
        var replacement = secrets.issue(gateway);
        new TransactionTemplate(transactions)
                .execute(
                        status -> {
                            entry.exclusiveGate();
                            gateways.rotate(
                                    gateway,
                                    replacement.keyId(),
                                    replacement.digest(),
                                    clock.instant());
                            return null;
                        });
        assertThat(
                        post(
                                        "/login-attempts",
                                        hello(
                                                UUID.fromString(
                                                        attempt.get("operationId").stringValue()),
                                                UUID.fromString(
                                                        attempt.get("gatewayConnectionId")
                                                                .stringValue()),
                                                "W09Owner",
                                                "ABSENT",
                                                null))
                                .statusCode())
                .isEqualTo(401);
        credential = replacement.token();
        assertThat(outcome(attempt, identity(attempt)).get("nativeSequence").longValue()).isOne();
    }

    @Test
    void malformedProfileRedirectOversizeAndWrongNameNeverBecomeAbsence() throws Exception {
        for (String mode : List.of("DUPLICATE", "WRONG_NAME", "OVERSIZED", "REDIRECT")) {
            MODE.set(mode);
            var command = hello(UUID.randomUUID(), UUID.randomUUID(), "W09Profile", "ABSENT", null);
            var response = post("/login-attempts", command);
            assertThat(response.statusCode()).isEqualTo(503);
            assertThat(code(response)).isEqualTo("PROFILE_LOOKUP_UNAVAILABLE");
            post(
                    "/native-connections/" + command.get("gatewayConnectionId") + "/end",
                    nativeEnd(UUID.randomUUID(), "ROUTING_UNAVAILABLE"));
        }
        assertThat(count("gateway_game_connections")).isZero();
        assertThat(LEAK.get()).isFalse();
    }

    @Test
    void pendingLifetimeExpiresAndNativeHistoryNeverConfirmsIdentityOrOpensAWindow()
            throws Exception {
        var attempt = attempt("W09Expire", "ABSENT", null);
        var original = identity(attempt);
        outcome(attempt, original);
        var connection = register(attempt, original);
        clock.advance(Duration.ofSeconds(30));
        var state =
                data(
                        get(
                                "/connections/" + connection.get("connectionId").stringValue(),
                                credential));
        assertThat(state.get("state").stringValue()).isEqualTo("ENDED");
        assertThat(state.get("offlineSessionReady").booleanValue()).isFalse();
        assertThat(count("minecraft_retry_windows")).isZero();
        assertThat(count("minecraft_name_routes")).isZero();
        UUID failureHandle = UUID.randomUUID();
        var failure = nativeEnd(UUID.randomUUID(), "NATIVE_AUTHENTICATION_ENDED");
        failure.put("sequence", 1);
        failure.put("kind", "RESULT");
        failure.put("outcome", "SESSION_JOIN_NOT_CONFIRMED");
        assertThat(post("/native-connections/" + failureHandle + "/end", failure).statusCode())
                .isEqualTo(200);
        assertThat(mapper.byNative(gateway, failureHandle)).isNull();
        assertThat(count("minecraft_retry_windows")).isZero();
    }

    @Test
    void retryWindowWriteFailurePreservesNativeEndAndReplayCannotOpenTheWindow() throws Exception {
        MODE.set("FOUND");
        var control = attempt("W09RetryOk", "ABSENT", null);
        var subject = attempt("W09RetryFail", "ABSENT", null);
        assertThat(control.get("selectedMode").stringValue()).isEqualTo("PREMIUM");
        assertThat(subject.get("selectedMode").stringValue()).isEqualTo("PREMIUM");
        String controlHandle = control.get("gatewayConnectionId").stringValue();
        UUID handle = UUID.fromString(subject.get("gatewayConnectionId").stringValue());
        String path = "/native-connections/" + handle + "/end";
        assertThat(
                        post("/native-connections/" + controlHandle + "/end", notConfirmed())
                                .statusCode())
                .isEqualTo(200);
        assertThat(attempt("W09RetryOk", "ABSENT", null).get("decisionReason").stringValue())
                .isEqualTo("LEGACY_RETRY_WINDOW");

        jdbc.sql(
                        """
                        CREATE FUNCTION laslog.fixture_skip_retry_window() RETURNS trigger
                        LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$
                        """)
                .update();
        jdbc.sql(
                        """
                        CREATE TRIGGER fixture_skip_retry_window BEFORE INSERT ON laslog.minecraft_retry_windows
                        FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_retry_window()
                        """)
                .update();
        var request = notConfirmed();
        HttpResponse<String> accepted;
        try {
            accepted = post(path, request);
            assertThat(accepted.statusCode()).as(accepted.body()).isEqualTo(200);
            assertThat(data(accepted).get("state").stringValue()).isEqualTo("ENDED");
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_retry_window ON laslog.minecraft_retry_windows")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_retry_window()").update();
        }

        assertThat(
                        code(
                                post(
                                        "/login-attempts",
                                        hello(
                                                UUID.randomUUID(),
                                                handle,
                                                "W09RetryFail",
                                                "ABSENT",
                                                null))))
                .isEqualTo("CONNECTION_ENDED");
        var replay = post(path, request);
        assertThat(replay.statusCode()).isEqualTo(200);
        String replayRequestId = replay.headers().firstValue("X-Request-Id").orElseThrow();
        String firstRequestId = accepted.headers().firstValue("X-Request-Id").orElseThrow();
        assertThat(replay.body().replace(replayRequestId, firstRequestId))
                .isEqualTo(accepted.body());
        assertThat(attempt("W09RetryFail", "ABSENT", null).get("selectedMode").stringValue())
                .isEqualTo("PREMIUM");
    }

    private static Map<String, Object> notConfirmed() {
        var failure = nativeEnd(UUID.randomUUID(), "NATIVE_AUTHENTICATION_ENDED");
        failure.put("sequence", 1);
        failure.put("kind", "RESULT");
        failure.put("outcome", "SESSION_JOIN_NOT_CONFIRMED");
        return failure;
    }

    @Test
    void databaseEvidenceAndTerminalTombstonesAreImmutableAndNinetyDayPurgeRetainsFence()
            throws Exception {
        var attempt = attempt("W09Private", "ABSENT", null);
        var actual = identity(attempt);
        outcome(attempt, actual);
        var connection = register(attempt, actual);
        UUID handle = UUID.fromString(attempt.get("gatewayConnectionId").stringValue());
        assertThatThrownBy(
                        () ->
                                jdbc.sql(
                                                "UPDATE laslog.gateway_native_observations SET profile_uuid=:id")
                                        .param("id", UUID.randomUUID())
                                        .update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM laslog.gateway_login_attempts").update())
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        var command = nativeEnd(UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED");
        assertThat(post("/native-connections/" + handle + "/end", command).statusCode())
                .isEqualTo(200);
        clock.advance(Duration.ofDays(90).minusMillis(1));
        cleanup.maintain(100);
        assertThat(mapper.byNative(gateway, handle)).isNotNull();
        clock.advance(Duration.ofMillis(1));
        cleanup.maintain(100);
        assertThat(mapper.byNative(gateway, handle)).isNull();
        assertThat(mapper.connection(UUID.fromString(connection.get("connectionId").stringValue())))
                .isNull();
        assertThat(
                        new TransactionTemplate(transactions)
                                .execute(status -> mapper.lockNative(gateway, handle))
                                .endedAt())
                .isNotNull();
        assertThat(
                        post(
                                        "/login-attempts",
                                        hello(
                                                UUID.randomUUID(),
                                                handle,
                                                "W09Private",
                                                "ABSENT",
                                                null))
                                .statusCode())
                .isEqualTo(409);
        assertThat(
                        post(
                                        "/login-attempts",
                                        hello(
                                                UUID.fromString(
                                                        attempt.get("operationId").stringValue()),
                                                UUID.randomUUID(),
                                                "W09Private",
                                                "ABSENT",
                                                null))
                                .statusCode())
                .isEqualTo(409);
        assertThat(post("/native-connections/" + handle + "/end", command).statusCode())
                .isEqualTo(409); // expired receipt key remains a tombstone
    }

    @Test
    void concurrentRegistrationIsSingleAndAnEndRaceNeverLeavesARevivableConnection()
            throws Exception {
        var attempt = attempt("W09Register", "ABSENT", null);
        var original = identity(attempt);
        outcome(attempt, original);
        var command = registration(attempt, original);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<HttpResponse<String>> call =
                    () -> {
                        start.await();
                        return post("/connections", command);
                    };
            var a = pool.submit(call);
            var b = pool.submit(call);
            start.countDown();
            var one = a.get(5, TimeUnit.SECONDS);
            var two = b.get(5, TimeUnit.SECONDS);
            assertThat(one.statusCode()).isEqualTo(201);
            assertThat(data(one)).isEqualTo(data(two));
        }
        UUID handle = UUID.fromString(attempt.get("gatewayConnectionId").stringValue());
        assertThat(count("gateway_game_connections")).isOne();
        assertThat(
                        post(
                                        "/native-connections/" + handle + "/end",
                                        nativeEnd(UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED"))
                                .statusCode())
                .isEqualTo(200);
        assertThat(post("/connections", command).statusCode()).isEqualTo(409);
        var fresh = attempt("W09Register", "ABSENT", null);
        assertThat(fresh.get("gatewayConnectionId"))
                .isNotEqualTo(attempt.get("gatewayConnectionId"));
        var freshIdentity = identity(fresh);
        outcome(fresh, freshIdentity);
        var freshConnection = register(fresh, freshIdentity);
        assertThat(freshConnection.get("connectionId").stringValue())
                .isNotEqualTo(mapper.connectionByNative(gateway, handle).id().toString());
        assertThat(mapper.connectionByNative(gateway, handle).state()).isEqualTo("ENDED");
    }

    @Test
    void receiptReplayAfterPhysicalCloseIsHistoricalAndCannotMutateNativeSequenceOrMode()
            throws Exception {
        var attempt = attempt("W09History", "ABSENT", null);
        var original = identity(attempt);
        var command =
                new LinkedHashMap<String, Object>(
                        Map.of("operationId", UUID.randomUUID(), "identity", original));
        String path = "/login-attempts/" + attempt.get("attemptId").stringValue() + "/outcome";
        var first = post(path, command);
        assertThat(first.statusCode()).isEqualTo(200);
        UUID handle = UUID.fromString(attempt.get("gatewayConnectionId").stringValue());
        post(
                "/native-connections/" + handle + "/end",
                nativeEnd(UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED"));
        clock.advance(Duration.ofSeconds(11));
        assertThat(data(post(path, command))).isEqualTo(data(first));
        assertThat(mapper.byNative(gateway, handle).state()).isEqualTo("ENDED");
        assertThat(count("gateway_game_connections")).isZero();
        original.put("sequence", 2);
        assertThat(post(path, command).statusCode()).isEqualTo(400);
        assertThat(mapper.result(gateway, handle).sequence()).isOne();
        original.put("sequence", 1);
        original.put("uuid", UUID.randomUUID());
        assertThat(post(path, command).statusCode()).isEqualTo(409);
    }

    @Test
    void changedLegacyGenerationInvalidatesPendingIdentityButUuidHintRemainsBranchIsolated()
            throws Exception {
        MODE.set("FOUND");
        route("w09legacy", "PREMIUM", 1);
        var legacy = attempt("W09Legacy", "ABSENT", null);
        jdbc.sql(
                        "UPDATE laslog.minecraft_name_routes SET generation=2,selected_mode='OFFLINE' WHERE name_key='w09legacy'")
                .update();
        var response =
                post(
                        "/login-attempts/" + legacy.get("attemptId").stringValue() + "/outcome",
                        Map.of("operationId", UUID.randomUUID(), "identity", identity(legacy)));
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(code(response)).isEqualTo("STATE_CONFLICT");
        var hint = attempt("W09Legacy", "CLIENT", PREMIUM);
        jdbc.sql(
                        "UPDATE laslog.minecraft_name_routes SET generation=3,selected_mode='PREMIUM' WHERE name_key='w09legacy'")
                .update();
        var original = identity(hint);
        outcome(hint, original);
        assertThat(register(hint, original).get("confirmationRequirement").stringValue())
                .isEqualTo("BIND_IDENTITY");
    }

    @Test
    void actualFinalSqlWaitCrossingAttemptDeadlineRollsBackRoutingDecision() throws Exception {
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_login_wait() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN PERFORM pg_advisory_xact_lock(190038); RETURN NEW; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_login_wait AFTER UPDATE ON laslog.gateway_login_attempts FOR EACH ROW WHEN(NEW.state='DECIDED') EXECUTE FUNCTION laslog.fixture_login_wait()")
                .update();
        try (var connection = POSTGRES.createConnection("")) {
            connection.setAutoCommit(false);
            connection.createStatement().executeQuery("SELECT pg_advisory_xact_lock(190038)");
            try (var pool = Executors.newSingleThreadExecutor()) {
                var pending =
                        pool.submit(
                                () ->
                                        post(
                                                "/login-attempts",
                                                hello(
                                                        UUID.randomUUID(),
                                                        UUID.randomUUID(),
                                                        "W09Deadline",
                                                        "ABSENT",
                                                        null)));
                try {
                    waitFor("%UPDATE laslog.gateway_login_attempts SET state='DECIDED'%");
                    clock.advance(Duration.ofSeconds(10));
                } finally {
                    connection.commit();
                }
                var response = pending.get(5, TimeUnit.SECONDS);
                assertThat(response.statusCode()).isEqualTo(409);
                assertThat(code(response)).isEqualTo("ATTEMPT_EXPIRED");
            }
        } finally {
            jdbc.sql("DROP TRIGGER fixture_login_wait ON laslog.gateway_login_attempts").update();
            jdbc.sql("DROP FUNCTION laslog.fixture_login_wait()").update();
        }
        assertThat(
                        jdbc.sql("SELECT selected_mode IS NULL FROM laslog.gateway_login_attempts")
                                .query(Boolean.class)
                                .single())
                .isTrue();
    }

    @Test
    void silentlySkippedNativeEndCannotReturnAnAcknowledgementOrAllowLateCreate() throws Exception {
        var attempt = attempt("W09EndFault", "ABSENT", null);
        UUID handle = UUID.fromString(attempt.get("gatewayConnectionId").stringValue());
        jdbc.sql(
                        "CREATE FUNCTION laslog.fixture_skip_native_end() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NULL; END $$")
                .update();
        jdbc.sql(
                        "CREATE TRIGGER fixture_skip_native_end BEFORE UPDATE ON laslog.gateway_native_connections FOR EACH ROW EXECUTE FUNCTION laslog.fixture_skip_native_end()")
                .update();
        var request = nativeEnd(UUID.randomUUID(), "NATIVE_CHANNEL_CLOSED");
        try {
            assertThat(post("/native-connections/" + handle + "/end", request).statusCode())
                    .isEqualTo(503);
        } finally {
            jdbc.sql("DROP TRIGGER fixture_skip_native_end ON laslog.gateway_native_connections")
                    .update();
            jdbc.sql("DROP FUNCTION laslog.fixture_skip_native_end()").update();
        }
        assertThat(count("gateway_login_receipts")).isZero();
        assertThat(post("/native-connections/" + handle + "/end", request).statusCode())
                .isEqualTo(200);
        assertThat(
                        post(
                                        "/login-attempts",
                                        hello(
                                                UUID.randomUUID(),
                                                handle,
                                                "W09EndFault",
                                                "ABSENT",
                                                null))
                                .statusCode())
                .isEqualTo(409);
    }

    @Test
    void profileTimeoutAndConnectionCapacityRemainUnavailableRatherThanGrantingOfflineFallback()
            throws Exception {
        MODE.set("HOLD");
        var response =
                post(
                        "/login-attempts",
                        hello(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                "W09Timeout",
                                "CLIENT",
                                PREMIUM));
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(code(response)).isEqualTo("PROFILE_LOOKUP_UNAVAILABLE");
        release.countDown();
        MODE.set("ABSENT");
        attempt("W09CapacityA", "ABSENT", null);
        attempt("W09CapacityB", "ABSENT", null);
        assertThat(
                        post(
                                        "/login-attempts",
                                        hello(
                                                UUID.randomUUID(),
                                                UUID.randomUUID(),
                                                "W09CapacityC",
                                                "ABSENT",
                                                null))
                                .statusCode())
                .isEqualTo(503);
    }

    @Test
    void expirationCannotClaimANativeEndCommittedWhileTheWorkerWaited() throws Exception {
        var attempt = attempt("W09EndRace", "ABSENT", null);
        var handle = UUID.fromString(attempt.get("gatewayConnectionId").stringValue());
        clock.advance(Duration.ofSeconds(10));
        var tx = new TransactionTemplate(transactions);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var cleanupResult =
                    tx.execute(
                            status -> {
                                entry.shareGate();
                                mapper.lockNative(gateway, handle);
                                var pending = worker.submit(() -> cleanup.maintain(100));
                                waitFor(
                                        "%FROM laslog.gateway_native_connections WHERE gateway_id=%FOR UPDATE%");
                                mapper.endNative(
                                        gateway, handle, "NATIVE_CHANNEL_CLOSED", clock.instant());
                                mapper.endAttempts(gateway, handle);
                                return pending;
                            });
            assertThat(cleanupResult.get(5, TimeUnit.SECONDS)).isZero();
        }
        var terminal = tx.execute(status -> mapper.lockNative(gateway, handle));
        assertThat(terminal.reason()).isEqualTo("NATIVE_CHANNEL_CLOSED");
        assertThat(mapper.byNative(gateway, handle).state()).isEqualTo("ENDED");
    }

    @Test
    void historicalClockDoesNotBlockFreshAttemptsOrReviveTerminalHandles() throws Exception {
        Instant high = clock.instant().plusSeconds(60);
        jdbc.sql("UPDATE laslog.gateway_login_clock SET high_water_at=:high")
                .param("high", high.atOffset(ZoneOffset.UTC))
                .update();
        var command = hello(UUID.randomUUID(), UUID.randomUUID(), "W09Clock", "ABSENT", null);
        assertThat(post("/login-attempts", command).statusCode()).isEqualTo(201);
        clock.advance(Duration.ofSeconds(10));
        assertThat(code(post("/login-attempts", command))).isEqualTo("ATTEMPT_EXPIRED");
        assertThat(cleanup.maintain(100)).isOne();
        clock.advance(Duration.ofSeconds(-1));
        assertThat(code(post("/login-attempts", command))).isEqualTo("CONNECTION_ENDED");
        var fresh = attempt("W09ClockFresh", "ABSENT", null);
        assertThat(Instant.parse(fresh.get("issuedAt").stringValue())).isEqualTo(clock.instant());
        assertThat(
                        jdbc.sql("SELECT high_water_at FROM laslog.gateway_login_clock")
                                .query(Instant.class)
                                .single())
                .isEqualTo(high);
    }

    @Test
    void actualV37UpgradePreservesGatewayCredentialAndAddsNoGameIdentityOrRouteSeed()
            throws Exception {
        String database = "login_upgrade_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = POSTGRES.createConnection("")) {
            connection.createStatement().execute("CREATE DATABASE " + database);
        }
        String url =
                "jdbc:postgresql://"
                        + POSTGRES.getHost()
                        + ":"
                        + POSTGRES.getMappedPort(5432)
                        + "/"
                        + database;
        try {
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("37")
                    .load()
                    .migrate();
            var fixture =
                    JdbcClient.create(
                            new org.springframework.jdbc.datasource.DriverManagerDataSource(
                                    url, POSTGRES.getUsername(), POSTGRES.getPassword()));
            UUID id = UUID.randomUUID();
            fixture.sql(
                            "INSERT INTO laslog.gateway_service_principals VALUES(:id,'Preserved','ACTIVE',0,1,'fixture',repeat('a',64),now(),now(),NULL)")
                    .param("id", id)
                    .update();
            org.flywaydb.core.Flyway.configure()
                    .dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword())
                    .target("38")
                    .load()
                    .migrate();
            assertThat(
                            fixture.sql(
                                            "SELECT credential_digest FROM laslog.gateway_service_principals WHERE gateway_id=:id")
                                    .param("id", id)
                                    .query(String.class)
                                    .single())
                    .isEqualTo("a".repeat(64));
            for (String table :
                    List.of(
                            "gateway_native_connections",
                            "gateway_login_attempts",
                            "gateway_native_observations",
                            "gateway_game_connections",
                            "minecraft_name_routes",
                            "minecraft_retry_windows"))
                assertThat(
                                fixture.sql("SELECT count(*) FROM laslog." + table)
                                        .query(Long.class)
                                        .single())
                        .isZero();
            assertThat(
                            fixture.sql(
                                            "SELECT count(*) FROM laslog.business_text_catalogue() WHERE relation_name='gateway_login_receipts'")
                                    .query(Long.class)
                                    .single())
                    .isOne();
        } finally {
            try (var connection = POSTGRES.createConnection("")) {
                connection.createStatement().execute("DROP DATABASE " + database + " WITH (FORCE)");
            }
        }
    }

    private void waitFor(String query) {
        org.awaitility.Awaitility.await()
                .atMost(Duration.ofSeconds(5))
                .until(
                        () ->
                                jdbc.sql(
                                                "SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE :query)")
                                        .param("query", query)
                                        .query(Boolean.class)
                                        .single());
    }

    private JsonNode attempt(String name, String source, UUID declared) throws Exception {
        var response =
                post(
                        "/login-attempts",
                        hello(UUID.randomUUID(), UUID.randomUUID(), name, source, declared));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return data(response);
    }

    private JsonNode outcome(JsonNode attempt, Map<String, Object> identity) throws Exception {
        var response =
                post(
                        "/login-attempts/" + attempt.get("attemptId").stringValue() + "/outcome",
                        Map.of("operationId", UUID.randomUUID(), "identity", identity));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response);
    }

    private JsonNode register(JsonNode attempt, Map<String, Object> identity) throws Exception {
        var response = post("/connections", registration(attempt, identity));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return data(response);
    }

    private Map<String, Object> registration(JsonNode attempt, Map<String, Object> identity) {
        return new LinkedHashMap<>(
                Map.of(
                        "operationId",
                        UUID.randomUUID(),
                        "attemptId",
                        attempt.get("attemptId").stringValue(),
                        "original",
                        identity,
                        "effective",
                        new LinkedHashMap<>(
                                Map.of(
                                        "uuid",
                                        identity.get("uuid"),
                                        "exactName",
                                        identity.get("exactName"),
                                        "mode",
                                        identity.get("mode")))));
    }

    private Map<String, Object> identity(JsonNode attempt) {
        String name = attempt.get("exactName").stringValue(),
                mode = attempt.get("selectedMode").stringValue();
        return new LinkedHashMap<>(
                Map.of(
                        "nativeHandle",
                        attempt.get("gatewayConnectionId").stringValue(),
                        "sequence",
                        1,
                        "mode",
                        mode,
                        "uuid",
                        mode.equals("PREMIUM") ? PREMIUM : GatewayLoginService.offline(name),
                        "exactName",
                        name));
    }

    static Map<String, Object> hello(
            UUID operation, UUID handle, String name, String source, UUID declared) {
        var hello = new LinkedHashMap<String, Object>();
        hello.put("exactName", name);
        hello.put("clientProtocol", source.equals("CLIENT") ? 764 : 758);
        hello.put("effectiveProtocol", source.equals("CLIENT") ? 764 : 758);
        hello.put("uuidSource", source);
        hello.put("declaredUuid", declared);
        return Map.of("operationId", operation, "gatewayConnectionId", handle, "hello", hello);
    }

    static Map<String, Object> nativeEnd(UUID operation, String reason) {
        var body = new LinkedHashMap<String, Object>();
        body.put("operationId", operation);
        body.put("reason", reason);
        body.put("sequence", null);
        body.put("kind", null);
        body.put("outcome", null);
        body.put("closeCause", null);
        return body;
    }

    HttpResponse<String> post(String path, Map<String, Object> body) throws Exception {
        return raw(
                path,
                json.writeValueAsString(body),
                body.get("operationId").toString(),
                credential);
    }

    HttpResponse<String> raw(String path, String body, String key, String token) throws Exception {
        return http.send(
                HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + port + "/api/v1/gateway" + path))
                        .timeout(Duration.ofSeconds(6))
                        .header("Authorization", "Bearer " + token)
                        .header("Content-Type", "application/json")
                        .header("Idempotency-Key", key)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> get(String path, String token) throws Exception {
        return http.send(
                HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + port + "/api/v1/gateway" + path))
                        .timeout(Duration.ofSeconds(6))
                        .header("Authorization", "Bearer " + token)
                        .header("X-Operation-Id", UUID.randomUUID().toString())
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode data(HttpResponse<String> response) {
        return json.readTree(response.body()).get("data");
    }

    private String code(HttpResponse<String> response) {
        return json.readTree(response.body()).get("error").get("code").stringValue();
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM laslog." + table).query(Long.class).single();
    }

    private void route(String name, String mode, long generation) {
        jdbc.sql("INSERT INTO laslog.minecraft_name_routes VALUES(:name,:mode,:generation)")
                .param("name", name)
                .param("mode", mode)
                .param("generation", generation)
                .update();
    }

    private void window(String name) {
        jdbc.sql("INSERT INTO laslog.minecraft_retry_windows VALUES(:name,:id,:time,:until)")
                .param("name", name)
                .param("id", UUID.randomUUID())
                .param("time", clock.instant().atOffset(ZoneOffset.UTC))
                .param("until", clock.instant().plusSeconds(300).atOffset(ZoneOffset.UTC))
                .update();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TimeFixture {
        @Bean
        MutableClock time() {
            return new MutableClock();
        }

        @Bean
        @org.springframework.context.annotation.Primary
        org.las.log.time.TimeAuthority testTimeAuthority(MutableClock clock) {
            return new org.las.log.time.TimeAuthority(
                    clock, () -> Duration.between(Instant.EPOCH, clock.instant()).toNanos());
        }
    }

    static final class MutableClock extends Clock {
        static Instant seed = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        volatile Instant time;

        MutableClock() {
            synchronized (MutableClock.class) {
                time = seed = seed.plusMillis(1);
            }
        }

        void advance(Duration value) {
            time = time.plus(value);
            synchronized (MutableClock.class) {
                if (time.isAfter(seed)) seed = time;
            }
        }

        @Override
        public Instant instant() {
            return time;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
