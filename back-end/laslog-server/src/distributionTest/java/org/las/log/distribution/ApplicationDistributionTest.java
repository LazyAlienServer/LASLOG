package org.las.log.distribution;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Runs the real distribution with disposable PG and explicit test-only configuration, never operator SSO. */
@Testcontainers
class ApplicationDistributionTest {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:18.4-alpine");
    final Path output = Path.of("build/distribution-smoke").toAbsolutePath();
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build();

    @Test void defaultExecutableAndBootRunStartFullConfiguredApplicationAndFailClosedWithoutInputs() throws Exception {
        Files.createDirectories(output);
        provisionLedger();
        var config = new Properties();
        try (var input = Files.newInputStream(Path.of("src/gatewayBrowserTest/resources/browser-native.properties"))) { config.load(input); }
        config.setProperty("spring.datasource.url", POSTGRES.getJdbcUrl());
        config.setProperty("spring.datasource.username", POSTGRES.getUsername());
        config.setProperty("spring.datasource.password", POSTGRES.getPassword());
        config.setProperty("server.port", "0");
        config.setProperty("server.forward-headers-strategy", "none");
        config.setProperty("laslog.bff.public-origin", "https://distribution.example");
        config.setProperty("laslog.gateway.binding.confirmation-origin", "https://distribution.example");
        config.setProperty("laslog.gateway.login.profile-base-uri", "https://profile.invalid/");
        config.setProperty("laslog.sso-access.enabled", "true");
        config.setProperty("laslog.sso-access.issuer", "https://auth.example");
        config.setProperty("laslog.sso-access.query-base-uri", "https://auth.example");
        config.setProperty("laslog.sso-access.client-id", "distribution-fixture");
        config.setProperty("laslog.sso-access.client-secret", "disposable-fixture-only");
        config.setProperty("laslog.server-deletion.enabled", "true");
        config.setProperty("laslog.server-deletion.ledger.id", LEDGER_ID.toString());
        config.setProperty("laslog.server-deletion.ledger.url", jdbc("independent_suppression"));
        config.setProperty("laslog.server-deletion.ledger.username", "suppression_client");
        config.setProperty("laslog.server-deletion.ledger.password", "disposable-ledger-only");
        config.setProperty("laslog.server-deletion.ledger.timeout-seconds", "2");
        config.setProperty("laslog.work.storage.root",Files.createTempDirectory("laslog-distribution-work-store-").toString());
        config.setProperty("laslog.work.storage.id",UUID.randomUUID().toString());
        var file = output.resolve("application.properties");
        try (var writer = Files.newBufferedWriter(file)) { config.store(writer, "Isolated distribution smoke fixture; never a runtime default"); }
        var location = "--spring.config.additional-location=" + file.toUri();
        runReady("executable", List.of(java(), "-jar", System.getProperty("laslog.distribution.jar"), location));
        var bootRun = new ArrayList<String>(windows() ? List.of("cmd.exe", "/c", "gradlew.bat") : List.of("./gradlew"));
        bootRun.addAll(List.of("bootRun", "--offline", "--no-daemon", "--console=plain",
                "-PlasSsoArtifactRepository=" + System.getProperty("laslog.distribution.repository"), "--args=" + location));
        runReady("boot-run", bootRun);
        clockFaultAndRestart(location);
        runRefused("missing-database", List.of(java(), "-jar", System.getProperty("laslog.distribution.jar"), "--server.port=0"));
        config.remove("laslog.bff.client-secret");
        try (var writer = Files.newBufferedWriter(file)) { config.store(writer, "Deliberately incomplete fixture"); }
        runRefused("missing-enabled-bff-input", List.of(java(), "-jar", System.getProperty("laslog.distribution.jar"), location));
    }

