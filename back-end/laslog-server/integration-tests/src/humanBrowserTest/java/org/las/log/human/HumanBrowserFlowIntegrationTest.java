package org.las.log.human;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.sql.DriverManager;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.las.log.LasLogApplication;
import org.las.log.api.BusinessIds;
import org.las.log.gateway.*;
import org.las.log.gateway.admission.infrastructure.GatewayAdmissionMapper;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.infrastructure.GatewayEndpointMapper;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.GatewayLoginService;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;
import org.las.sso.client.IndependentBrowserFixture;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Explicit test-only actual HTTP/custody/PG/static browser. No OIDC or native acceptance claim. */
@SpringBootTest(
        classes = {
            LasLogApplication.class,
            HumanBrowserFlowIntegrationTest.Fixture.class,
            IndependentBrowserFixture.Configuration.class
        },
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:/human-browser.properties")
@Testcontainers
class HumanBrowserFlowIntegrationTest {
    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:18.4-alpine");

    static final String ISSUER = "https://auth.example";
    static final UUID SUBJECT_A = UUID.randomUUID(),
            SUBJECT_B = UUID.randomUUID(),
            SUBJECT_RECOVERY = UUID.randomUUID();
    static final UUID PRINCIPAL_A = UUID.randomUUID(),
            PRINCIPAL_B = UUID.randomUUID(),
            PRINCIPAL_RECOVERY = UUID.randomUUID();
    static final UUID PROJECT = UUID.randomUUID(),
            OTHER_PROJECT = UUID.randomUUID(),
            INTERVENTION_PROJECT = UUID.randomUUID();
    static final UUID GATEWAY = UUID.randomUUID(),
            SERVER = UUID.randomUUID(),
            LEDGER = UUID.randomUUID();
    static final UUID OTHER_SERVER = UUID.randomUUID(),
            OWN_CONNECTION = UUID.randomUUID(),
            OTHER_CONNECTION = UUID.randomUUID(),
            SCOPE_CONNECTION = UUID.randomUUID(),
            CLOSED_CONNECTION = UUID.randomUUID();
    static final UUID OFFLINE_IDENTITY = GatewayLoginService.offline("HumanRelease"),
            OTHER_OFFLINE_IDENTITY = GatewayLoginService.offline("HumanForeign");
    static final String FIXTURE_KEY = randomKey();
    static final int EDGE_PORT = communityMode() ? 18214 : freePort();
    static final String ORIGIN = "https://127.0.0.1:" + EDGE_PORT;

    static String randomKey() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static int freePort() {
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        } catch (IOException failure) {
            throw new IllegalStateException("Human fixture port unavailable");
        }
    }

    private static boolean communityMode() {
        return "COMMUNITY".equals(System.getProperty("laslog.human.mode"));
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry properties) throws Exception {
        if (communityMode()) {
            var storageRoot = Files.createTempDirectory(
                    Files.createDirectories(Path.of("build")).toAbsolutePath(), "community-content-");
            var storageId = UUID.randomUUID();
            properties.add("laslog.work.storage.root", storageRoot::toString);
            properties.add("laslog.work.storage.id", storageId::toString);
        }
        if (!PG.isRunning()) PG.start();
        try (var connection =
                DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword())) {
            connection.createStatement().execute("CREATE DATABASE independent_suppression");
            connection
                    .createStatement()
                    .execute(
                            "CREATE ROLE suppression_client LOGIN PASSWORD 'isolated-runtime-only'");
        }
        String base = "jdbc:postgresql://" + PG.getHost() + ":" + PG.getMappedPort(5432) + "/";
        String schema =
                Files.readString(Path.of("../../tools/deletion-ledger/schema.sql"))
                        .replace(":'ledger_id'", "'" + LEDGER + "'")
                        .replace(":\"ledger_role\"", "\"suppression_client\"");
        try (var connection =
                DriverManager.getConnection(
                        base + "independent_suppression", PG.getUsername(), PG.getPassword())) {
            connection.createStatement().execute(schema);
        }
        properties.add("laslog.server-deletion.enabled", () -> true);
        properties.add("laslog.server-deletion.ledger.id", LEDGER::toString);
        properties.add("laslog.server-deletion.ledger.url", () -> base + "independent_suppression");
        properties.add("laslog.server-deletion.ledger.username", () -> "suppression_client");
        properties.add("laslog.server-deletion.ledger.password", () -> "isolated-runtime-only");
        properties.add("laslog.server-deletion.ledger.timeout-seconds", () -> 2);
        properties.add("laslog.sso.public-origin", () -> ORIGIN);
        properties.add("laslog.gateway.login.profile-base-uri", () -> "https://profile.invalid/");
        if (Set.of(
                        "T22_OPERATIONS",
                        "T21_SCHEDULER_AUTH",
                        "T21_SAME_STATE_CONTROL",
                        "T21_SAME_FACTS_ACCEPTANCE",
                        "T21_DIFFERENT_STATE_AFTERFIX")
                .contains(System.getProperty("laslog.human.mode", "T01")))
            properties.add("laslog.sso.reconciliation.enabled", () -> true);
        if (controlMode()) properties.add("laslog.human.same-state-control", () -> true);
    }

    private static boolean controlMode() {
        return Set.of(
                        "T21_SAME_STATE_CONTROL",
                        "T21_SAME_FACTS_ACCEPTANCE",
                        "T21_DIFFERENT_STATE_AFTERFIX")
                .contains(System.getProperty("laslog.human.mode", "T01"));
    }

    private static final AtomicLong CONTROL_STATE_VERSION = new AtomicLong(1);
    @LocalServerPort int port;
    @Autowired FixtureEndpoints fixture;
    final JsonMapper json = JsonMapper.builder().build();

    @Test
    void actualHumanGatewayUiUsesSecureCookiesCurrentAuthorityAndDurablePending() throws Exception {
        String mode = System.getProperty("laslog.human.mode", "T01");
        assertThat(
                        Set.of(
                                "T09_REMAINING",
                                "T09",
                                "COMMUNITY",
                                "T01",
                                "T16",
                                "T02_T14",
                                "T17_OFFLINE",
                                "T22_OPERATIONS",
                                "T21_SCHEDULER_AUTH",
                                "T21_SAME_STATE_CONTROL",
                                "T21_SAME_FACTS_ACCEPTANCE",
                                "T21_DIFFERENT_STATE_AFTERFIX",
                                "ALL"))
                .contains(mode);
        String node =
                Objects.requireNonNull(
                        System.getProperty("laslog.human.node"), "Supply laslogBrowserNode");
        Path root =
                Path.of(
                                Objects.requireNonNull(
                                        System.getProperty("laslog.human.projectRoot"),
                                        "Supply human project root"))
                        .toAbsolutePath();
        var workerScript =
                root.resolve(
                        communityMode()
                                ? "tools/human-browser/community-worker.mjs"
                                : "tools/human-browser/worker.mjs");
        assertThat(workerScript).as("Worker for human-browser mode %s", mode).isRegularFile();
        assertThat(
                        root.resolve("front-end/.output/public")
                                .resolve(
                                        communityMode()
                                                ? "polls/index.html"
                                                : "admin/gateways/index.html"))
                .isRegularFile();
        fixture.seed();
        Path output =
                Files.createDirectories(Path.of("build", "human-browser-" + UUID.randomUUID()))
                        .toAbsolutePath();
        Path pfx = output.resolve("edge.p12");
        String password = randomKey();
        Path java = Path.of(System.getProperty("java.home"), "bin");
        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win");
        var certificateBuilder =
                new ProcessBuilder(
                                java.resolve(windows ? "keytool.exe" : "keytool").toString(),
                                "-genkeypair",
                                "-alias",
                                "human-fixture",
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
                                "-storepass:env",
                                "LASLOG_HUMAN_CERT_PASSWORD")
                        .redirectErrorStream(true)
                        .redirectOutput(output.resolve("certificate.log").toFile());
        certificateBuilder.environment().put("LASLOG_HUMAN_CERT_PASSWORD", password);
        var certificate = certificateBuilder.start();
        try {
            assertThat(certificate.waitFor(30, TimeUnit.SECONDS)).isTrue();
            assertThat(certificate.exitValue()).isZero();
        } catch (Throwable failure) {
            if (certificate.isAlive()) stopTree(certificate);
            Files.deleteIfExists(pfx);
            throw failure;
        }
        var builder =
                new ProcessBuilder(node, workerScript.toString())
                        .directory(root.toFile())
                        .redirectError(output.resolve("worker-stderr.log").toFile());
        var environment = builder.environment();
        environment
                .keySet()
                .removeIf(
                        key ->
                                key.toUpperCase(Locale.ROOT).startsWith("LASLOG_")
                                        || key.equalsIgnoreCase("NODE_OPTIONS"));
        environment.put("LASLOG_HUMAN_BACKEND_ORIGIN", "http://127.0.0.1:" + port);
        environment.put("LASLOG_HUMAN_PUBLIC_ORIGIN", ORIGIN);
        environment.put(
                "LASLOG_HUMAN_STATIC_ROOT", root.resolve("front-end/.output/public").toString());
        environment.put("LASLOG_HUMAN_EDGE_PFX", pfx.toString());
        environment.put("LASLOG_HUMAN_EDGE_PASSPHRASE", password);
        environment.put("LASLOG_HUMAN_FIXTURE_KEY", FIXTURE_KEY);
        environment.put("LASLOG_HUMAN_OUTPUT", output.toString());
        Process worker;
        try {
            worker = builder.start();
        } catch (IOException failure) {
            Files.deleteIfExists(pfx);
            throw new IOException("Human-browser worker could not start");
        }
        var lines = new LinkedBlockingQueue<String>();
        Thread reader =
                Thread.ofPlatform()
                        .daemon()
                        .name("human-browser-control-reader")
                        .start(
                                () -> {
                                    try (var input =
                                            new BufferedReader(
                                                    new InputStreamReader(
                                                            worker.getInputStream(),
                                                            StandardCharsets.UTF_8))) {
                                        for (String line; (line = input.readLine()) != null; )
                                            lines.offer(line);
                                    } catch (IOException ignored) {
                                        lines.offer("{\"event\":\"READER_ENDED\"}");
                                    }
                                });
        var control =
                new BufferedWriter(
                        new OutputStreamWriter(worker.getOutputStream(), StandardCharsets.UTF_8));
        try {
            assertThat(message(lines, 45).path("event").stringValue()).isEqualTo("READY");
            control.write("{\"command\":\"RUN\",\"mode\":\"" + mode + "\"}\n");
            control.flush();
            JsonNode result = message(lines, 240);
            assertThat(result.path("event").stringValue()).isEqualTo("RESULT");
            assertThat(result.path("passed").booleanValue())
                    .as("Actual human-browser mode must pass; inspect safe report")
                    .isTrue();
            Path report = Path.of(result.path("report").stringValue()).toAbsolutePath();
            assertThat(report.startsWith(output)).isTrue();
            var evidence = json.readTree(Files.readString(report));
            assertThat(evidence.path("passed").booleanValue()).isTrue();
            if (mode.equals("T01") || mode.equals("ALL"))
                assertThat(evidence.path("scenarios").path("T01").path("status").stringValue())
                        .isEqualTo("PASSED");
            if (communityMode())
                assertThat(evidence.path("scenarios").path("COMMUNITY").path("status").stringValue())
                        .isEqualTo("PASSED");
            assertThat(evidence.path("checks").isArray()).isTrue();
            for (var check : evidence.path("checks")) {
                assertThat(check.path("name").isString()).isTrue();
                assertThat(check.path("passed").isBoolean()).isTrue();
                assertThat(check.path("passed").booleanValue()).isTrue();
            }
            assertThat(evidence.path("realSsoAcceptance").booleanValue()).isFalse();
            assertThat(Files.readString(report))
                    .doesNotContain(
                            FIXTURE_KEY,
                            "fixture-access-",
                            "fixture-only-id",
                            "\"Authorization\"",
                            "\"Cookie\"");
            control.write("{\"command\":\"STOP\"}\n");
            control.flush();
            assertThat(message(lines, 30).path("event").stringValue()).isEqualTo("STOPPED");
            assertThat(worker.waitFor(20, TimeUnit.SECONDS)).isTrue();
            assertThat(worker.exitValue()).isZero();
            System.out.println("HUMAN_BROWSER_EVIDENCE " + report);
        } finally {
            if (worker.isAlive()) {
                try {
                    control.write("{\"command\":\"STOP\"}\n");
                    control.flush();
                    worker.waitFor(10, TimeUnit.SECONDS);
                } catch (IOException ignored) {
                }
                if (worker.isAlive()) stopTree(worker);
            }
            control.close();
            reader.join(5000);
            Files.deleteIfExists(pfx);
        }
    }

    private JsonNode message(BlockingQueue<String> lines, int seconds) throws Exception {
        String value = lines.poll(seconds, TimeUnit.SECONDS);
        if (value == null)
            throw new AssertionError(
                    "Human-browser control deadline; inspect isolated safe report");
        try {
            return json.readTree(value);
        } catch (RuntimeException failure) {
            throw new AssertionError("Invalid human-browser control message");
        }
    }

    private static void stopTree(Process process) throws Exception {
        var descendants = process.descendants().toList();
        for (int i = descendants.size() - 1; i >= 0; i--) descendants.get(i).destroy();
        process.destroy();
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            for (var child : descendants) if (child.isAlive()) child.destroyForcibly();
            process.destroyForcibly();
            process.waitFor(10, TimeUnit.SECONDS);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Import(FixtureEndpoints.class)
    static class Fixture {
        @Bean
        SsoAccessProperties humanQueryPolicy() {
            return new SsoAccessProperties(
                    true,
                    ISSUER,
                    URI.create(ISSUER),
                    "human-fixture",
                    "fixture-secret",
                    Duration.ofSeconds(2));
        }

        @Bean
        SsoServiceAccessClient humanAccessClient(TimeAuthority time) {
            AtomicLong version = new AtomicLong();
            var stable =
                    new SsoAccessState(
                            "human-browser",
                            SsoAccessState.Decision.ALLOWED,
                            SsoAccessState.Reason.ACTIVE,
                            1,
                            time.instant());
            if (controlMode())
                return subject ->
                        new SsoAccessState(
                                stable.stateEpoch(),
                                stable.decision(),
                                stable.reason(),
                                CONTROL_STATE_VERSION.get(),
                                stable.changedAt());
            return subject ->
                    new SsoAccessState(
                            "human-browser",
                            SsoAccessState.Decision.ALLOWED,
                            SsoAccessState.Reason.ACTIVE,
                            version.incrementAndGet(),
                            time.instant());
        }

        @Bean
        SsoAccessObservationService humanAccess(
                SsoServiceAccessClient client,
                JdbcSsoAccessObservationRepository repository,
                TimeAuthority time,
                org.springframework.beans.factory.ObjectProvider<SsoQueryAdmission> admission) {
            return new SsoAccessObservationService(
                    client, repository, ISSUER, time, admission.getIfAvailable());
        }

        @Bean
        @Primary
        @org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
                prefix = "laslog.human",
                name = "same-state-control",
                havingValue = "true")
        SameStateControlRepository sameStateRepository(
                JdbcClient jdbc,
                org.springframework.beans.factory.ObjectProvider<SsoAccessObservationService>
                        access,
                SsoAccessProperties query,
                SsoReconciliationProperties policy) {
            return new SameStateControlRepository(
                    jdbc, access, query.timeout().plus(policy.applicationReserve()));
        }

        @Bean
        @Order(-200)
        SecurityFilterChain humanFixtureChain(HttpSecurity http) throws Exception {
            return http.securityMatcher("/__fixture/human/**")
                    .securityContext(
                            context ->
                                    context.securityContextRepository(
                                            new HttpSessionSecurityContextRepository()))
                    .csrf(csrf -> csrf.disable())
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                    .build();
        }
    }

    /**
     * Test-only repository scheduling seam before any row lock; all writes/protected SQL remain
     * real.
     */
    static class SameStateControlRepository extends JdbcSsoAccessObservationRepository {
        private final java.util.concurrent.atomic.AtomicBoolean armed =
                new java.util.concurrent.atomic.AtomicBoolean();
        private final java.util.concurrent.atomic.AtomicBoolean used =
                new java.util.concurrent.atomic.AtomicBoolean();
        private final java.util.List<String> phases =
                new java.util.concurrent.CopyOnWriteArrayList<>();
        private final org.springframework.beans.factory.ObjectProvider<SsoAccessObservationService>
                access;
        private final Duration waitBudget;
        private volatile boolean sameFacts, queryChanged, committed, protectedReadRejected;

        SameStateControlRepository(
                JdbcClient jdbc,
                org.springframework.beans.factory.ObjectProvider<SsoAccessObservationService>
                        access,
                Duration waitBudget) {
            super(jdbc);
            this.access = access;
            this.waitBudget = waitBudget;
        }

        public void arm() {
            if (!used.compareAndSet(false, true)) throw new FixtureEndpoints.FixtureRefusal();
            armed.set(true);
        }

        @Override
        @org.springframework.transaction.annotation.Transactional(
                propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
        public <T> T withCurrent(
                SsoAccessObservation captured,
                java.util.function.BooleanSupplier fresh,
                java.util.function.Predicate<SsoAccessObservation> currentFresh,
                java.util.function.Supplier<T> operation) {
            if (!armed.compareAndSet(true, false))
                return super.withCurrent(captured, fresh, currentFresh, operation);
            phases.add("FOREGROUND_CAPTURED");
            if (System.getProperty("laslog.human.mode", "T01")
                    .equals("T21_DIFFERENT_STATE_AFTERFIX")) CONTROL_STATE_VERSION.set(2);
            var refreshed =
                    new FutureTask<SsoAccessObservation>(
                            () ->
                                    access.getObject()
                                            .refresh(
                                                    captured.subject(),
                                                    SsoQueryAdmission.Lane.ACTIVE));
            Thread.ofPlatform().daemon().name("human-same-state-refresh-control").start(refreshed);
            try {
                var newer = refreshed.get(waitBudget.toMillis(), TimeUnit.MILLISECONDS);
                sameFacts = captured.state().equals(newer.state());
                queryChanged = !captured.queryId().equals(newer.queryId());
                committed = true;
                phases.add("BACKGROUND_REFRESH_COMMITTED");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new SsoStateUnavailableException();
            } catch (ExecutionException | TimeoutException unavailable) {
                throw new SsoStateUnavailableException();
            } finally {
                if (!refreshed.isDone()) refreshed.cancel(true);
            }
            phases.add("FOREGROUND_PROTECTED_READ");
            try {
                return super.withCurrent(captured, fresh, currentFresh, operation);
            } catch (SsoStateUnavailableException rejected) {
                protectedReadRejected = true;
                throw rejected;
            }
        }

        public Map<String, Object> safeState() {
            return Map.of(
                    "phases",
                    List.copyOf(phases),
                    "sameValidatedFacts",
                    sameFacts,
                    "queryIdChanged",
                    queryChanged,
                    "refreshCommitted",
                    committed,
                    "protectedReadRejected",
                    protectedReadRejected,
                    "used",
                    used.get());
        }
    }

    /**
     * Imported only by this explicit test source; every route independently enforces the private
     * fixture gate.
     */
    @RestController
    static final class FixtureEndpoints {
        @Autowired CustodyAuthorizedClientRepository clients;
        @Autowired IndependentBrowserFixture browser;
        @Autowired PasswordEvidenceCustody passwords;
        @Autowired EntryMapper entry;
        @Autowired GatewayMapper gateways;
        @Autowired GatewayCredentials credentials;
        @Autowired GatewayEndpointMapper endpoints;
        @Autowired ServerMapper servers;
        @Autowired GatewayLoginMapper login;
        @Autowired MinecraftBindingMapper bindings;
        @Autowired GatewayAdmissionMapper admissions;
        @Autowired JdbcClient jdbc;
        @Autowired PlatformTransactionManager transactions;
        @Autowired TimeAuthority time;

        @Autowired
        org.springframework.beans.factory.ObjectProvider<SsoReconciliationService> reconciliation;

        @Autowired
        org.springframework.beans.factory.ObjectProvider<SsoQueryAdmission> queryAdmission;

        @Autowired
        org.springframework.beans.factory.ObjectProvider<SsoReconciliationProperties>
                reconciliationPolicy;

        @Autowired
        org.springframework.beans.factory.ObjectProvider<
                        org.las.log.identity.bff.SsoReconciliationStatusController>
                reconciliationController;

        @Autowired
        org.springframework.beans.factory.ObjectProvider<
                        org.las.log.identity.bff.SsoReconciliationScheduler>
                reconciliationScheduler;

        @Autowired SsoAccessProperties queryPolicy;

        @Autowired
        org.springframework.beans.factory.ObjectProvider<SameStateControlRepository>
                sameStateRepository;

        @Autowired
        org.las.log.platform.notification.NotificationWorkScheduler notificationDispatcher;

        @Autowired org.las.log.platform.deletion.SuppressionLedger suppressionLedger;
        @Autowired org.las.log.project.ProjectDeletionExecutor projectDeletionExecutor;
        private final Set<UUID> pendingGateways = new HashSet<>();
        private boolean seeded;

        synchronized void seed() {
            if (seeded) return;
            if (Set.of("T09", "T09_REMAINING")
                    .contains(System.getProperty("laslog.human.mode", "T01")))
                notificationDispatcher.stop();
            // As in SsoReconciliationBffIntegrationTest, aggregate UI reads use controlled real
            // discovery,
            // not background dispatch/capacity timing or concurrent synthetic SSO observation
            // replacement.
            if (System.getProperty("laslog.human.mode", "T01").equals("T22_OPERATIONS"))
                Objects.requireNonNull(reconciliationScheduler.getIfAvailable()).stop();
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            status -> {
                                if (!entry.exclusiveGate())
                                    throw new IllegalStateException("Fixture gate unavailable");
                                Instant now = time.instant().truncatedTo(ChronoUnit.MICROS);
                                principal(PRINCIPAL_A, SUBJECT_A, now, true);
                                principal(PRINCIPAL_B, SUBJECT_B, now, false);
                                principal(PRINCIPAL_RECOVERY, SUBJECT_RECOVERY, now, true);
                                require(
                                        jdbc.sql(
                                                        "UPDATE laslog.platform_authority_gate SET initialized=true WHERE singleton")
                                                .update());
                                require(
                                        servers.insert(
                                                new ServerMapper.Row(
                                                        SERVER,
                                                        "Human browser isolated target",
                                                        null,
                                                        "ACTIVE",
                                                        "PAUSED",
                                                        0,
                                                        null,
                                                        0,
                                                        now,
                                                        now)));
                                var secret = credentials.issue(GATEWAY);
                                require(
                                        gateways.insert(
                                                new GatewayMapper.Row(
                                                        GATEWAY,
                                                        "Human browser scoped gateway",
                                                        "ACTIVE",
                                                        0,
                                                        1,
                                                        secret.keyId(),
                                                        secret.digest(),
                                                        now,
                                                        now,
                                                        null)));
                                endpoints.ensure(GATEWAY, now);
                                require(
                                        endpoints.insert(
                                                new GatewayEndpointMapper.Endpoint(
                                                        BusinessIds.at(now),
                                                        GATEWAY,
                                                        "game",
                                                        "127.0.0.1",
                                                        19100,
                                                        true,
                                                        0,
                                                        SERVER,
                                                        now)));
                                require(gateways.addScope(GATEWAY, SERVER));
                                if (!gateways.scopes(GATEWAY).equals(List.of(SERVER)))
                                    throw new IllegalStateException("Fixture derived scope absent");
                                if (Set.of("T09", "T09_REMAINING")
                                        .contains(System.getProperty("laslog.human.mode", "T01")))
                                    seedProjects(now);
                                if (communityMode()) seedCommunityProject(now);
                                if (discoveryMode()) seedDiscovery(now);
                                // C2 does not put browser-only logins on the active polling lane.
                                // Give the
                                // scheduler fixture a confirmed game connection with no physical
                                // closure.
                                if (controlMode()
                                        || System.getProperty("laslog.human.mode", "T01")
                                                .equals("T21_SCHEDULER_AUTH"))
                                    seedConnection(
                                            OWN_CONNECTION,
                                            PRINCIPAL_A,
                                            "HumanPolling",
                                            null,
                                            false,
                                            now);
                                if (Set.of("T16", "ALL")
                                        .contains(System.getProperty("laslog.human.mode", "T01")))
                                    seedIdentityLinks(now);
                                if (Set.of("T17_OFFLINE", "ALL")
                                        .contains(System.getProperty("laslog.human.mode", "T01")))
                                    seedOfflineRelease(now);
                            });
            if (System.getProperty("laslog.human.mode", "T01").equals("T22_OPERATIONS"))
                Objects.requireNonNull(reconciliation.getIfAvailable()).discover();
            seeded = true;
        }

        private static boolean discoveryMode() {
            return Set.of("T02_T14", "ALL")
                    .contains(System.getProperty("laslog.human.mode", "T01"));
        }

        private void seedCommunityProject(Instant now) {
            var at = now.atOffset(ZoneOffset.UTC);
            require(jdbc.sql(
                            "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,'Community browser project','PROJECT_PRIVATE',:at,:at)")
                    .param("p", PROJECT).param("at", at).update());
            for (UUID member : List.of(PRINCIPAL_A, PRINCIPAL_B))
                require(jdbc.sql(
                                "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                        .param("m", UUID.randomUUID()).param("p", PROJECT).param("u", member).param("at", at).update());
            require(jdbc.sql(
                            "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)")
                    .param("p", PROJECT).param("u", PRINCIPAL_A).param("at", at).update());
        }

        private void seedProjects(Instant now) {
            // Existing governance lanes use named setup aggregates; profile creation has its own
            // unseeded lane.
            for (UUID project : List.of(PROJECT, OTHER_PROJECT, INTERVENTION_PROJECT)) {
                String name =
                        project.equals(PROJECT)
                                ? "Browser governance project"
                                : project.equals(OTHER_PROJECT)
                                        ? "Browser independent project"
                                        : "Browser platform intervention project";
                require(
                        jdbc.sql(
                                        "INSERT INTO laslog.projects(project_id,name,visibility,created_at,updated_at) VALUES(:p,:name,'PROJECT_PRIVATE',:at,:at)")
                                .param("p", project)
                                .param("name", name)
                                .param("at", now.atOffset(ZoneOffset.UTC))
                                .update());
                UUID owner = project.equals(OTHER_PROJECT) ? PRINCIPAL_RECOVERY : PRINCIPAL_A;
                require(
                        jdbc.sql(
                                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                                .param("m", UUID.randomUUID())
                                .param("p", project)
                                .param("u", owner)
                                .param("at", now.atOffset(ZoneOffset.UTC))
                                .update());
                require(
                        jdbc.sql(
                                        "INSERT INTO laslog.project_owners(project_id,principal_id,established_at) VALUES(:p,:u,:at)")
                                .param("p", project)
                                .param("u", owner)
                                .param("at", now.atOffset(ZoneOffset.UTC))
                                .update());
            }
            if (System.getProperty("laslog.human.mode", "T01").equals("T09_REMAINING"))
                require(
                        jdbc.sql(
                                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:m,:p,:u,:at)")
                                .param("m", UUID.randomUUID())
                                .param("p", PROJECT)
                                .param("u", PRINCIPAL_B)
                                .param("at", now.atOffset(ZoneOffset.UTC))
                                .update());
            // A is a project owner, deliberately not platform administration in this mode.
            require(
                    jdbc.sql(
                                    "UPDATE laslog.platform_administrators SET active=false WHERE principal_id=:p")
                            .param("p", PRINCIPAL_A)
                            .update());
        }

        private void seedIdentityLinks(Instant now) {
            require(
                    bindings.insertLink(
                            new MinecraftBindingMapper.Link(
                                    BusinessIds.at(now),
                                    "PREMIUM",
                                    UUID.randomUUID(),
                                    PRINCIPAL_A,
                                    now,
                                    null,
                                    "ACTIVE")));
            require(
                    bindings.insertLink(
                            new MinecraftBindingMapper.Link(
                                    BusinessIds.at(now),
                                    "OFFLINE",
                                    UUID.randomUUID(),
                                    PRINCIPAL_A,
                                    now,
                                    null,
                                    "ACTIVE")));
            require(
                    bindings.insertLink(
                            new MinecraftBindingMapper.Link(
                                    BusinessIds.at(now),
                                    "PREMIUM",
                                    UUID.randomUUID(),
                                    PRINCIPAL_B,
                                    now,
                                    null,
                                    "ACTIVE")));
        }

        private void seedOfflineRelease(Instant now) {
            // Synthetic native/owner/ALLOW setup only: the actual release must enqueue its own
            // commands.
            // No prequeued restriction, physical-closure fact or execution ACK is manufactured
            // here.
            UUID handle = UUID.randomUUID(),
                    attemptId = BusinessIds.at(now),
                    connectionId = BusinessIds.at(now);
            String name = "HumanRelease";
            require(login.ensureNative(GATEWAY, handle, now));
            var attempt =
                    new GatewayLoginMapper.Attempt(
                            attemptId,
                            GATEWAY,
                            handle,
                            UUID.randomUUID(),
                            "1".repeat(64),
                            name,
                            name.toLowerCase(Locale.ROOT),
                            764,
                            764,
                            "CLIENT",
                            UUID.randomUUID(),
                            "ROUTING",
                            "UUID_HINT",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            now,
                            now.plusSeconds(300));
            require(login.insertAttempt(attempt));
            require(
                    login.decide(
                            new GatewayLoginMapper.Attempt(
                                    attempt.id(),
                                    GATEWAY,
                                    handle,
                                    attempt.operation(),
                                    attempt.fingerprint(),
                                    name,
                                    attempt.nameKey(),
                                    764,
                                    764,
                                    "CLIENT",
                                    attempt.declared(),
                                    "DECIDED",
                                    "UUID_HINT",
                                    "OFFLINE",
                                    null,
                                    "UUID_PROFILE_MISMATCH",
                                    null,
                                    null,
                                    null,
                                    null,
                                    null,
                                    null,
                                    now,
                                    attempt.expiresAt())));
            require(login.established(attemptId));
            require(
                    login.insertObservation(
                            new GatewayLoginMapper.Observation(
                                    BusinessIds.at(now),
                                    GATEWAY,
                                    handle,
                                    1,
                                    "RESULT",
                                    "OFFLINE_ESTABLISHED",
                                    "OFFLINE",
                                    OFFLINE_IDENTITY,
                                    name,
                                    null,
                                    now)));
            require(
                    login.insertConnection(
                            new GatewayLoginMapper.Connection(
                                    connectionId,
                                    GATEWAY,
                                    handle,
                                    attemptId,
                                    UUID.randomUUID(),
                                    "2".repeat(64),
                                    "OFFLINE",
                                    OFFLINE_IDENTITY,
                                    name,
                                    "BIND_IDENTITY",
                                    "AWAITING_CONFIRMATION",
                                    1,
                                    now,
                                    now.plusSeconds(600),
                                    null)));
            require(login.registered(attemptId));
            var link =
                    new MinecraftBindingMapper.Link(
                            BusinessIds.at(now),
                            "OFFLINE",
                            OFFLINE_IDENTITY,
                            PRINCIPAL_A,
                            now,
                            null,
                            "ACTIVE");
            require(bindings.insertLink(link));
            require(
                    bindings.confirmConnection(
                            connectionId, link.id(), PRINCIPAL_A, null, "human-browser", now));
            require(
                    bindings.insertLink(
                            new MinecraftBindingMapper.Link(
                                    BusinessIds.at(now),
                                    "OFFLINE",
                                    OTHER_OFFLINE_IDENTITY,
                                    PRINCIPAL_B,
                                    now,
                                    null,
                                    "ACTIVE")));
            UUID transfer = UUID.randomUUID(), decision = BusinessIds.at(now);
            require(
                    admissions.insertOperation(
                            new GatewayAdmissionMapper.Operation(
                                    GATEWAY, transfer, connectionId, 1, SERVER, decision)));
            require(
                    jdbc.sql(
                                    "INSERT INTO laslog.gateway_admission_decisions(gateway_id,transfer_id,connection_id,transfer_sequence,server_id,decision_id,decision,reason_code,authorization_revision,issued_at,expires_at,execution_version) VALUES(:gateway,:transfer,:connection,1,:server,:decision,'ALLOW',NULL,:revision,:issued,:expires,0)")
                            .param("gateway", GATEWAY)
                            .param("transfer", transfer)
                            .param("connection", connectionId)
                            .param("server", SERVER)
                            .param("decision", decision)
                            .param("revision", "3".repeat(64))
                            .param("issued", now.atOffset(ZoneOffset.UTC))
                            .param("expires", now.plusSeconds(30).atOffset(ZoneOffset.UTC))
                            .update());
        }

        private void seedDiscovery(Instant now) {
            require(
                    servers.insert(
                            new ServerMapper.Row(
                                    OTHER_SERVER,
                                    "Human browser unrelated target",
                                    null,
                                    "ACTIVE",
                                    "PAUSED",
                                    0,
                                    null,
                                    0,
                                    now,
                                    now)));
            var role =
                    new ServerMapper.Assignment(
                            UUID.randomUUID(), SERVER, PRINCIPAL_B, now, null, "ACTIVE", null);
            require(servers.insertAssignment(role));
            serverRoleHistory(role, "CREATED", now);
            seedConnection(OWN_CONNECTION, PRINCIPAL_A, "HumanOwned", null, false, now);
            seedConnection(SCOPE_CONNECTION, PRINCIPAL_A, "HumanScope", SERVER, false, now);
            seedConnection(CLOSED_CONNECTION, PRINCIPAL_A, "HumanClosed", SERVER, true, now);
            seedConnection(OTHER_CONNECTION, PRINCIPAL_B, "HumanOther", OTHER_SERVER, false, now);
        }

        private void serverRoleHistory(ServerMapper.Assignment role, String action, Instant now) {
            UUID event = BusinessIds.at(now);
            require(
                    servers.history(
                            new ServerMapper.Change(
                                    event,
                                    role.id(),
                                    SERVER,
                                    PRINCIPAL_B,
                                    "HUMAN",
                                    ISSUER,
                                    SUBJECT_A,
                                    action,
                                    "Human browser fixture role setup",
                                    now,
                                    now.plusSeconds(2L * 365 * 86400))));
            require(
                    entry.audit(
                            new PlatformJournal.Audit(
                                    event,
                                    ISSUER,
                                    SUBJECT_A,
                                    "HUMAN_FIXTURE_SERVER_ROLE",
                                    SERVER,
                                    "SUCCEEDED",
                                    "SYNTHETIC_ROLE_SETUP",
                                    null,
                                    null,
                                    "human-fixture",
                                    now,
                                    now.plusSeconds(2L * 365 * 86400))));
        }

        private void seedConnection(
                UUID connectionId,
                UUID principal,
                String name,
                UUID target,
                boolean closed,
                Instant now) {
            UUID handle = UUID.randomUUID(),
                    attemptId = BusinessIds.at(now),
                    identity = GatewayLoginService.offline(name);
            require(login.ensureNative(GATEWAY, handle, now));
            var attempt =
                    new GatewayLoginMapper.Attempt(
                            attemptId,
                            GATEWAY,
                            handle,
                            UUID.randomUUID(),
                            "d".repeat(64),
                            name,
                            name.toLowerCase(Locale.ROOT),
                            764,
                            764,
                            "CLIENT",
                            UUID.randomUUID(),
                            "ROUTING",
                            "UUID_HINT",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            now,
                            now.plusSeconds(300));
            require(login.insertAttempt(attempt));
            require(
                    login.decide(
                            new GatewayLoginMapper.Attempt(
                                    attempt.id(),
                                    GATEWAY,
                                    handle,
                                    attempt.operation(),
                                    attempt.fingerprint(),
                                    name,
                                    attempt.nameKey(),
                                    764,
                                    764,
                                    "CLIENT",
                                    attempt.declared(),
                                    "DECIDED",
                                    "UUID_HINT",
                                    "OFFLINE",
                                    null,
                                    "UUID_PROFILE_MISMATCH",
                                    null,
                                    null,
                                    null,
                                    null,
                                    null,
                                    null,
                                    now,
                                    attempt.expiresAt())));
            require(login.established(attemptId));
            require(
                    login.insertObservation(
                            new GatewayLoginMapper.Observation(
                                    BusinessIds.at(now),
                                    GATEWAY,
                                    handle,
                                    1,
                                    "RESULT",
                                    "OFFLINE_ESTABLISHED",
                                    "OFFLINE",
                                    identity,
                                    name,
                                    null,
                                    now)));
            require(
                    login.insertConnection(
                            new GatewayLoginMapper.Connection(
                                    connectionId,
                                    GATEWAY,
                                    handle,
                                    attemptId,
                                    UUID.randomUUID(),
                                    "e".repeat(64),
                                    "OFFLINE",
                                    identity,
                                    name,
                                    "BIND_IDENTITY",
                                    "AWAITING_CONFIRMATION",
                                    1,
                                    now,
                                    now.plusSeconds(600),
                                    null)));
            require(login.registered(attemptId));
            var link =
                    new MinecraftBindingMapper.Link(
                            BusinessIds.at(now),
                            "OFFLINE",
                            identity,
                            principal,
                            now,
                            null,
                            "ACTIVE");
            require(bindings.insertLink(link));
            require(
                    bindings.confirmConnection(
                            connectionId, link.id(), principal, null, "human-browser", now));
            if (target != null) {
                UUID transfer = UUID.randomUUID(), decision = BusinessIds.at(now);
                require(
                        admissions.insertOperation(
                                new GatewayAdmissionMapper.Operation(
                                        GATEWAY, transfer, connectionId, 1, target, decision)));
                require(
                        jdbc.sql(
                                        "INSERT INTO laslog.gateway_admission_decisions(gateway_id,transfer_id,connection_id,transfer_sequence,server_id,decision_id,decision,reason_code,authorization_revision,issued_at,expires_at,execution_version) VALUES(:gateway,:transfer,:connection,1,:server,:decision,'ALLOW',NULL,:revision,:issued,:expires,0)")
                                .param("gateway", GATEWAY)
                                .param("transfer", transfer)
                                .param("connection", connectionId)
                                .param("server", target)
                                .param("decision", decision)
                                .param("revision", "f".repeat(64))
                                .param("issued", now.atOffset(ZoneOffset.UTC))
                                .param("expires", now.plusSeconds(30).atOffset(ZoneOffset.UTC))
                                .update());
            }
            if (closed) require(login.recordPhysicalClosure(GATEWAY, handle, now));
            require(login.endConnections(GATEWAY, handle, now));
        }

        private void principal(UUID id, UUID subject, Instant now, boolean administrator) {
            entry.ensurePrincipal(new EntryMapper.Principal(id, ISSUER, subject, false));
            require(entry.insertProfile(id, now, true));
            if (administrator)
                require(
                        jdbc.sql(
                                        "INSERT INTO laslog.platform_administrators(principal_id,active,established_at) VALUES(:id,true,:time)")
                                .param("id", id)
                                .param("time", now.atOffset(ZoneOffset.UTC))
                                .update());
        }

        private void check(HttpServletRequest request) {
            if (!"127.0.0.1".equals(request.getRemoteAddr())
                    || !singleHeader(request, "X-LASLOG-Human-Fixture", FIXTURE_KEY))
                throw new FixtureRefusal();
            if (!"GET".equals(request.getMethod()) && !singleHeader(request, "Origin", ORIGIN))
                throw new FixtureRefusal();
        }

        private static boolean singleHeader(
                HttpServletRequest request, String name, String expected) {
            var values = Collections.list(request.getHeaders(name));
            return values.size() == 1 && expected.equals(values.getFirst());
        }

        private static void shape(JsonNode body, String... fields) {
            if (body == null
                    || !body.isObject()
                    || body.size() != fields.length
                    || Arrays.stream(fields).anyMatch(field -> !body.has(field)))
                throw new FixtureRefusal();
        }

        private static String text(JsonNode body, String field) {
            if (!body.get(field).isString()) throw new FixtureRefusal();
            return body.get(field).stringValue();
        }

        private static boolean bool(JsonNode body, String field) {
            if (!body.get(field).isBoolean()) throw new FixtureRefusal();
            return body.get(field).booleanValue();
        }

        private static void require(int count) {
            if (count != 1) throw new IllegalStateException("Required human fixture write absent");
        }

        static final class FixtureRefusal extends RuntimeException {}

        @ExceptionHandler(FixtureRefusal.class)
        ResponseEntity<Map<String, String>> denied() {
            return ResponseEntity.status(403)
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("error", "FIXTURE_REFUSED"));
        }

        @GetMapping("/__fixture/human/metadata")
        Map<String, Object> metadata(HttpServletRequest request) {
            check(request);
            return Map.ofEntries(
                    Map.entry(
                            "actors",
                            Map.of("A", PRINCIPAL_A, "B", PRINCIPAL_B, "C", PRINCIPAL_RECOVERY)),
                    Map.entry(
                            "t09",
                            Map.of(
                                    "projectId",
                                    PROJECT,
                                    "otherProjectId",
                                    OTHER_PROJECT,
                                    "interventionProjectId",
                                    INTERVENTION_PROJECT)),
                    Map.entry("gatewayId", GATEWAY),
                    Map.entry("boundServerId", SERVER),
                    Map.entry("bindingEndpointName", "game"),
                    Map.entry("t16Implemented", true),
                    Map.entry("t02T14Implemented", true),
                    Map.entry(
                            "discovery",
                            Map.of(
                                    "ownConnectionId",
                                    OWN_CONNECTION,
                                    "otherConnectionId",
                                    OTHER_CONNECTION,
                                    "scopeConnectionId",
                                    SCOPE_CONNECTION,
                                    "closedConnectionId",
                                    CLOSED_CONNECTION,
                                    "scopeServerId",
                                    SERVER,
                                    "otherServerId",
                                    OTHER_SERVER)),
                    Map.entry("t17OfflineImplemented", true),
                    Map.entry(
                            "offline",
                            Map.of(
                                    "identityUuid",
                                    OFFLINE_IDENTITY,
                                    "otherIdentityUuid",
                                    OTHER_OFFLINE_IDENTITY)),
                    Map.entry("t22OperationsConfigured", operationsConfigured()),
                    Map.entry("t21SchedulerAuthConfigured", schedulerAuthConfigured()),
                    Map.entry(
                            "t21SameStateControlConfigured",
                            schedulerAuthConfigured()
                                    && sameStateRepository.getIfAvailable() != null));
        }

        private boolean operationsConfigured() {
            var policy = reconciliationPolicy.getIfAvailable();
            if (policy == null
                    || !policy.enabled()
                    || reconciliation.getIfAvailable() == null
                    || queryAdmission.getIfAvailable() == null
                    || reconciliationController.getIfAvailable() == null
                    || reconciliationScheduler.getIfAvailable() == null) return false;
            policy.verify(queryPolicy.timeout());
            return true;
        }

        private boolean schedulerAuthConfigured() {
            return operationsConfigured()
                    && Objects.requireNonNull(reconciliationScheduler.getIfAvailable()).isRunning();
        }

        private SameStateControlRepository sameStateControl(HttpServletRequest request) {
            check(request);
            var control = sameStateRepository.getIfAvailable();
            if (!controlMode() || control == null || !schedulerAuthConfigured())
                throw new FixtureRefusal();
            return control;
        }

        @PostMapping("/__fixture/human/arm-same-state-refresh")
        Map<String, Boolean> armSameState(
                @RequestBody JsonNode body,
                HttpServletRequest request,
                org.springframework.security.core.Authentication authentication) {
            var control = sameStateControl(request);
            shape(body, "confirmed");
            if (!bool(body, "confirmed")
                    || !(authentication instanceof OAuth2AuthenticationToken oauth)
                    || !(oauth.getPrincipal() instanceof OidcUser user)
                    || !SUBJECT_A.toString().equals(user.getSubject())) throw new FixtureRefusal();
            browser.requireManagedRequest(request, authentication);
            control.arm();
            return Map.of("armed", true);
        }

        @GetMapping("/__fixture/human/same-state-refresh-result")
        Map<String, Object> sameStateResult(HttpServletRequest request) {
            return sameStateControl(request).safeState();
        }

        @PostMapping("/__fixture/human/login")
        Map<String, Object> login(
                @RequestBody JsonNode body,
                HttpServletRequest request,
                HttpServletResponse response)
                throws Exception {
            check(request);
            shape(body, "actor", "recentPassword");
            String actor = text(body, "actor");
            boolean recent = bool(body, "recentPassword");
            if (!Set.of("A1", "A2", "B1", "RECOVERY1", "ADMIN_NO_PASSWORD").contains(actor)
                    || (actor.equals("ADMIN_NO_PASSWORD") && recent)
                    || (actor.equals("RECOVERY1")
                            && !Set.of("T09", "T09_REMAINING")
                                    .contains(System.getProperty("laslog.human.mode", "T01"))))
                throw new FixtureRefusal();
            UUID subject =
                    actor.equals("RECOVERY1")
                            ? SUBJECT_RECOVERY
                            : actor.equals("B1") ? SUBJECT_B : SUBJECT_A;
            UUID principal =
                    actor.equals("RECOVERY1")
                            ? PRINCIPAL_RECOVERY
                            : actor.equals("B1") ? PRINCIPAL_B : PRINCIPAL_A;
            var authentication =
                    browser.login(request, response, subject, "Human fixture " + actor);
            if (recent) recent(request, authentication);
            response.setHeader("Cache-Control", "no-store");
            return Map.of(
                    "actor", actor, "principalId", principal, "subject", subject, "current", true);
        }

        private void recent(
                HttpServletRequest request,
                org.springframework.security.core.Authentication authentication) {
            var handle = clients.currentLogin(authentication, request);
            var user = (OidcUser) ((OAuth2AuthenticationToken) authentication).getPrincipal();
            var attempt = passwords.begin(handle, "/admin/gateways");
            String state = UUID.randomUUID().toString();
            passwords.bind(handle, attempt.id(), state);
            passwords.complete(
                    handle,
                    attempt.id(),
                    state,
                    ISSUER,
                    UUID.fromString(user.getSubject()),
                    user.getClaimAsString("sid"),
                    time.instant().truncatedTo(ChronoUnit.SECONDS));
        }

        @PostMapping("/__fixture/human/recent-password")
        Map<String, Boolean> recent(
                @RequestBody JsonNode body,
                HttpServletRequest request,
                org.springframework.security.core.Authentication authentication) {
            check(request);
            shape(body, "confirmed");
            if (!bool(body, "confirmed") || !(authentication instanceof OAuth2AuthenticationToken))
                throw new FixtureRefusal();
            browser.requireManagedRequest(request, authentication);
            recent(request, authentication);
            return Map.of("recent", true);
        }

        @PostMapping("/__fixture/human/dispatch-notifications")
        Map<String, Integer> dispatchNotifications(
                @RequestBody JsonNode body,
                HttpServletRequest request,
                org.springframework.security.core.Authentication authentication) {
            check(request);
            shape(body, "confirmed");
            if (!Set.of("T09", "T09_REMAINING")
                            .contains(System.getProperty("laslog.human.mode", "T01"))
                    || !bool(body, "confirmed")
                    || !(authentication instanceof OAuth2AuthenticationToken oauth)
                    || !(oauth.getPrincipal() instanceof OidcUser user)
                    || !Set.of(SUBJECT_A.toString(), SUBJECT_B.toString())
                            .contains(user.getSubject())) throw new FixtureRefusal();
            browser.requireManagedRequest(request, authentication);
            return Map.of("delivered", notificationDispatcher.runBatch());
        }

        /**
         * Explicit test-only independently recorded terminal-root precondition; not a production
         * execute-now route.
         */
        @PostMapping("/__fixture/human/project-root")
        Map<String, Boolean> projectRoot(
                @RequestBody JsonNode body,
                HttpServletRequest request,
                org.springframework.security.core.Authentication authentication) {
            check(request);
            shape(body, "confirmed");
            if (!System.getProperty("laslog.human.mode", "T01").equals("T09_REMAINING")
                    || !bool(body, "confirmed")
                    || !(authentication instanceof OAuth2AuthenticationToken oauth)
                    || !(oauth.getPrincipal() instanceof OidcUser user)
                    || !SUBJECT_RECOVERY.toString().equals(user.getSubject()))
                throw new FixtureRefusal();
            browser.requireManagedRequest(request, authentication);
            var root =
                    suppressionLedger.append(
                            org.las.log.platform.deletion.SuppressionLedger.Kind.PROJECT,
                            PROJECT,
                            time.instant().truncatedTo(ChronoUnit.MICROS),
                            1,
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            null);
            projectDeletionExecutor.replayRoot(root);
            return Map.of("trustedRootReplayed", true);
        }

        @PostMapping("/__fixture/human/authority")
        Map<String, Boolean> authority(@RequestBody JsonNode body, HttpServletRequest request) {
            check(request);
            shape(body, "actor", "administrator");
            if (!text(body, "actor").equals("A")) throw new FixtureRefusal();
            boolean active = bool(body, "administrator");
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            status -> {
                                if (!entry.exclusiveGate()
                                        || !entry.activeAdministrator(PRINCIPAL_RECOVERY))
                                    throw new IllegalStateException(
                                            "Fixture authority gate unavailable");
                                require(
                                        jdbc.sql(
                                                        "UPDATE laslog.platform_administrators SET active=:active WHERE principal_id=:principal")
                                                .param("active", active)
                                                .param("principal", PRINCIPAL_A)
                                                .update());
                            });
            return Map.of("updated", true);
        }

        @PostMapping("/__fixture/human/server-authority")
        Map<String, Boolean> serverAuthority(
                @RequestBody JsonNode body, HttpServletRequest request) {
            check(request);
            shape(body, "actor", "serverId", "administrator");
            if (!discoveryMode()
                    || !text(body, "actor").equals("B")
                    || !text(body, "serverId").equals(SERVER.toString()))
                throw new FixtureRefusal();
            boolean active = bool(body, "administrator");
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            status -> {
                                if (!entry.exclusiveGate())
                                    throw new IllegalStateException(
                                            "Fixture server gate unavailable");
                                Instant now = time.instant().truncatedTo(ChronoUnit.MICROS);
                                var current = servers.effective(SERVER, PRINCIPAL_B, now);
                                if (active && current == null) {
                                    var assignment =
                                            new ServerMapper.Assignment(
                                                    UUID.randomUUID(),
                                                    SERVER,
                                                    PRINCIPAL_B,
                                                    now,
                                                    null,
                                                    "ACTIVE",
                                                    null);
                                    require(servers.insertAssignment(assignment));
                                    serverRoleHistory(assignment, "CREATED", now);
                                } else if (!active && current != null) {
                                    require(servers.end(current.id(), "REVOKED", now));
                                    serverRoleHistory(current, "REVOKED", now);
                                }
                            });
            return Map.of("updated", true);
        }

        @PostMapping("/__fixture/human/queue-gateway-execution")
        synchronized Map<String, Boolean> queue(
                @RequestBody JsonNode body, HttpServletRequest request) {
            check(request);
            shape(body, "gatewayId");
            UUID gateway;
            try {
                gateway = UUID.fromString(text(body, "gatewayId"));
            } catch (IllegalArgumentException invalid) {
                throw new FixtureRefusal();
            }
            if (!GATEWAY.equals(gateway)) throw new FixtureRefusal();
            if (pendingGateways.contains(gateway)) return Map.of("queued", true);
            new TransactionTemplate(transactions)
                    .executeWithoutResult(
                            status -> {
                                if (!entry.exclusiveGate() || gateways.lock(gateway) == null)
                                    throw new IllegalStateException("Fixture owner unavailable");
                                Instant now = time.instant().truncatedTo(ChronoUnit.MICROS);
                                UUID handle = UUID.randomUUID(),
                                        attemptId = BusinessIds.at(now),
                                        connectionId = BusinessIds.at(now);
                                String name = "HumanPending";
                                require(login.ensureNative(gateway, handle, now));
                                var attempt =
                                        new GatewayLoginMapper.Attempt(
                                                attemptId,
                                                gateway,
                                                handle,
                                                UUID.randomUUID(),
                                                "a".repeat(64),
                                                name,
                                                name.toLowerCase(Locale.ROOT),
                                                764,
                                                764,
                                                "CLIENT",
                                                UUID.randomUUID(),
                                                "ROUTING",
                                                "UUID_HINT",
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                now,
                                                now.plusSeconds(300));
                                require(login.insertAttempt(attempt));
                                require(
                                        login.decide(
                                                new GatewayLoginMapper.Attempt(
                                                        attempt.id(),
                                                        gateway,
                                                        handle,
                                                        attempt.operation(),
                                                        attempt.fingerprint(),
                                                        name,
                                                        attempt.nameKey(),
                                                        764,
                                                        764,
                                                        "CLIENT",
                                                        attempt.declared(),
                                                        "DECIDED",
                                                        "UUID_HINT",
                                                        "OFFLINE",
                                                        null,
                                                        "UUID_PROFILE_MISMATCH",
                                                        null,
                                                        null,
                                                        null,
                                                        null,
                                                        null,
                                                        null,
                                                        now,
                                                        attempt.expiresAt())));
                                require(login.established(attemptId));
                                UUID identity = GatewayLoginService.offline(name);
                                require(
                                        login.insertObservation(
                                                new GatewayLoginMapper.Observation(
                                                        BusinessIds.at(now),
                                                        gateway,
                                                        handle,
                                                        1,
                                                        "RESULT",
                                                        "OFFLINE_ESTABLISHED",
                                                        "OFFLINE",
                                                        identity,
                                                        name,
                                                        null,
                                                        now)));
                                require(
                                        login.insertConnection(
                                                new GatewayLoginMapper.Connection(
                                                        connectionId,
                                                        gateway,
                                                        handle,
                                                        attemptId,
                                                        UUID.randomUUID(),
                                                        "b".repeat(64),
                                                        "OFFLINE",
                                                        identity,
                                                        name,
                                                        "BIND_IDENTITY",
                                                        "AWAITING_CONFIRMATION",
                                                        1,
                                                        now,
                                                        now.plusSeconds(600),
                                                        null)));
                                require(login.registered(attemptId));
                                var link = bindings.active("OFFLINE", identity);
                                if (link == null) {
                                    link =
                                            new MinecraftBindingMapper.Link(
                                                    BusinessIds.at(now),
                                                    "OFFLINE",
                                                    identity,
                                                    PRINCIPAL_A,
                                                    now,
                                                    null,
                                                    "ACTIVE");
                                    require(bindings.insertLink(link));
                                }
                                if (!PRINCIPAL_A.equals(link.principal()))
                                    throw new IllegalStateException("Fixture subject mismatch");
                                require(
                                        bindings.confirmConnection(
                                                connectionId,
                                                link.id(),
                                                PRINCIPAL_A,
                                                null,
                                                "human-browser",
                                                now));
                                UUID transfer = UUID.randomUUID(), decision = BusinessIds.at(now);
                                require(
                                        admissions.insertOperation(
                                                new GatewayAdmissionMapper.Operation(
                                                        gateway,
                                                        transfer,
                                                        connectionId,
                                                        1,
                                                        SERVER,
                                                        decision)));
                                require(
                                        jdbc.sql(
                                                        "INSERT INTO laslog.gateway_admission_decisions(gateway_id,transfer_id,connection_id,transfer_sequence,server_id,decision_id,decision,reason_code,authorization_revision,issued_at,expires_at,execution_version) VALUES(:gateway,:transfer,:connection,1,:server,:decision,'ALLOW',NULL,:revision,:issued,:expires,0)")
                                                .param("gateway", gateway)
                                                .param("transfer", transfer)
                                                .param("connection", connectionId)
                                                .param("server", SERVER)
                                                .param("decision", decision)
                                                .param("revision", "c".repeat(64))
                                                .param("issued", now.atOffset(ZoneOffset.UTC))
                                                .param(
                                                        "expires",
                                                        now.plusSeconds(30)
                                                                .atOffset(ZoneOffset.UTC))
                                                .update());
                                Long revision =
                                        jdbc.sql(
                                                        "SELECT laslog.queue_gateway_execution(:connection,:target,'HUMAN_FIXTURE_PENDING','GATEWAY',:gateway)")
                                                .param("connection", connectionId)
                                                .param("target", SERVER)
                                                .param("gateway", gateway)
                                                .query(Long.class)
                                                .single();
                                if (revision == null || revision < 1)
                                    throw new IllegalStateException(
                                            "Real fixture execution command absent");
                            });
            pendingGateways.add(gateway);
            return Map.of("queued", true);
        }
    }
}
