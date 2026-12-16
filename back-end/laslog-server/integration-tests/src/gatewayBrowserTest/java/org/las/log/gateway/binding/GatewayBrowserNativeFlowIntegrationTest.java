package org.las.log.gateway.binding;

import static org.assertj.core.api.Assertions.*;

import jakarta.servlet.http.*;
import java.net.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.*;
import org.las.log.LasLogApplication;
import org.las.log.gateway.*;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.*;
import org.springframework.web.bind.annotation.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.json.JsonMapper;

/**
 * Isolated explicit task. Actual HTTP/BFF/custody/PG/static UI/native; fixture SSO authentication
 * only.
 */
@SpringBootTest(
        classes = {
            LasLogApplication.class,
            GatewayBrowserNativeFlowIntegrationTest.Fixture.class,
            IndependentBrowserFixture.Configuration.class
        },
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:/browser-native.properties")
@Testcontainers
class GatewayBrowserNativeFlowIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    static final String KEY = UUID.randomUUID().toString();
    static final UUID ONE = UUID.randomUUID(), TWO = UUID.randomUUID(), LEDGER = UUID.randomUUID();
    static final Instant CHANGED = Instant.now();
    static final int EDGE = freePort();
    static final String ORIGIN = "https://127.0.0.1:" + EDGE;
    static final com.sun.net.httpserver.HttpServer PROFILES = profiles();

    static int freePort() {
        try {
            for (; ; ) {
                try (var socket =
                        new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
                    int port = socket.getLocalPort();
                    if (!Set.of(
                                    9000, 8090, 3443, 54329, 54330, 25565, 25566, 25567, 13000,
                                    18090, 18091)
                            .contains(port)) return port;
                }
            }
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    static com.sun.net.httpserver.HttpServer profiles() {
        try {
            var server =
                    com.sun.net.httpserver.HttpServer.create(
                            new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext(
                    "/profiles/",
                    exchange -> {
                        exchange.sendResponseHeaders(404, -1);
                        exchange.close();
                    });
            server.start();
            return server;
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry p) throws Exception {
        if (stockFlow()) {
            Path root =
                    Files.createTempDirectory(
                            Files.createDirectories(Path.of("build")).toAbsolutePath(),
                            "stock-content-");
            UUID storage = UUID.randomUUID();
            p.add("laslog.work.storage.root", root::toString);
            p.add("laslog.work.storage.id", storage::toString);
        }
        if (System.getProperty("laslog.expiry.mode") != null) {
            for (String owner : List.of("entitlement", "visitor")) {
                p.add("laslog.access-expiry." + owner + ".interval", () -> "PT0.1S");
                p.add("laslog.access-expiry." + owner + ".batch", () -> 1);
            }
        }
        if (!PG.isRunning()) PG.start();
        String base = "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/";
        try (var c = PG.createConnection("")) {
            c.createStatement().execute("CREATE DATABASE independent_suppression");
            c.createStatement()
                    .execute(
                            "CREATE ROLE suppression_client LOGIN PASSWORD 'isolated-runtime-only'");
        }
        String schema =
                Files.readString(Path.of("../../tools/deletion-ledger/schema.sql"))
                        .replace(":'ledger_id'", "'" + LEDGER + "'")
                        .replace(":\"ledger_role\"", "\"suppression_client\"");
        try (var c =
                java.sql.DriverManager.getConnection(
                        base + "independent_suppression", PG.getUsername(), PG.getPassword())) {
            c.createStatement().execute(schema);
        }
        p.add("laslog.server-deletion.enabled", () -> true);
        p.add("laslog.server-deletion.ledger.id", LEDGER::toString);
        p.add("laslog.server-deletion.ledger.url", () -> base + "independent_suppression");
        p.add("laslog.server-deletion.ledger.username", () -> "suppression_client");
        p.add("laslog.server-deletion.ledger.password", () -> "isolated-runtime-only");
        p.add("laslog.server-deletion.ledger.timeout-seconds", () -> 2);
        p.add("laslog.sso.public-origin", () -> ORIGIN);
        p.add(
                "laslog.gateway.login.profile-base-uri",
                () -> "http://127.0.0.1:" + PROFILES.getAddress().getPort() + "/profiles/");
    }

    @AfterAll
    static void stop() {
        PROFILES.stop(0);
    }

    @LocalServerPort int port;
    @Autowired GatewayCredentials credentials;
    @Autowired GatewayMapper gateways;
    @Autowired JdbcClient jdbc;
    @Autowired org.las.log.server.infrastructure.ServerMapper servers;

    static boolean stockFlow() {
        return System.getProperty("laslog.stock.pluginRoot") != null;
    }

    @Test
    void liveLinkBrowserConfirmationAndGatewayAdmissionRemainConnectionBound() throws Exception {
        boolean stock = stockFlow();
        String java25 =
                Objects.requireNonNull(
                        System.getProperty(
                                stock ? "laslog.stock.javaHome" : "laslog.native.javaHome"),
                        "Supply the isolated proxy JDK 25");
        String node =
                Objects.requireNonNull(
                        System.getProperty("laslog.browser.node"), "Supply -PlaslogBrowserNode");
        Path plugin =
                Path.of(
                                System.getProperty(
                                        stock
                                                ? "laslog.stock.pluginRoot"
                                                : "laslog.native.pluginRoot"))
                        .toAbsolutePath();
        Path folder =
                Files.createDirectories(
                                Path.of(
                                        "build",
                                        (stock ? "gateway-stock-" : "gateway-browser-native-")
                                                + UUID.randomUUID()))
                        .toAbsolutePath();
        Path pfx = folder.resolve("edge.p12");
        var keytool =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", "keytool.exe")
                                        .toString(),
                                "-genkeypair",
                                "-alias",
                                "fixture",
                                "-keyalg",
                                "RSA",
                                "-keysize",
                                "2048",
                                "-validity",
                                "2",
                                "-dname",
                                "CN=127.0.0.1",
                                "-ext",
                                "SAN=IP:127.0.0.1",
                                "-storetype",
                                "PKCS12",
                                "-keystore",
                                pfx.toString(),
                                "-storepass",
                                "fixture-only")
                        .redirectErrorStream(true)
                        .redirectOutput(folder.resolve("keytool.log").toFile())
                        .start();
        assertThat(keytool.waitFor(30, TimeUnit.SECONDS)).isTrue();
        assertThat(keytool.exitValue()).isZero();
        UUID gateway = UUID.randomUUID();
        var secret = credentials.issue(gateway);
        Instant now = Instant.now();
        gateways.insert(
                new GatewayMapper.Row(
                        gateway,
                        "Browser/native fixture",
                        "ACTIVE",
                        0,
                        1,
                        secret.keyId(),
                        secret.digest(),
                        now,
                        now,
                        null));
        UUID target = UUID.randomUUID();
        servers.insert(
                new org.las.log.server.infrastructure.ServerMapper.Row(
                        target,
                        "Isolated admission target",
                        null,
                        "ACTIVE",
                        "PAUSED",
                        0,
                        null,
                        0,
                        now,
                        now));
        gateways.addScope(gateway, target);
        if (stock) {
            verifyStock(plugin, folder, pfx, java25, node, gateway, secret.token(), target, now);
            return;
        }
        boolean offline = System.getProperty("laslog.offline.mode") != null,
                configured = System.getProperty("laslog.configured.mode") != null,
                expiry = System.getProperty("laslog.expiry.mode") != null,
                recovery = System.getProperty("laslog.recovery.mode") != null,
                transfer =
                        offline
                                || configured
                                || expiry
                                || System.getProperty("laslog.transfer.mode") != null;
        String mode =
                System.getProperty(
                        offline
                                ? "laslog.offline.mode"
                                : configured
                                        ? "laslog.configured.mode"
                                        : expiry
                                                ? "laslog.expiry.mode"
                                                : recovery
                                                        ? "laslog.recovery.mode"
                                                        : transfer
                                                                ? "laslog.transfer.mode"
                                                                : "laslog.browser.mode",
                        "all");
        var builder =
                new ProcessBuilder(
                                "python",
                                recovery
                                        ? "tools/w09-login/run_closure_recovery.py"
                                        : transfer
                                                ? "tools/w09-login/run_real_transfer.py"
                                                : "tools/w09-login/run_real_confirmation.py",
                                "--java-home",
                                java25,
                                "--node",
                                node,
                                "--mode",
                                mode)
                        .directory(plugin.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(folder.resolve("runner.log").toFile());
        if (expiry) builder.command().addAll(List.of("--matrix", "expiry"));
        if (configured) builder.command().addAll(List.of("--matrix", "configured"));
        if (offline) builder.command().addAll(List.of("--matrix", "offline"));
        var env = builder.environment();
        env.put("LASLOG_W09_BACKEND_URI", "http://127.0.0.1:" + port + "/api/v1/gateway/");
        env.put("LASLOG_W09_GATEWAY_CREDENTIAL", secret.token());
        env.put("LASLOG_W09_CONFIRMATION_ORIGIN", ORIGIN);
        env.put("LASLOG_W09_FIXTURE_KEY", KEY);
        env.put("LASLOG_W09_EDGE_PFX", pfx.toString());
        env.put("LASLOG_W09_TARGET_ID", target.toString());
        Process process = builder.start();
        if (!process.waitFor(360, TimeUnit.SECONDS)) {
            new ProcessBuilder("taskkill", "/PID", Long.toString(process.pid()), "/T", "/F")
                    .start()
                    .waitFor(10, TimeUnit.SECONDS);
            throw new AssertionError("Browser/native deadline; see " + folder);
        }
        String output = Files.readString(folder.resolve("runner.log"));
        assertThat(process.exitValue())
                .as("Browser/native evidence %s\n%s", folder, output)
                .isZero();
        String prefix =
                recovery
                        ? "W09_RECOVERY_RESULT "
                        : transfer ? "W09_TRANSFER_RESULT " : "W09_CONFIRMATION_RESULT ";
        String report =
                output.lines()
                        .filter(line -> line.startsWith(prefix))
                        .reduce((a, b) -> b)
                        .orElseThrow()
                        .substring(prefix.length());
        var evidence = JsonMapper.builder().build().readTree(Files.readString(Path.of(report)));
        assertThat(evidence.get("passed").booleanValue()).isTrue();
        assertThat(evidence.get("results").size())
                .isEqualTo(
                        mode.equals("all")
                                ? (offline
                                        ? 2
                                        : configured
                                                ? 7
                                                : expiry ? 6 : recovery ? 4 : transfer ? 18 : 6)
                                : 1);
        if (recovery) {
            for (var result : evidence.get("results")) {
                UUID old = UUID.fromString(result.get("handles").get(0).stringValue());
                long closed =
                        jdbc.sql(
                                        "SELECT count(*) FROM laslog.gateway_physical_closures WHERE gateway_id=:g AND native_handle=:h")
                                .param("g", gateway)
                                .param("h", old)
                                .query(Long.class)
                                .single();
                assertThat(closed)
                        .isEqualTo(
                                result.get("mode").stringValue().equals("uncaptured-close")
                                        ? 0
                                        : 1);
            }
            System.out.println("W09_CLOSURE_RECOVERY_EVIDENCE " + report);
            return;
        }
        if (transfer)
            assertThat(evidence.get("supportedProductionCommitReady").booleanValue()).isFalse();
        for (var result : evidence.get("results"))
            for (var item : result.get("handles")) {
                UUID handle = UUID.fromString(item.stringValue());
                assertThat(
                                jdbc.sql(
                                                "SELECT ended_at IS NOT NULL FROM laslog.gateway_native_connections WHERE gateway_id=:g AND native_handle=:h")
                                        .param("g", gateway)
                                        .param("h", handle)
                                        .query(Boolean.class)
                                        .single())
                        .isTrue();
                assertThat(
                                jdbc.sql(
                                                "SELECT count(*) FROM laslog.gateway_game_connections WHERE gateway_id=:g AND native_handle=:h AND state<>'ENDED'")
                                        .param("g", gateway)
                                        .param("h", handle)
                                        .query(Long.class)
                                        .single())
                        .isZero();
                if (transfer) {
                    String scenario = result.get("mode").stringValue();
                    String decision =
                            Set.of("denied", "revoked-before-request").contains(scenario)
                                    ? "DENY"
                                    : "ALLOW";
                    long decisions =
                            jdbc.sql(
                                            "SELECT count(*) FROM laslog.gateway_admission_decisions d JOIN laslog.gateway_game_connections c USING(connection_id) WHERE c.gateway_id=:g AND c.native_handle=:h AND d.decision=:decision")
                                    .param("g", gateway)
                                    .param("h", handle)
                                    .param("decision", decision)
                                    .query(Long.class)
                                    .single();
                    if (offline) assertThat(decisions).isBetween(1L, 2L);
                    else assertThat(decisions).isEqualTo(1L);
                    if (expiry) {
                        assertThat(
                                        jdbc.sql(
                                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE gateway_id=:g AND native_handle=:h AND state='PENDING'")
                                                .param("g", gateway)
                                                .param("h", handle)
                                                .query(Long.class)
                                                .single())
                                .isZero();
                        assertThat(
                                        jdbc.sql(
                                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE gateway_id=:g AND native_handle=:h AND action='FENCE_TARGET' AND outcome IN('PHYSICAL_CLOSED','NATIVE_CLOSED')")
                                                .param("g", gateway)
                                                .param("h", handle)
                                                .query(Long.class)
                                                .single())
                                .isPositive();
                    }
                    if (Set.of("revoked-after-allow", "revoked-active", "lost-execution-ack")
                            .contains(scenario)) {
                        if (configured) {
                            assertThat(
                                            result.get("checks")
                                                    .get(
                                                            "activeGameplayPhysicallyClosedBeforeExecutionAck")
                                                    .booleanValue())
                                    .isTrue();
                        } else {
                            assertThat(
                                            evidence.get(
                                                            "remoteRevocationEnforcedBeforeNativeCommit")
                                                    .booleanValue())
                                    .isTrue();
                        }
                        // Later modes deliberately regrant independent sources for the same human.
                        // Assert the exact source that caused this command,not today's whole union.
                        assertThat(
                                        jdbc.sql(
                                                        "SELECT count(*) FROM laslog.gateway_execution_commands x JOIN laslog.whitelist_entitlements e ON x.source_type='ENTITLEMENT' AND x.source_id=e.entitlement_id WHERE x.gateway_id=:g AND x.native_handle=:h AND e.state='ACTIVE'")
                                                .param("g", gateway)
                                                .param("h", handle)
                                                .query(Long.class)
                                                .single())
                                .isZero();
                        assertThat(
                                        jdbc.sql(
                                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE gateway_id=:g AND native_handle=:h AND state='PENDING'")
                                                .param("g", gateway)
                                                .param("h", handle)
                                                .query(Long.class)
                                                .single())
                                .isZero();
                        assertThat(
                                        jdbc.sql(
                                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE gateway_id=:g AND native_handle=:h AND action='FENCE_TARGET' AND state='APPLIED'")
                                                .param("g", gateway)
                                                .param("h", handle)
                                                .query(Long.class)
                                                .single())
                                .isOne();
                    }
                    if (Set.of(
                                    "ban-active",
                                    "archive-active",
                                    "demote-active",
                                    "suspend-active",
                                    "scope-active",
                                    "link-active",
                                    "sso-active",
                                    "visitor-active")
                            .contains(scenario)) {
                        assertThat(
                                        jdbc.sql(
                                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE gateway_id=:g AND native_handle=:h AND state='PENDING'")
                                                .param("g", gateway)
                                                .param("h", handle)
                                                .query(Long.class)
                                                .single())
                                .isZero();
                        assertThat(
                                        jdbc.sql(
                                                        "SELECT count(*) FROM laslog.gateway_execution_commands WHERE gateway_id=:g AND native_handle=:h AND outcome IN('NATIVE_CLOSED','PHYSICAL_CLOSED')")
                                                .param("g", gateway)
                                                .param("h", handle)
                                                .query(Long.class)
                                                .single())
                                .isGreaterThan(0);
                    }
                }
            }
        if (!transfer)
            assertThat(
                            jdbc.sql("SELECT count(*) FROM laslog.whitelist_entitlements")
                                    .query(Long.class)
                                    .single())
                    .isZero();
        System.out.println(
                (expiry
                                ? "W09_NATURAL_EXPIRY_EVIDENCE "
                                : transfer
                                        ? "W09_TRANSFER_NATIVE_EVIDENCE "
                                        : "W09_BROWSER_NATIVE_EVIDENCE ")
                        + report);
    }

    private void verifyStock(
            Path plugin,
            Path folder,
            Path pfx,
            String java25,
            String node,
            UUID gateway,
            String secret,
            UUID targetA,
            Instant now)
            throws Exception {
        UUID targetB = UUID.randomUUID();
        servers.insert(
                new org.las.log.server.infrastructure.ServerMapper.Row(
                        targetB,
                        "Isolated admission target B",
                        null,
                        "ACTIVE",
                        "PAUSED",
                        0,
                        null,
                        0,
                        now,
                        now));
        gateways.addScope(gateway, targetB);
        var builder =
                new ProcessBuilder(
                                "python",
                                "-B",
                                "-u",
                                "tools/stock-flow/run_flow.py",
                                "--java-home",
                                java25,
                                "--node",
                                node,
                                "--out",
                                folder.toString(),
                                "--plugin-sha256",
                                System.getProperty("laslog.stock.pluginSha256"))
                        .directory(plugin.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(folder.resolve("runner.log").toFile());
        var env = builder.environment();
        env.put("LASLOG_W09_BACKEND_URI", "http://127.0.0.1:" + port + "/api/v1/gateway/");
        env.put("LASLOG_W09_GATEWAY_CREDENTIAL", secret);
        env.put("LASLOG_W09_CONFIRMATION_ORIGIN", ORIGIN);
        env.put("LASLOG_W09_FIXTURE_KEY", KEY);
        env.put("LASLOG_W09_EDGE_PFX", pfx.toString());
        env.put("LASLOG_W09_TARGET_ID", targetA.toString());
        env.put("LASLOG_STOCK_TARGET_B", targetB.toString());
        env.put(
                "LASLOG_W09_BROWSER_WORKER",
                Path.of("../../tools/gateway/browser-native-worker.mjs")
                        .toAbsolutePath()
                        .normalize()
                        .toString());
        Process process = builder.start();
        if (!process.waitFor(450, TimeUnit.SECONDS)) {
            new ProcessBuilder("taskkill", "/PID", Long.toString(process.pid()), "/T", "/F")
                    .start()
                    .waitFor(10, TimeUnit.SECONDS);
            throw new AssertionError("Stock flow deadline; evidence: " + folder);
        }
        assertThat(process.exitValue())
                .as(
                        "Stock flow evidence %s%n%s",
                        folder, Files.readString(folder.resolve("runner.log")))
                .isZero();
        Path report = folder.resolve("stock-flow-result.json");
        assertThat(
                        JsonMapper.builder()
                                .build()
                                .readTree(Files.readString(report))
                                .get("passed")
                                .booleanValue())
                .isTrue();
        System.out.println("STOCK_FLOW_EVIDENCE " + report);
    }

    static final class FixtureClock extends Clock {
        final AtomicLong seconds = new AtomicLong();

        public Instant instant() {
            return Instant.now().plusSeconds(seconds.get());
        }

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    static final class QueryState {
        final java.util.Set<UUID> denied = java.util.concurrent.ConcurrentHashMap.newKeySet();
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Import(FixtureEndpoints.class)
    static class Fixture {
        @Bean(name = "gatewayLoginClock")
        FixtureClock time() {
            return new FixtureClock();
        }

        @Bean
        SsoAccessProperties queryPolicy() {
            return new SsoAccessProperties(
                    true,
                    "https://auth.example",
                    URI.create("https://auth.example"),
                    "fixture-query",
                    "fixture-secret",
                    Duration.ofSeconds(2));
        }

        @Bean
        QueryState queryState() {
            return new QueryState();
        }

        @Bean
        SsoAccessObservationService access(
                JdbcSsoAccessObservationRepository repository, QueryState state) {
            var version = new AtomicLong();
            return new SsoAccessObservationService(
                    subject ->
                            new SsoAccessState(
                                    "browser-native",
                                    state.denied.contains(subject)
                                            ? SsoAccessState.Decision.DENIED
                                            : SsoAccessState.Decision.ALLOWED,
                                    state.denied.contains(subject)
                                            ? SsoAccessState.Reason.ACCOUNT_FROZEN
                                            : SsoAccessState.Reason.ACTIVE,
                                    version.incrementAndGet(),
                                    CHANGED),
                    repository,
                    "https://auth.example",
                    new org.las.log.time.TimeAuthority(Clock.systemUTC(), System::nanoTime),
                    null);
        }

        @Bean
        @Order(-200)
        SecurityFilterChain fixtureChain(HttpSecurity http) throws Exception {
            return http.securityMatcher("/__fixture/**")
                    .csrf(csrf -> csrf.disable())
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                    .build();
        }
    }

    /**
     * Never in a runtime source set/JAR. Creates explicit fixture identity, not an OIDC acceptance
     * claim.
     */
    @RestController
    static final class FixtureEndpoints {
        record ExpiryPlan(
                UUID connection,
                UUID target,
                List<UUID> entitlements,
                List<UUID> assignments,
                Instant firstDeadline,
                Instant lastDeadline) {}

        final Map<UUID, ExpiryPlan> expiryPlans = new java.util.concurrent.ConcurrentHashMap<>();
        @Autowired CustodyAuthorizedClientRepository clients;
        @Autowired IndependentBrowserFixture browser;
        @Autowired EntryMapper entry;
        @Autowired JdbcClient jdbc;
        @Autowired FixtureClock clock;
        @Autowired org.las.log.server.infrastructure.WhitelistReviewMapper entitlements;
        @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
        @Autowired QueryState queryState;
        @Autowired SsoAccessObservationService access;
        @Autowired org.las.log.identity.session.PasswordEvidenceCustody passwords;

        @PostMapping("/__fixture/recent-password")
        Map<String, Object> recent(
                HttpServletRequest request,
                org.springframework.security.core.Authentication authentication) {
            check(request);
            browser.requireManagedRequest(request, authentication);
            var handle = clients.currentLogin(authentication, request);
            var user = (OidcUser) ((OAuth2AuthenticationToken) authentication).getPrincipal();
            var attempt = passwords.begin(handle, "/me/security");
            String state = UUID.randomUUID().toString();
            passwords.bind(handle, attempt.id(), state);
            passwords.complete(
                    handle,
                    attempt.id(),
                    state,
                    "https://auth.example",
                    UUID.fromString(user.getSubject()),
                    user.getClaimAsString("sid"),
                    Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
            return Map.of("fixturePassword", true);
        }

        @Autowired org.las.log.gateway.infrastructure.GatewayEndpointMapper endpoints;
        @Autowired GatewayMapper gateways;

        @PostMapping("/__fixture/unbind-endpoint/{target}/{name}")
        Map<String, Object> unbindEndpoint(
                @PathVariable UUID target, @PathVariable String name, HttpServletRequest request) {
            check(request);
            if (System.getProperty("laslog.configured.mode") == null
                    && System.getProperty("laslog.offline.mode") == null)
                throw new IllegalStateException("Configured fixture required");
            return new org.springframework.transaction.support.TransactionTemplate(transactions)
                    .execute(
                            status -> {
                                if (!entry.exclusiveGate())
                                    throw new IllegalStateException("Fixture gate unavailable");
                                var owner =
                                        gateways.list().stream()
                                                .filter(row -> row.state().equals("ACTIVE"))
                                                .findFirst()
                                                .orElseThrow();
                                gateways.lock(owner.id());
                                var row = endpoints.get(owner.id(), name);
                                Instant time =
                                        Instant.now()
                                                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
                                if (endpoints.update(
                                                        new org.las.log.gateway.infrastructure
                                                                .GatewayEndpointMapper.Endpoint(
                                                                row.id(),
                                                                row.gateway(),
                                                                name,
                                                                row.address(),
                                                                row.port(),
                                                                true,
                                                                row.revision() + 1,
                                                                null,
                                                                time))
                                                != 1
                                        || endpoints.advance(owner.id(), time) != 1)
                                    throw new IllegalStateException("Fixture unbind write failed");
                                return Map.of("fixtureUnbinding", true);
                            });
        }

        @PostMapping("/__fixture/bind-endpoint/{target}/{name}")
        Map<String, Object> bindEndpoint(
                @PathVariable UUID target, @PathVariable String name, HttpServletRequest request) {
            check(request);
            if (!stockFlow()
                    && System.getProperty("laslog.configured.mode") == null
                    && System.getProperty("laslog.offline.mode") == null)
                throw new IllegalStateException("Configured fixture required");
            return new org.springframework.transaction.support.TransactionTemplate(transactions)
                    .execute(
                            status -> {
                                if (!entry.exclusiveGate())
                                    throw new IllegalStateException("Fixture gate unavailable");
                                var owner =
                                        gateways.list().stream()
                                                .filter(row -> row.state().equals("ACTIVE"))
                                                .findFirst()
                                                .orElseThrow();
                                gateways.lock(owner.id());
                                var row = endpoints.get(owner.id(), name);
                                if (row == null || !row.present())
                                    throw new IllegalStateException(
                                            "Actual discovered endpoint required");
                                Instant time =
                                        Instant.now()
                                                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
                                if (endpoints.update(
                                                        new org.las.log.gateway.infrastructure
                                                                .GatewayEndpointMapper.Endpoint(
                                                                row.id(),
                                                                row.gateway(),
                                                                name,
                                                                row.address(),
                                                                row.port(),
                                                                true,
                                                                row.revision() + 1,
                                                                target,
                                                                time))
                                                != 1
                                        || endpoints.advance(owner.id(), time) != 1)
                                    throw new IllegalStateException("Fixture binding write failed");
                                return Map.of("fixtureBinding", true);
                            });
        }

        @PostMapping("/__fixture/expiry/{connection}/{target}/{mode}")
        ExpiryPlan armExpiry(
                @PathVariable UUID connection,
                @PathVariable UUID target,
                @PathVariable String mode,
                HttpServletRequest request) {
            check(request);
            if (System.getProperty("laslog.expiry.mode") == null
                    || !Set.of(
                                    "entitlement-expiry",
                                    "entitlement-overlap",
                                    "visitor-expiry",
                                    "visitor-overlap",
                                    "expiry-outage",
                                    "expiry-batch")
                            .contains(mode))
                throw new IllegalArgumentException("Explicit natural expiry fixture required");
            var plan =
                    new org.springframework.transaction.support.TransactionTemplate(transactions)
                            .execute(
                                    status -> {
                                        if (!entry.exclusiveGate())
                                            throw new IllegalStateException("Expiry fixture gate");
                                        var principal =
                                                entry.findPrincipal("https://auth.example", ONE);
                                        jdbc.sql(
                                                        "UPDATE laslog.platform_authority_gate SET initialized=true WHERE singleton")
                                                .update();
                                        if (jdbc.sql(
                                                                "SELECT count(*) FROM laslog.gateway_game_connections WHERE connection_id=:id AND principal_id=:p AND state='IDENTITY_CONFIRMED'")
                                                        .param("id", connection)
                                                        .param("p", principal.id())
                                                        .query(Long.class)
                                                        .single()
                                                != 1)
                                            throw new IllegalStateException(
                                                    "Expiry requires current confirmed connection");
                                        // The real native transfer already has a 10s budget. A 4s
                                        // source could expire
                                        // during cold Paper arrival,testing an in-flight reduction
                                        // instead of online expiry.
                                        Instant
                                                now =
                                                        Instant.now()
                                                                .truncatedTo(
                                                                        java.time.temporal
                                                                                .ChronoUnit.MICROS),
                                                first = now.plusSeconds(12),
                                                last =
                                                        mode.endsWith("overlap")
                                                                ? now.plusSeconds(15)
                                                                : first;
                                        boolean visitor = mode.startsWith("visitor");
                                        jdbc.sql(
                                                        "UPDATE laslog.platform_profiles SET member=:member,revision=revision+1 WHERE principal_id=:p")
                                                .param("member", !visitor)
                                                .param("p", principal.id())
                                                .update();
                                        jdbc.sql(
                                                        "UPDATE laslog.visitor_access_assignments SET state='REVOKED',revision=revision+1,ended_at=:now WHERE principal_id=:p AND scope_id=:s AND capability='server.access.qualify' AND state='ACTIVE'")
                                                .param("now", now.atOffset(ZoneOffset.UTC))
                                                .param("p", principal.id())
                                                .param("s", target)
                                                .update();
                                        var grants = new ArrayList<UUID>();
                                        var qualifications = new ArrayList<UUID>();
                                        if (visitor) {
                                            for (int i = 0;
                                                    i < (mode.endsWith("overlap") ? 2 : 1);
                                                    i++) {
                                                UUID id = UUID.randomUUID();
                                                jdbc.sql(
                                                                "INSERT INTO laslog.visitor_access_assignments VALUES(:id,:p,'server.access.qualify','SERVER',:s,:now,:until,'ACTIVE',0,NULL)")
                                                        .param("id", id)
                                                        .param("p", principal.id())
                                                        .param("s", target)
                                                        .param("now", now.atOffset(ZoneOffset.UTC))
                                                        .param(
                                                                "until",
                                                                (i == 0 ? first : last)
                                                                        .atOffset(ZoneOffset.UTC))
                                                        .update();
                                                qualifications.add(id);
                                            }
                                        }
                                        int count =
                                                mode.equals("expiry-batch")
                                                        ? 6
                                                        : !visitor && mode.endsWith("overlap")
                                                                ? 2
                                                                : 1;
                                        for (int i = 0; i < count; i++) {
                                            UUID id = org.las.log.api.BusinessIds.at(now);
                                            entitlements.insertEntitlement(
                                                    new org.las.log.server.infrastructure
                                                            .WhitelistReviewMapper.Entitlement(
                                                            id,
                                                            principal.id(),
                                                            target,
                                                            null,
                                                            "DIRECT_GRANT",
                                                            visitor ? "VISITOR" : "MEMBER",
                                                            now,
                                                            visitor ? null : i == 0 ? first : last,
                                                            "ACTIVE",
                                                            0,
                                                            null));
                                            jdbc.sql(
                                                            "INSERT INTO laslog.whitelist_direct_grants VALUES(:id,:p,:s,:p,'natural expiry fixture',true,:now)")
                                                    .param("id", id)
                                                    .param("p", principal.id())
                                                    .param("s", target)
                                                    .param("now", now.atOffset(ZoneOffset.UTC))
                                                    .update();
                                            grants.add(id);
                                        }
                                        return new ExpiryPlan(
                                                connection,
                                                target,
                                                List.copyOf(grants),
                                                List.copyOf(qualifications),
                                                first,
                                                last);
                                    });
            expiryPlans.put(connection, plan);
            return plan;
        }

        @GetMapping("/__fixture/expiry-state/{connection}")
        Map<String, Object> expiryState(@PathVariable UUID connection, HttpServletRequest request) {
            check(request);
            var plan = expiryPlans.get(connection);
            if (plan == null) throw new IllegalStateException("Expiry plan absent");
            var states =
                    plan.entitlements().stream()
                            .map(id -> entitlements.entitlement(id).state())
                            .toList();
            var assignments =
                    plan.assignments().stream()
                            .map(
                                    id ->
                                            jdbc.sql(
                                                            "SELECT state FROM laslog.visitor_access_assignments WHERE assignment_id=:id")
                                                    .param("id", id)
                                                    .query(String.class)
                                                    .single())
                            .toList();
            var result = new LinkedHashMap<String, Object>();
            result.put("entitlementStates", states);
            result.put("assignmentStates", assignments);
            result.put("firstDeadline", plan.firstDeadline());
            result.put("lastDeadline", plan.lastDeadline());
            result.put("observedAt", Instant.now());
            result.put(
                    "pending",
                    jdbc.sql(
                                    "SELECT count(*) FROM laslog.gateway_execution_commands WHERE connection_id=:id AND state='PENDING'")
                            .param("id", connection)
                            .query(Long.class)
                            .single());
            result.put(
                    "commands",
                    jdbc.sql(
                                    "SELECT count(*) FROM laslog.gateway_execution_commands WHERE connection_id=:id")
                            .param("id", connection)
                            .query(Long.class)
                            .single());
            result.put(
                    "physicalClosed",
                    jdbc.sql(
                                    "SELECT EXISTS(SELECT 1 FROM laslog.gateway_game_connections c JOIN laslog.gateway_physical_closures p USING(gateway_id,native_handle) WHERE c.connection_id=:id)")
                            .param("id", connection)
                            .query(Boolean.class)
                            .single());
            return result;
        }

        private void check(HttpServletRequest request) {
            if (!KEY.equals(request.getHeader("X-Fixture-Key"))
                    || !"127.0.0.1".equals(request.getRemoteAddr()))
                throw new IllegalStateException("Fixture authorization required");
        }

        @PostMapping("/__fixture/login/{owner}")
        Map<String, Object> login(
                @PathVariable String owner,
                HttpServletRequest request,
                HttpServletResponse response)
                throws Exception {
            check(request);
            if (!Set.of("one", "two").contains(owner))
                throw new IllegalArgumentException("Unknown fixture owner");
            UUID subject = owner.equals("one") ? ONE : TWO;
            Instant now = Instant.now();
            browser.login(request, response, subject, "Fixture " + owner);
            if (entry.findPrincipal("https://auth.example", subject) == null) {
                UUID id = UUID.randomUUID();
                entry.ensurePrincipal(
                        new EntryMapper.Principal(id, "https://auth.example", subject, false));
                entry.insertProfile(id, now, true);
            }
            response.setHeader("Cache-Control", "no-store");
            return Map.of("fixtureIdentity", true);
        }

        @PostMapping("/__fixture/advance")
        Map<String, Object> advance(HttpServletRequest request) {
            check(request);
            clock.seconds.addAndGet(300);
            return Map.of("advanced", true);
        }

        @GetMapping("/__fixture/closure-state/{handle}")
        Map<String, Object> closureState(@PathVariable UUID handle, HttpServletRequest request) {
            check(request);
            return jdbc.sql(
                            "SELECT c.state,EXISTS(SELECT 1 FROM laslog.gateway_physical_closures p WHERE p.gateway_id=c.gateway_id AND p.native_handle=c.native_handle) AS closed,(SELECT count(*) FROM laslog.gateway_execution_commands x WHERE x.connection_id=c.connection_id AND x.state='PENDING') AS pending FROM laslog.gateway_game_connections c WHERE c.native_handle=:handle")
                    .param("handle", handle)
                    .query(
                            (r, index) ->
                                    Map.<String, Object>of(
                                            "state",
                                            r.getString("state"),
                                            "closed",
                                            r.getBoolean("closed"),
                                            "pending",
                                            r.getLong("pending")))
                    .single();
        }

        @PostMapping({
            "/__fixture/target/{target}/{action}",
            "/__fixture/target/{target}/{action}/{owner}"
        })
        Map<String, Object> entitlement(
                @PathVariable UUID target,
                @PathVariable String action,
                @PathVariable(required = false) String owner,
                HttpServletRequest request) {
            check(request);
            if (!Set.of(
                            "grant", "revoke", "reset", "visitor", "ban", "archive", "demote",
                            "suspend", "scope", "link", "sso")
                    .contains(action)) throw new IllegalArgumentException("Unknown fixture action");
            if (action.equals("sso")) {
                queryState.denied.add(ONE);
                access.refresh(ONE);
                return Map.of("fixtureAction", action);
            }
            if (action.equals("reset")) {
                queryState.denied.remove(ONE);
                access.refresh(ONE);
            }
            return new org.springframework.transaction.support.TransactionTemplate(transactions)
                    .execute(
                            status -> {
                                if (!entry.exclusiveGate())
                                    throw new IllegalStateException("Fixture gate unavailable");
                                if (owner != null && !Set.of("one", "two").contains(owner))
                                    throw new IllegalArgumentException("Unknown fixture owner");
                                var principal =
                                        entry.findPrincipal(
                                                "https://auth.example",
                                                "two".equals(owner) ? TWO : ONE);
                                if (principal == null)
                                    throw new IllegalStateException("Fixture owner absent");
                                Instant time =
                                        clock.instant()
                                                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
                                if (action.equals("reset")) {
                                    jdbc.sql(
                                                    "UPDATE laslog.platform_profiles SET member=true,suspended=false,revision=revision+1 WHERE principal_id=:p")
                                            .param("p", principal.id())
                                            .update();
                                    jdbc.sql(
                                                    "UPDATE laslog.managed_servers SET state='ACTIVE',revision=revision+1 WHERE server_id=:s AND state<>'ACTIVE'")
                                            .param("s", target)
                                            .update();
                                    jdbc.sql(
                                                    "INSERT INTO laslog.gateway_server_scopes SELECT gateway_id,:s FROM laslog.gateway_service_principals WHERE state='ACTIVE' ON CONFLICT DO NOTHING")
                                            .param("s", target)
                                            .update();
                                    var moderator =
                                            entry.findPrincipal("https://auth.example", TWO);
                                    jdbc.sql(
                                                    "UPDATE laslog.server_bans SET state='LIFTED',revision=revision+1,ended_at=:time,ending_actor_id=:actor,ending_reason='fixture reset' WHERE principal_id=:p AND server_id=:s AND state='ACTIVE'")
                                            .param("time", time.atOffset(ZoneOffset.UTC))
                                            .param("actor", moderator.id())
                                            .param("p", principal.id())
                                            .param("s", target)
                                            .update();
                                } else if (action.equals("visitor")) {
                                    jdbc.sql(
                                                    "UPDATE laslog.platform_profiles SET member=false,revision=revision+1 WHERE principal_id=:p")
                                            .param("p", principal.id())
                                            .update();
                                    jdbc.sql(
                                                    "INSERT INTO laslog.visitor_access_assignments VALUES(:id,:p,'server.access.qualify','SERVER',:s,:time,NULL,'ACTIVE',0,NULL)")
                                            .param("id", UUID.randomUUID())
                                            .param("p", principal.id())
                                            .param("s", target)
                                            .param("time", time.atOffset(ZoneOffset.UTC))
                                            .update();
                                } else if (action.equals("ban")) {
                                    var moderator =
                                            entry.findPrincipal("https://auth.example", TWO);
                                    jdbc.sql(
                                                    "INSERT INTO laslog.server_bans VALUES(:id,:p,:s,:actor,'fixture ban',:time,NULL,'ACTIVE',0,NULL,NULL,NULL,'CHANNEL_UNAVAILABLE')")
                                            .param("id", UUID.randomUUID())
                                            .param("p", principal.id())
                                            .param("s", target)
                                            .param("actor", moderator.id())
                                            .param("time", time.atOffset(ZoneOffset.UTC))
                                            .update();
                                } else if (action.equals("archive"))
                                    jdbc.sql(
                                                    "UPDATE laslog.managed_servers SET state='ARCHIVED',revision=revision+1 WHERE server_id=:s")
                                            .param("s", target)
                                            .update();
                                else if (action.equals("demote"))
                                    jdbc.sql(
                                                    "UPDATE laslog.platform_profiles SET member=false,revision=revision+1 WHERE principal_id=:p")
                                            .param("p", principal.id())
                                            .update();
                                else if (action.equals("suspend"))
                                    jdbc.sql(
                                                    "UPDATE laslog.platform_profiles SET suspended=true,revision=revision+1 WHERE principal_id=:p")
                                            .param("p", principal.id())
                                            .update();
                                else if (action.equals("scope"))
                                    jdbc.sql(
                                                    "DELETE FROM laslog.gateway_server_scopes WHERE server_id=:s")
                                            .param("s", target)
                                            .update();
                                else if (action.equals("link"))
                                    jdbc.sql(
                                                    "UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=:time WHERE principal_id=:p AND state='ACTIVE'")
                                            .param("time", time.atOffset(ZoneOffset.UTC))
                                            .param("p", principal.id())
                                            .update();
                                else if (action.equals("grant")) {
                                    if (entitlements
                                            .storedActive(principal.id(), target)
                                            .isEmpty()) {
                                        UUID id = org.las.log.api.BusinessIds.at(time);
                                        entitlements.insertEntitlement(
                                                new org.las.log.server.infrastructure
                                                        .WhitelistReviewMapper.Entitlement(
                                                        id,
                                                        principal.id(),
                                                        target,
                                                        null,
                                                        "DIRECT_GRANT",
                                                        entry.profile(principal.id()).member()
                                                                ? "MEMBER"
                                                                : "VISITOR",
                                                        time,
                                                        null,
                                                        "ACTIVE",
                                                        0,
                                                        null));
                                        jdbc.sql(
                                                        "INSERT INTO laslog.whitelist_direct_grants VALUES(:id,:p,:s,:p,'isolated transfer fixture',true,:time)")
                                                .param("id", id)
                                                .param("p", principal.id())
                                                .param("s", target)
                                                .param("time", time.atOffset(ZoneOffset.UTC))
                                                .update();
                                    }
                                } else
                                    jdbc.sql(
                                                    "UPDATE laslog.whitelist_entitlements SET state='EXPIRED',revision=revision+1,ended_at=:time WHERE principal_id=:p AND server_id=:s AND state='ACTIVE'")
                                            .param("time", time.atOffset(ZoneOffset.UTC))
                                            .param("p", principal.id())
                                            .param("s", target)
                                            .update();
                                entitlements.advanceGate();
                                return Map.<String, Object>of("fixtureAction", action);
                            });
        }

        @PostMapping("/__fixture/visitor-end/{target}")
        Map<String, Object> visitorEnd(@PathVariable UUID target, HttpServletRequest request) {
            check(request);
            return new org.springframework.transaction.support.TransactionTemplate(transactions)
                    .execute(
                            status -> {
                                entry.exclusiveGate();
                                var principal = entry.findPrincipal("https://auth.example", ONE);
                                jdbc.sql(
                                                "UPDATE laslog.visitor_access_assignments SET state='REVOKED',revision=revision+1,ended_at=clock_timestamp() WHERE principal_id=:p AND scope_id=:s AND capability='server.access.qualify' AND state='ACTIVE'")
                                        .param("p", principal.id())
                                        .param("s", target)
                                        .update();
                                return Map.of("fixtureAction", "visitor-end");
                            });
        }

        @GetMapping("/__fixture/stock-state/{challenge}")
        Map<String, Object> stockState(@PathVariable UUID challenge, HttpServletRequest request) {
            check(request);
            if (!stockFlow()) throw new IllegalStateException("Stock fixture required");
            return jdbc.sql(
                            """
                SELECT c.connection_id,c.state,c.mode,
                  EXISTS(SELECT 1 FROM laslog.gateway_physical_closures p WHERE p.gateway_id=c.gateway_id AND p.native_handle=c.native_handle) AS closed
                FROM laslog.gateway_game_connections c JOIN laslog.minecraft_binding_challenges h USING(connection_id)
                WHERE h.challenge_id=:id
                """)
                    .param("id", challenge)
                    .query(
                            (row, index) -> {
                                UUID id = row.getObject("connection_id", UUID.class);
                                var decisions =
                                        jdbc.sql(
                                                        """
                        SELECT server_id,decision,COALESCE(reason_code,'') AS reason
                        FROM laslog.gateway_admission_decisions WHERE connection_id=:id ORDER BY transfer_sequence
                        """)
                                                .param("id", id)
                                                .query(
                                                        (item, i) ->
                                                                Map.of(
                                                                        "target",
                                                                        item.getString("server_id"),
                                                                        "decision",
                                                                        item.getString("decision"),
                                                                        "reason",
                                                                        item.getString("reason")))
                                                .list();
                                return Map.<String, Object>of(
                                        "connection",
                                        id,
                                        "state",
                                        row.getString("state"),
                                        "mode",
                                        row.getString("mode"),
                                        "closed",
                                        row.getBoolean("closed"),
                                        "decisions",
                                        decisions);
                            })
                    .single();
        }

        @GetMapping("/__fixture/state/{id}")
        Map<String, Object> state(@PathVariable UUID id, HttpServletRequest request) {
            check(request);
            return jdbc.sql(
                            "SELECT c.state,c.confirmation_requirement AS requirement,c.confirmed_at IS NOT NULL AS confirmed,(SELECT count(*) FROM laslog.minecraft_binding_challenges h WHERE h.connection_id=c.connection_id) AS challenges FROM laslog.gateway_game_connections c WHERE c.connection_id=:id")
                    .param("id", id)
                    .query(
                            (row, index) ->
                                    Map.<String, Object>of(
                                            "state",
                                            row.getString("state"),
                                            "requirement",
                                            row.getString("requirement"),
                                            "confirmed",
                                            row.getBoolean("confirmed"),
                                            "challenges",
                                            row.getLong("challenges")))
                    .single();
        }
    }
}
