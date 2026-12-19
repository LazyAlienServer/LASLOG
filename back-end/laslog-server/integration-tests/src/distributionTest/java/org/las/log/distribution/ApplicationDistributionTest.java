package org.las.log.distribution;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.las.log.identity.bff.LoopbackTls;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Runs the real distribution with disposable PG and explicit test-only configuration, never
 * operator SSO.
 */
@Testcontainers
class ApplicationDistributionTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:18.4-alpine");

    final Path output = Path.of("build/distribution-smoke").toAbsolutePath();
    final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(2))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    @TempDir Path temporary;

    @Test
    void defaultExecutableAndBootRunStartFullConfiguredApplicationAndFailClosedWithoutInputs()
            throws Exception {
        try (var issuer = new LoopbackTls()) {
            issuer.exportTrustStore(temporary.resolve("issuer.p12"));
            verifyDistribution(issuer);
        }
    }

    private void verifyDistribution(LoopbackTls issuer) throws Exception {
        Files.createDirectories(output);
        provisionLedger();
        UUID avatarOwner = seedStandardAvatar();
        var config = new Properties();
        try (var input =
                Files.newInputStream(
                        Path.of(
                                "integration-tests/src/gatewayBrowserTest/resources/browser-native.properties"))) {
            config.load(input);
        }
        config.setProperty("spring.config.import", "classpath:laslog-site.yml");
        config.setProperty("spring.datasource.url", POSTGRES.getJdbcUrl());
        config.setProperty("spring.datasource.username", POSTGRES.getUsername());
        config.setProperty("spring.datasource.password", POSTGRES.getPassword());
        config.setProperty("server.port", "0");
        config.setProperty("server.forward-headers-strategy", "none");
        config.setProperty("laslog.sso.public-origin", "https://distribution.example");
        config.setProperty("laslog.gateway.login.profile-base-uri", "https://profile.invalid/");
        config.setProperty("laslog.sso.access.enabled", "true");
        config.setProperty("laslog.sso.access.issuer", issuer.origin());
        config.setProperty("laslog.sso.access.query-base-uri", issuer.origin());
        config.setProperty("laslog.sso.issuer", issuer.origin());
        for (String endpoint :
                List.of("authorization", "token", "jwk-set", "end-session", "revocation")) {
            config.setProperty("laslog.sso." + endpoint + "-uri", issuer.origin() + "/" + endpoint);
        }
        config.setProperty("laslog.sso.revocation-sync.poll-interval", "PT1S");
        String machine =
                config.getProperty("laslog.sso.revocation-sync.client-id")
                        + ":"
                        + config.getProperty("laslog.sso.revocation-sync.client-secret");
        String basic =
                "Basic "
                        + Base64.getEncoder()
                                .encodeToString(
                                        machine.getBytes(
                                                java.nio.charset.StandardCharsets.US_ASCII));
        byte[] emptyHead =
                tools.jackson.databind.json.JsonMapper.builder()
                        .build()
                        .writeValueAsBytes(
                                java.util.Map.of(
                                        "issuer",
                                        issuer.origin(),
                                        "recipient",
                                        config.getProperty("laslog.sso.client-id"),
                                        "epoch",
                                        config.getProperty(
                                                "laslog.sso.revocation-sync.security-epoch"),
                                        "oldest",
                                        1,
                                        "through",
                                        0));
        issuer.server()
                .createContext(
                        "/.well-known/las-revocation-stream/v2/head",
                        request -> {
                            try (request) {
                                if (!request.getRequestMethod().equals("POST")
                                        || !basic.equals(
                                                request.getRequestHeaders()
                                                        .getFirst("Authorization"))) {
                                    request.sendResponseHeaders(401, -1);
                                    return;
                                }
                                request.getResponseHeaders()
                                        .set("Content-Type", "application/json");
                                request.sendResponseHeaders(200, emptyHead.length);
                                request.getResponseBody().write(emptyHead);
                            }
                        });
        issuer.start();
        config.setProperty("laslog.sso.access.client-id", "distribution-fixture");
        config.setProperty("laslog.sso.access.client-secret", "disposable-fixture-only");
        config.setProperty("laslog.server-deletion.enabled", "true");
        config.setProperty("laslog.server-deletion.ledger.id", LEDGER_ID.toString());
        config.setProperty("laslog.server-deletion.ledger.url", jdbc("independent_suppression"));
        config.setProperty("laslog.server-deletion.ledger.username", "suppression_client");
        config.setProperty("laslog.server-deletion.ledger.password", "disposable-ledger-only");
        config.setProperty("laslog.server-deletion.ledger.timeout-seconds", "2");
        config.setProperty(
                "laslog.work.storage.root",
                Files.createDirectory(temporary.resolve("storage")).toString());
        config.setProperty("laslog.work.storage.id", UUID.randomUUID().toString());
        var file = temporary.resolve("application.properties");
        try (var writer = Files.newBufferedWriter(file)) {
            config.store(writer, "Isolated distribution smoke fixture; never a runtime default");
        }
        var location = "--spring.config.additional-location=" + file.toUri();
        runReady(
                "executable",
                List.of(java(), "-jar", System.getProperty("laslog.distribution.jar"), location));
        byte[] thumbnail = verifiedThumbnail(avatarOwner);
        var bootRun =
                new ArrayList<String>(
                        windows() ? List.of("cmd.exe", "/c", "gradlew.bat") : List.of("./gradlew"));
        bootRun.addAll(
                List.of(
                        "bootRun",
                        "--offline",
                        "--no-daemon",
                        "--console=plain",
                        "-PlasSsoArtifactRepository="
                                + System.getProperty("laslog.distribution.repository"),
                        "--args=" + location));
        runReady("boot-run", bootRun);
        assertThat(verifiedThumbnail(avatarOwner)).isEqualTo(thumbnail);
        clockAdjustmentsAndRestart(location);
        runRefused(
                "missing-database",
                List.of(
                        java(),
                        "-jar",
                        System.getProperty("laslog.distribution.jar"),
                        "--server.port=0"));
        rejectConfiguration(
                location,
                "legacy-mode",
                "las.sso.client.session-mode=legacy",
                "LASLOG BFF only supports independent sessions");
        rejectConfiguration(
                location,
                "no-stream",
                "laslog.sso.revocation-sync.enabled=false",
                "LASLOG SSO derives revocation sync from the login registration");
        rejectConfiguration(
                location,
                "wrong-recipient",
                "laslog.sso.revocation-sync.recipient=another-rp",
                "LASLOG SSO derives revocation sync from the login registration");
        config.remove("laslog.sso.client-secret");
        try (var writer = Files.newBufferedWriter(file)) {
            config.store(writer, "Deliberately incomplete fixture");
        }
        assertThat(
                        runRefused(
                                "missing-enabled-bff-input",
                                List.of(
                                        java(),
                                        "-jar",
                                        System.getProperty("laslog.distribution.jar"),
                                        location)))
                .contains("Invalid LASLOG BFF configuration");
    }

    private void rejectConfiguration(String location, String label, String property, String reason)
            throws Exception {
        assertThat(
                        runRefused(
                                label,
                                List.of(
                                        java(),
                                        "-jar",
                                        System.getProperty("laslog.distribution.jar"),
                                        location,
                                        "--" + property)))
                .as(label)
                .contains(reason);
    }

    static final UUID LEDGER_ID = UUID.randomUUID();

    static String jdbc(String database) {
        return "jdbc:postgresql://"
                + POSTGRES.getHost()
                + ":"
                + POSTGRES.getMappedPort(5432)
                + "/"
                + database;
    }

    static void provisionLedger() throws Exception {
        try (var connection =
                DriverManager.getConnection(
                        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            connection.createStatement().execute("CREATE DATABASE independent_suppression");
            connection
                    .createStatement()
                    .execute(
                            "CREATE ROLE suppression_client LOGIN PASSWORD 'disposable-ledger-only'");
        }
        var schema =
                Files.readString(Path.of("../../tools/deletion-ledger/schema.sql"))
                        .replace(":'ledger_id'", "'" + LEDGER_ID + "'")
                        .replace(":\"ledger_role\"", "\"suppression_client\"");
        try (var connection =
                DriverManager.getConnection(
                        jdbc("independent_suppression"),
                        POSTGRES.getUsername(),
                        POSTGRES.getPassword())) {
            connection.createStatement().execute(schema);
        }
    }

    // Start the executable with the last schema that stored only a standard avatar.
    private static UUID seedStandardAvatar() throws Exception {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .target("78")
                .load()
                .migrate();
        var id = UUID.randomUUID();
        var image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        try (var connection = POSTGRES.createConnection("");
                var principal =
                        connection.prepareStatement(
                                "INSERT INTO laslog.platform_principals(principal_id,issuer,subject) VALUES (?, 'https://avatar.example', ?)");
                var profile =
                        connection.prepareStatement(
                                "INSERT INTO laslog.platform_profiles(principal_id,entered_at,member,revision) VALUES (?,now(),true,7)");
                var avatar =
                        connection.prepareStatement(
                                "INSERT INTO laslog.profile_avatars(principal_id,png) VALUES (?,?)")) {
            principal.setObject(1, id);
            principal.setObject(2, UUID.randomUUID());
            principal.executeUpdate();
            profile.setObject(1, id);
            profile.executeUpdate();
            avatar.setObject(1, id);
            avatar.setBytes(2, bytes.toByteArray());
            avatar.executeUpdate();
        }
        return id;
    }

    private static byte[] verifiedThumbnail(UUID id) throws Exception {
        try (var connection = POSTGRES.createConnection("");
                var query =
                        connection.prepareStatement(
                                "SELECT thumb_png, revision FROM laslog.profile_avatars JOIN laslog.platform_profiles USING (principal_id) WHERE principal_id=?")) {
            query.setObject(1, id);
            try (var row = query.executeQuery()) {
                assertThat(row.next()).isTrue();
                assertThat(row.getLong("revision")).isEqualTo(7);
                byte[] png = row.getBytes("thumb_png");
                assertThat(png).isNotNull();
                var thumbnail = ImageIO.read(new ByteArrayInputStream(png));
                assertThat(thumbnail.getWidth()).isEqualTo(64);
                assertThat(thumbnail.getHeight()).isEqualTo(64);
                return png;
            }
        }
    }

    static boolean windows() {
        return System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    static String java() {
        return Path.of(System.getProperty("java.home"), "bin", windows() ? "java.exe" : "java")
                .toString();
    }

    Process start(String label, List<String> command) throws Exception {
        var builder =
                new ProcessBuilder(command)
                        .redirectErrorStream(true)
                        .redirectOutput(output.resolve(label + ".log").toFile());
        builder.environment()
                .keySet()
                .removeIf(
                        key -> {
                            var name = key.toUpperCase(java.util.Locale.ROOT);
                            return name.startsWith("LASLOG_")
                                    || name.startsWith("LAS_SSO_")
                                    || name.startsWith("SPRING_")
                                    || name.equals("JAVA_TOOL_OPTIONS")
                                    || name.equals("JDK_JAVA_OPTIONS")
                                    || name.equals("_JAVA_OPTIONS")
                                    || name.equals("GRADLE_OPTS");
                        });
        // bootRun forks a second JVM; only the children trust the disposable loopback certificate.
        builder.environment()
                .put(
                        "JAVA_TOOL_OPTIONS",
                        "-Djavax.net.ssl.trustStore=\""
                                + temporary.resolve("issuer.p12")
                                + "\" -Djavax.net.ssl.trustStoreType=PKCS12 -Djavax.net.ssl.trustStorePassword="
                                + LoopbackTls.TRUST_PASSWORD);
        return builder.start();
    }

    void runReady(String label, List<String> command) throws Exception {
        var process = start(label, command);
        try {
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
            int port = 0;
            while (System.nanoTime() < deadline && process.isAlive()) {
                var log = Files.readString(output.resolve(label + ".log"));
                var matcher =
                        java.util.regex.Pattern.compile("Tomcat started on port (\\d+)")
                                .matcher(log);
                if (matcher.find() && log.contains("Started LasLogApplication")) {
                    port = Integer.parseInt(matcher.group(1));
                    break;
                }
                Thread.sleep(100);
            }
            assertThat(port)
                    .as("Started application; see %s", output.resolve(label + ".log"))
                    .isPositive();
            assertThat(get(port, "/actuator/health/readiness").statusCode()).isEqualTo(200);
            var session = get(port, "/api/auth/session");
            assertThat(session.statusCode()).isEqualTo(200);
            var snapshot =
                    tools.jackson.databind.json.JsonMapper.builder()
                            .build()
                            .readTree(session.body());
            assertThat(snapshot.get("authenticated").isBoolean()).isTrue();
            assertThat(snapshot.get("authenticated").booleanValue()).isFalse();
            assertThat(get(port, "/api/v1/entry-state").statusCode()).isEqualTo(401);
            assertThat(get(port, "/api/v1/admin/gateways").statusCode()).isEqualTo(401);
            assertThat(get(port, "/__fixture/login").statusCode()).isEqualTo(401);
            // Readiness alone does not mean this process has opened the protected reads.
            org.awaitility.Awaitility.await()
                    .atMost(Duration.ofSeconds(20))
                    .until(
                            () ->
                                    Files.readString(output.resolve(label + ".log"))
                                            .contains("Avatar reads ready"));
            int applicationPort = port;
            org.awaitility.Awaitility.await()
                    .atMost(Duration.ofSeconds(12))
                    .until(
                            () -> {
                                var authorization =
                                        get(applicationPort, "/oauth2/authorization/las-sso");
                                if (authorization.statusCode() == 503) return false;
                                assertThat(authorization.statusCode()).isEqualTo(302);
                                assertThat(
                                                URI.create(
                                                                authorization
                                                                        .headers()
                                                                        .firstValue("Location")
                                                                        .orElseThrow())
                                                        .getPath())
                                        .isEqualTo("/authorization");
                                return true;
                            });
        } finally {
            stop(process);
        }
    }

    void clockAdjustmentsAndRestart(String location) throws Exception {
        var offset = output.resolve("clock-offset.txt");
        Files.writeString(offset, "0");
        var command =
                List.of(
                        java(),
                        "-Dlaslog.fixture.offset=" + offset,
                        "-cp",
                        System.getProperty("laslog.distribution.fixture-classpath"),
                        "org.las.log.distribution.ClockSmokeApplication",
                        location);
        var process = start("clock-healthy", command);
        String previous;
        try {
            int port = awaitPort(process, "clock-healthy");
            assertThat(get(port, "/actuator/health/readiness").statusCode()).isEqualTo(200);
            try (var connection =
                    DriverManager.getConnection(
                            POSTGRES.getJdbcUrl(),
                            POSTGRES.getUsername(),
                            POSTGRES.getPassword())) {
                var row =
                        connection
                                .createStatement()
                                .executeQuery(
                                        "SELECT generation::text FROM laslog.gateway_time_generation");
                row.next();
                previous = row.getString(1);
            }
            for (String adjustment : List.of("1003", "2254", "-1003", "0")) {
                Files.writeString(offset, adjustment);
                assertThat(get(port, "/actuator/health/readiness").statusCode()).isEqualTo(200);
                assertThat(get(port, "/oauth2/authorization/las-sso").statusCode()).isEqualTo(302);
            }
        } finally {
            stop(process);
        }
        var restarted = start("clock-restarted", command);
        try {
            int port = awaitPort(restarted, "clock-restarted");
            assertThat(get(port, "/actuator/health/readiness").statusCode()).isEqualTo(200);
            assertThat(get(port, "/oauth2/authorization/las-sso").statusCode()).isEqualTo(302);
            try (var connection =
                    DriverManager.getConnection(
                            POSTGRES.getJdbcUrl(),
                            POSTGRES.getUsername(),
                            POSTGRES.getPassword())) {
                var row =
                        connection
                                .createStatement()
                                .executeQuery(
                                        "SELECT generation::text FROM laslog.gateway_time_generation");
                row.next();
                assertThat(row.getString(1)).isNotEqualTo(previous);
            }
        } finally {
            stop(restarted);
        }
    }

    int awaitPort(Process process, String label) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
        while (process.isAlive() && System.nanoTime() < deadline) {
            var log = Files.readString(output.resolve(label + ".log"));
            var match =
                    java.util.regex.Pattern.compile("Tomcat started on port (\\d+)").matcher(log);
            if (match.find() && log.contains("Started ClockSmokeApplication"))
                return Integer.parseInt(match.group(1));
            Thread.sleep(100);
        }
        throw new AssertionError(
                "Fixture application did not start: " + output.resolve(label + ".log"));
    }

    HttpResponse<String> get(int port, String path) throws Exception {
        return http.send(
                HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                        .timeout(Duration.ofSeconds(5))
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString());
    }

    String runRefused(String label, List<String> command) throws Exception {
        var process = start(label, command);
        try {
            assertThat(process.waitFor(90, TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isNotZero();
            var log = Files.readString(output.resolve(label + ".log"));
            assertThat(log)
                    .containsAnyOf("Application run failed", "APPLICATION FAILED TO START")
                    .doesNotContain("Started LasLogApplication");
            return log;
        } finally {
            stop(process);
        }
    }

    static void stop(Process process) throws Exception {
        var descendants = process.descendants().toList();
        for (int i = descendants.size() - 1; i >= 0; i--) descendants.get(i).destroy();
        process.destroy();
        if (!process.waitFor(15, TimeUnit.SECONDS)) process.destroyForcibly();
        for (var child : descendants) if (child.isAlive()) child.destroyForcibly();
    }
}
