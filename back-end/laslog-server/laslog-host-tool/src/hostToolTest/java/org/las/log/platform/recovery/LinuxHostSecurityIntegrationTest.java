package org.las.log.platform.recovery;

import static org.assertj.core.api.Assertions.*;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@Testcontainers(disabledWithoutDocker = true)
class LinuxHostSecurityIntegrationTest {
    @Container static final GenericContainer<?> LINUX = new GenericContainer<>(DockerImageName.parse("eclipse-temurin:21-jre"))
            .withCreateContainerCmdModifier(command -> command.getHostConfig().withCapAdd(com.github.dockerjava.api.model.Capability.LINUX_IMMUTABLE))
            .withCommand("sleep", "infinity");

    @BeforeAll static void setup() throws Exception {
        var core = Path.of(HostSecurity.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var probe = Path.of(LinuxHostProbe.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        LINUX.copyFileToContainer(MountableFile.forHostPath(core), "/fixture/main");
        LINUX.copyFileToContainer(MountableFile.forHostPath(probe), "/fixture/probe");
        for (String jar : System.getProperty("java.class.path").split(java.io.File.pathSeparator)) {
            if (jar.contains("jackson-") && jar.endsWith(".jar"))
                LINUX.copyFileToContainer(MountableFile.forHostPath(jar), "/fixture/libs/" + Path.of(jar).getFileName());
        }
        // Gradle workers may use an isolated classloader rather than publish dependency paths in java.class.path.
        for (Class<?> type : new Class<?>[]{tools.jackson.databind.json.JsonMapper.class, tools.jackson.core.JsonParser.class,
                com.fasterxml.jackson.annotation.JsonIgnore.class}) {
            Path jar = Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
            LINUX.copyFileToContainer(MountableFile.forHostPath(jar), "/fixture/libs/" + jar.getFileName());
        }
        assertSuccess(probe("root", "setup"), "LINUX_FIXTURE_READY");
    }

    @Test void rootAndIdentifiedRecoveryGroupAppendDurableReadbackReceipts() throws Exception {
        assertSuccess(probe("root", "append", path("protected")), "APPEND_VERIFIED|linux:uid=0");
        assertSuccess(probe("recovery-user", "append", path("protected")), "|recovery-user|linux-file:");
        var log = LINUX.execInContainer("cat", path("protected"));
        assertThat(log.getStdout()).contains("fixture 原生审计", "\"operator\":\"linux:uid=").doesNotContain("password", "cookie", "token");
        assertThat(log.getStdout().lines().count()).isEqualTo(2);
        assertSuccess(probe("recovery-user", "overwrite", path("protected")), "KERNEL_TRUNCATE_DENIED");
    }

    @Test void ordinaryAccountCannotAuthorizeEvenWithSameConfiguredLog() throws Exception {
        assertSuccess(probe("ordinary-user", "deny-authorize", path("protected")), "HOST_DENIED");
    }

    @Test void missingAppendOnlyUnsafePermissionsLinksAndPartialRecordsRefuseReceipts() throws Exception {
        for (String name : new String[]{"plain", "public", "symlink", "hardlink", "partial", "unowned", "missing"})
            assertSuccess(probe("recovery-user", "deny", path(name)), "HOST_DENIED");
    }

    @Test void concurrentNativeWritersProduceWholeIndependentRecords() throws Exception {
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> probe("recovery-user", "append", path("concurrent")));
            var second = executor.submit(() -> probe("recovery-user", "append", path("concurrent")));
            assertSuccess(first.get(20, java.util.concurrent.TimeUnit.SECONDS), "APPEND_VERIFIED");
            assertSuccess(second.get(20, java.util.concurrent.TimeUnit.SECONDS), "APPEND_VERIFIED");
        }
        var result = LINUX.execInContainer("cat", path("concurrent"));
        assertThat(result.getExitCode()).isZero();
        var events = result.getStdout().lines().map(line -> tools.jackson.databind.json.JsonMapper.builder().build().readTree(line)).toList();
        assertThat(events).hasSize(2);
        assertThat(events.getFirst().get("eventId").stringValue()).isNotEqualTo(events.getLast().get("eventId").stringValue());
        assertThat(events).allSatisfy(event -> assertThat(event.get("phase").stringValue()).isEqualTo("CLAIM_CONFIRM"));
    }

    @Test void identityIsKernelDerivedAndDoesNotTrustUserOrSudoEnvironment() throws Exception {
        var result = LINUX.execInContainer("/usr/sbin/runuser", "-u", "recovery-user", "--", "/usr/bin/env",
                "USER=root", "SUDO_USER=pretend-admin", "SUDO_UID=0", "java", "-cp", "/fixture/main:/fixture/probe:/fixture/libs/*",
                LinuxHostProbe.class.getName(), "authorize", path("protected"));
        assertSuccess(result, "|recovery-user");
        assertThat(result.getStdout()).doesNotContain("pretend-admin", "|root");
    }

    @Test void nativeCommandTimeoutAlsoBoundsReaderCleanup() throws Exception {
        assertSuccess(probe("root", "command"), "NATIVE_TIMEOUT_BOUNDED");
    }

    private static String path(String name) { return "/var/log/laslog-native-fixture/" + name + ".jsonl"; }
    private static org.testcontainers.containers.Container.ExecResult probe(String user, String... arguments) throws Exception {
        var command = new java.util.ArrayList<String>(java.util.List.of("/usr/sbin/runuser", "-u", user, "--", "java", "-cp",
                "/fixture/main:/fixture/probe:/fixture/libs/*", LinuxHostProbe.class.getName()));
        command.addAll(java.util.List.of(arguments));
        return LINUX.execInContainer(command.toArray(String[]::new));
    }
    private static void assertSuccess(org.testcontainers.containers.Container.ExecResult result, String text) {
        assertThat(result.getExitCode()).withFailMessage(result.getStderr() + result.getStdout()).isZero();
        assertThat(result.getStdout()).contains(text);
    }
}
