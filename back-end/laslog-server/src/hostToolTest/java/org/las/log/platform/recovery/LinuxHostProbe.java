package org.las.log.platform.recovery;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;

/** Native test process; only copied into an isolated Linux fixture, never a shipped tool. */
public final class LinuxHostProbe {
    public static void main(String[] args) throws Exception {
        if (args[0].equals("setup")) {
            NativeHostCommand.run(List.of("/usr/sbin/groupadd", "laslog-recovery"));
            NativeHostCommand.run(List.of("/usr/sbin/useradd", "-M", "-G", "laslog-recovery", "recovery-user"));
            NativeHostCommand.run(List.of("/usr/sbin/useradd", "-M", "ordinary-user"));
            Path directory = Path.of("/var/log/laslog-native-fixture");
            Files.createDirectory(directory);
            Files.setPosixFilePermissions(directory, java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
            for (String name : List.of("protected", "concurrent", "plain", "public", "partial", "unowned")) {
                Path file = directory.resolve(name + ".jsonl");
                Files.createFile(file);
                NativeHostCommand.run(List.of("/usr/bin/chown", "root:laslog-recovery", file.toString()));
                Files.setPosixFilePermissions(file, java.nio.file.attribute.PosixFilePermissions.fromString("rw-rw----"));
            }
            Files.writeString(directory.resolve("partial.jsonl"), "incomplete", StandardOpenOption.APPEND);
            Files.setPosixFilePermissions(directory.resolve("public.jsonl"), java.nio.file.attribute.PosixFilePermissions.fromString("rw-rw-rw-"));
            NativeHostCommand.run(List.of("/usr/bin/chown", "recovery-user:laslog-recovery", directory.resolve("unowned.jsonl").toString()));
            for (String name : List.of("protected", "concurrent", "public", "partial", "unowned")) {
                NativeHostCommand.run(List.of("/usr/bin/chattr", "+a", directory.resolve(name + ".jsonl").toString()));
            }
            Files.createSymbolicLink(directory.resolve("symlink.jsonl"), directory.resolve("protected.jsonl"));
            Files.createLink(directory.resolve("hardlink.jsonl"), directory.resolve("plain.jsonl"));
            System.out.println("LINUX_FIXTURE_READY");
            return;
        }
        if (args[0].equals("overwrite")) {
            try {
                Files.writeString(Path.of(args[1]), "overwrite", StandardOpenOption.TRUNCATE_EXISTING);
                throw new AssertionError("Kernel allowed truncation of protected audit");
            } catch (java.nio.file.FileSystemException expected) { System.out.println("KERNEL_TRUNCATE_DENIED"); }
            return;
        }
        if (args[0].equals("command")) {
            long start = System.nanoTime();
            try {
                NativeHostCommand.run(List.of("/usr/bin/sleep", "60"));
                throw new AssertionError("Native command timeout missing");
            } catch (IllegalStateException expected) {
                if (System.nanoTime() - start > java.util.concurrent.TimeUnit.SECONDS.toNanos(15)) throw new AssertionError("Unbounded native cleanup");
                System.out.println("NATIVE_TIMEOUT_BOUNDED");
            }
            return;
        }
        try {
            var host = new LinuxHostSecurity(args[1]);
            if (args[0].equals("deny-authorize")) throw new AssertionError("Unauthorized host identity accepted");
            if (args[0].equals("authorize")) { System.out.println(host.operator()); return; }
            var evidence = new HostSecurityAudit.Evidence(UUID.randomUUID(), UUID.randomUUID(), "CLAIM_CONFIRM",
                    host.operator(), "https://auth.example", UUID.randomUUID(), null, "fixture 原生审计");
            String receipt = host.append(evidence);
            if (args[0].equals("deny")) throw new AssertionError("Unsafe Linux audit accepted");
            if (!receipt.matches("linux-file:[0-9a-f-]{36}:[0-9a-f]{64}")) throw new AssertionError("Invalid native receipt");
            System.out.println("APPEND_VERIFIED|" + host.operator() + "|" + receipt);
        } catch (IllegalStateException expected) {
            if (!args[0].equals("deny") && !args[0].equals("deny-authorize")) throw expected;
            System.out.println("HOST_DENIED");
        }
    }
}
