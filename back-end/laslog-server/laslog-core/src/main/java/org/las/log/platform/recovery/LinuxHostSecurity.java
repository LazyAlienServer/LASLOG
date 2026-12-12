package org.las.log.platform.recovery;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** Linux token authorization and a root-provisioned, kernel append-only host security log. */
public final class LinuxHostSecurity implements HostSecurity {
    private static final LinkOption NO_LINKS = LinkOption.NOFOLLOW_LINKS;
    private final String operator;
    private final long effectiveUid;
    private final Long recoveryGid;
    private final Path logPath;
    private final JsonMapper json = JsonMapper.builder().build();

    public LinuxHostSecurity() {
        this(System.getenv("LASLOG_HOST_AUDIT_PATH"));
    }

    public LinuxHostSecurity(String configuredLogPath) {
        if (!"Linux".equals(System.getProperty("os.name"))) throw new IllegalStateException("Linux host adapter required");
        long realUid = number(command("id", "-ru"));
        effectiveUid = number(command("id", "-u"));
        String account = command("id", "-un");
        if (!account.matches("[A-Za-z0-9._-]{1,128}")) unavailable();
        recoveryGid = recoveryGroup();
        var groups = Arrays.stream(command("id", "-G").split("\\s+")).map(LinuxHostSecurity::number).toList();
        if (effectiveUid != 0 && (recoveryGid == null || !groups.contains(recoveryGid))) {
            throw new IllegalStateException("Host authorization required");
        }
        String loginUid;
        try { loginUid = Files.readString(Path.of("/proc/self/loginuid"), StandardCharsets.US_ASCII).strip(); }
        catch (IOException failure) { throw new IllegalStateException("Kernel login identity unavailable"); }
        number(loginUid); // UINT32_MAX is an explicit unset loginuid, never an invented initiating account.
        operator = "linux:uid=" + effectiveUid + ":ruid=" + realUid + ":loginuid=" + loginUid + "|" + account;
        if (configuredLogPath == null || !configuredLogPath.matches("/[A-Za-z0-9._/-]{1,1023}")) unavailable();
        logPath = Path.of(configuredLogPath);
        if (!logPath.isAbsolute() || !logPath.equals(logPath.normalize())) unavailable();
    }

    @Override public String operator() { return operator; }