    static final UUID LEDGER_ID = UUID.randomUUID();
    static String jdbc(String database) { return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/" + database; }
    static void provisionLedger() throws Exception {
        try (var connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())) {
            connection.createStatement().execute("CREATE DATABASE independent_suppression");
            connection.createStatement().execute("CREATE ROLE suppression_client LOGIN PASSWORD 'disposable-ledger-only'");
        }
        var schema = Files.readString(Path.of("../../tools/deletion-ledger/schema.sql")).replace(":'ledger_id'", "'" + LEDGER_ID + "'").replace(":\"ledger_role\"", "\"suppression_client\"");
        try (var connection = DriverManager.getConnection(jdbc("independent_suppression"), POSTGRES.getUsername(), POSTGRES.getPassword())) { connection.createStatement().execute(schema); }
    }
    static boolean windows() { return System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win"); }
    static String java() { return Path.of(System.getProperty("java.home"), "bin", windows() ? "java.exe" : "java").toString(); }
    Process start(String label, List<String> command) throws Exception {
        var builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.resolve(label + ".log").toFile());
        builder.environment().keySet().removeIf(key -> {
            var name = key.toUpperCase(java.util.Locale.ROOT);
            return name.startsWith("LASLOG_") || name.startsWith("SPRING_") || name.equals("JAVA_TOOL_OPTIONS")
                    || name.equals("JDK_JAVA_OPTIONS") || name.equals("_JAVA_OPTIONS") || name.equals("GRADLE_OPTS");
        });
        return builder.start();
    }
    void runReady(String label, List<String> command) throws Exception {
        var process = start(label, command);
        try {
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
            int port = 0;
            while (System.nanoTime() < deadline && process.isAlive()) {
                var log = Files.readString(output.resolve(label + ".log"));
                var matcher = java.util.regex.Pattern.compile("Tomcat started on port (\\d+)").matcher(log);
                if (matcher.find() && log.contains("Started LasLogApplication")) { port = Integer.parseInt(matcher.group(1)); break; }
                Thread.sleep(100);
            }
            assertThat(port).as("Started application; see %s", output.resolve(label + ".log")).isPositive();
            assertThat(get(port, "/actuator/health/readiness").statusCode()).isEqualTo(200);
            var session = get(port, "/api/auth/session");
            assertThat(session.statusCode()).isEqualTo(200);
            var snapshot = tools.jackson.databind.json.JsonMapper.builder().build().readTree(session.body());
            assertThat(snapshot.get("authenticated").isBoolean()).isTrue();
            assertThat(snapshot.get("authenticated").booleanValue()).isFalse();
            assertThat(get(port, "/api/v1/entry-state").statusCode()).isEqualTo(401);
            assertThat(get(port, "/api/v1/admin/gateways").statusCode()).isEqualTo(401);
            assertThat(get(port, "/__fixture/login").statusCode()).isEqualTo(401);
        } finally { stop(process); }
    }
    void clockFaultAndRestart(String location) throws Exception {
        var offset=output.resolve("clock-offset.txt");Files.writeString(offset,"0");
        var command=List.of(java(),"-Dlaslog.fixture.offset="+offset,"-cp",System.getProperty("laslog.distribution.fixture-classpath"),"org.las.log.distribution.ClockSmokeApplication",location);
        var process=start("clock-healthy",command);
        String previous;
        try {
            int port=awaitPort(process,"clock-healthy");assertThat(get(port,"/actuator/health/readiness").statusCode()).isEqualTo(200);
            try(var connection=DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword())){
                var row=connection.createStatement().executeQuery("SELECT generation::text FROM laslog.gateway_time_generation");row.next();previous=row.getString(1);
            }
            Files.writeString(offset,"1003");
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);int status=200;
            while(status==200 && System.nanoTime()<deadline){status=get(port,"/actuator/health/readiness").statusCode();if(status==200)Thread.sleep(50);}
            assertThat(status).isEqualTo(503);assertThat(get(port,"/actuator/health/liveness").statusCode()).isEqualTo(200);
            Files.writeString(offset,"0");assertThat(get(port,"/actuator/health/readiness").statusCode()).isEqualTo(503);
        }finally{stop(process);}
        var restarted=start("clock-restarted",command);
        try {
            int port=awaitPort(restarted,"clock-restarted");assertThat(get(port,"/actuator/health/readiness").statusCode()).isEqualTo(200);
            try(var connection=DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword())){
                var row=connection.createStatement().executeQuery("SELECT generation::text FROM laslog.gateway_time_generation");row.next();assertThat(row.getString(1)).isNotEqualTo(previous);
            }
        }finally{stop(restarted);}
    }
    int awaitPort(Process process,String label) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);
        while(process.isAlive() && System.nanoTime()<deadline){var log=Files.readString(output.resolve(label+".log"));var match=java.util.regex.Pattern.compile("Tomcat started on port (\\d+)").matcher(log);if(match.find() && log.contains("Started ClockSmokeApplication"))return Integer.parseInt(match.group(1));Thread.sleep(100);}
        throw new AssertionError("Fixture application did not start: "+output.resolve(label+".log"));
    }
    HttpResponse<String> get(int port, String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }
    void runRefused(String label, List<String> command) throws Exception {
        var process = start(label, command);
        try {
            assertThat(process.waitFor(90, TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isNotZero();
            var log = Files.readString(output.resolve(label + ".log"));
            assertThat(log).containsAnyOf("Application run failed", "APPLICATION FAILED TO START").doesNotContain("Started LasLogApplication");
        } finally { stop(process); }
    }
    static void stop(Process process) throws Exception {
        var descendants = process.descendants().toList();
        for (int i = descendants.size() - 1; i >= 0; i--) descendants.get(i).destroy();
        process.destroy();
        if (!process.waitFor(15, TimeUnit.SECONDS)) process.destroyForcibly();
        for (var child : descendants) if (child.isAlive()) child.destroyForcibly();
    }
}