    @Override public synchronized String append(Evidence evidence) {
        if (!operator.equals(evidence.operator())) throw new IllegalArgumentException("Host identity mismatch");
        UUID event = UUID.randomUUID();
        byte[] line = (json.writeValueAsString(Map.of("eventId", event.toString(), "occurredAt", Instant.now().toString(),
                "operationId", evidence.operationId().toString(), "claimId", evidence.claimId().toString(),
                "phase", evidence.phase(), "operator", operator, "issuer", evidence.issuer(),
                "subject", String.valueOf(evidence.subject()), "target", String.valueOf(evidence.target()),
                "reason", evidence.reason())) + "\n").getBytes(StandardCharsets.UTF_8);
        if (line.length > 32768) unavailable();
        try {
            var before = protectedLog();
            try (var writer = FileChannel.open(logPath, StandardOpenOption.WRITE, StandardOpenOption.APPEND, NO_LINKS);
                 var reader = FileChannel.open(logPath, StandardOpenOption.READ, NO_LINKS);
                 var lock = lock(writer)) {
                if (!lock.isValid()) unavailable();
                sameFile(before, protectedLog());
                long offset = writer.size();
                if (offset > 0) {
                    var last = ByteBuffer.allocate(1);
                    if (reader.read(last, offset - 1) != 1 || last.array()[0] != '\n') unavailable();
                }
                var data = ByteBuffer.wrap(line);
                while (data.hasRemaining()) writer.write(data);
                writer.force(true); // A submitted syslog message alone is not a durable audit receipt.
                var readback = ByteBuffer.allocate(line.length);
                while (readback.hasRemaining()) {
                    int count = reader.read(readback, offset + readback.position());
                    if (count <= 0) unavailable();
                }
                if (!Arrays.equals(line, readback.array())) unavailable();
                sameFile(before, protectedLog());
                if (writer.size() != reader.size()) unavailable();
                return "linux-file:" + event + ":" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(line));
            }
        } catch (IOException | java.security.GeneralSecurityException failure) {
            throw new IllegalStateException("Protected Linux audit unavailable");
        }
    }

    private static java.nio.channels.FileLock lock(FileChannel writer) throws IOException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            var lock = writer.tryLock();
            if (lock != null) return lock;
            try { Thread.sleep(25); }
            catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Linux audit lock interrupted");
            }
        }
        throw new IllegalStateException("Linux audit lock unavailable");
    }

    private Map<String, Object> protectedLog() throws IOException {
        protectedParents(logPath);
        var row = attributes(logPath);
        int mode = ((Number) row.get("mode")).intValue();
        if (!Files.isRegularFile(logPath, NO_LINKS) || ((Number) row.get("uid")).longValue() != 0
                || ((Number) row.get("nlink")).longValue() != 1) unavailable();
        int permissions = mode & 07777;
        boolean rootOnly = permissions == 0600 && effectiveUid == 0;
        boolean recovery = permissions == 0660 && recoveryGid != null && ((Number) row.get("gid")).longValue() == recoveryGid;
        if (!rootOnly && !recovery) unavailable();
        // GNU ls reports '+' for additional POSIX ACL grants; reject them rather than assume mode bits suffice.
        String aclMode = command("ls", "-ld", "--", logPath.toString()).split("\\s+", 2)[0];
        if (!aclMode.matches("-[rwx-]{9}\\.?")) unavailable();
        String flags = command("lsattr", "-d", "--", logPath.toString()).split("\\s+", 2)[0];
        if (!flags.matches("[A-Za-z-]+") || flags.indexOf('a') < 0 || flags.indexOf('i') >= 0) {
            throw new IllegalStateException("Linux recovery audit requires kernel append-only protection");
        }
        return row;
    }

    private static Long recoveryGroup() {
        try {
            Path file = Path.of("/etc/group");
            protectedParents(file);
            var row = attributes(file);
            if (!Files.isRegularFile(file, NO_LINKS) || ((Number) row.get("uid")).longValue() != 0
                    || (((Number) row.get("mode")).intValue() & 022) != 0 || Files.size(file) > 1048576) unavailable();
            List<String> entries = Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                    .filter(line -> line.startsWith("laslog-recovery:")).toList();
            if (entries.isEmpty()) return null;
            if (entries.size() != 1) unavailable();
            String[] fields = entries.getFirst().split(":", -1);
            if (fields.length != 4) unavailable();
            return number(fields[2]);
        } catch (IOException failure) { throw new IllegalStateException("Host recovery group unavailable"); }
    }

    private static String command(String name, String... arguments) {
        try {
            Path executable = Path.of("/usr/bin", name).toRealPath();
            protectedParents(executable);
            var row = attributes(executable);
            if (!Files.isRegularFile(executable, NO_LINKS) || ((Number) row.get("uid")).longValue() != 0
                    || (((Number) row.get("mode")).intValue() & 022) != 0) unavailable();
            var command = new java.util.ArrayList<String>();
            command.add(executable.toString());
            command.addAll(List.of(arguments));
            return NativeHostCommand.run(command);
        } catch (IOException failure) { throw new IllegalStateException("Native Linux host utilities unavailable"); }
    }

    private static void protectedParents(Path file) throws IOException {
        for (Path directory = file.getParent(); directory != null; directory = directory.getParent()) {
            var row = attributes(directory);
            if (!Files.isDirectory(directory, NO_LINKS) || ((Number) row.get("uid")).longValue() != 0
                    || (((Number) row.get("mode")).intValue() & 022) != 0) unavailable();
        }
    }

    private static Map<String, Object> attributes(Path path) throws IOException {
        return Files.readAttributes(path, "unix:uid,gid,mode,nlink,dev,ino", NO_LINKS);
    }

    private static void sameFile(Map<String, Object> before, Map<String, Object> after) {
        if (!Objects.equals(before.get("dev"), after.get("dev")) || !Objects.equals(before.get("ino"), after.get("ino"))) unavailable();
    }

    private static long number(String value) {
        if (!value.matches("[0-9]{1,10}")) { unavailable(); }
        long parsed = Long.parseLong(value);
        if (parsed > 4294967295L) unavailable();
        return parsed;
    }

    private static void unavailable() { throw new IllegalStateException("Protected host identity or audit configuration required"); }
}
