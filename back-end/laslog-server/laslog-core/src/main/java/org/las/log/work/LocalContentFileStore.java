package org.las.log.work;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.time.TimeAuthority;

/** Operator-owned volume. Only generated UUID names ever reach a path operation. */
final class LocalContentFileStore implements RecoverableContentFileStore {

    private final WorkProperties properties;
    private final ContentStorageCoordinator coordinator;
    private final TimeAuthority time;
    private Path root;
    private FileChannel lockChannel;
    private FileLock writer;
    private volatile boolean ready;
    private volatile String failure = "NOT_INITIALIZED";

    LocalContentFileStore(
            WorkProperties properties, ContentStorageCoordinator coordinator, TimeAuthority time) {
        this.properties = properties;
        this.coordinator = coordinator;
        this.time = time;
    }

    public synchronized void initialize(UUID registered, boolean emptyInventory) {
        if (writer != null) return;
        try {
            root = properties.storage().root();
            if (root == null || !root.isAbsolute() || properties.storage().id() == null)
                throw new IOException("Missing storage configuration");
            root = root.normalize();
            safeDirectory(root);
            lockChannel =
                    FileChannel.open(
                            root.resolve(".writer.lock"),
                            StandardOpenOption.CREATE,
                            StandardOpenOption.WRITE,
                            LinkOption.NOFOLLOW_LINKS);
            privateFile(root.resolve(".writer.lock"));
            writer = lockChannel.tryLock();
            if (writer == null) throw new IOException("Writer unavailable");
            Path marker = root.resolve(".laslog-store-id");
            if (!Files.exists(marker, LinkOption.NOFOLLOW_LINKS)) {
                boolean empty = true;
                try (var entries = Files.newDirectoryStream(root)) {
                    for (Path entry : entries)
                        if (!entry.getFileName().toString().equals(".writer.lock")) {
                            empty = false;
                            break;
                        }
                }
                if (!empty || registered != null || !emptyInventory)
                    throw new IOException("Existing store missing identity");
                byte[] bytes =
                        (properties.storage().id() + "\n")
                                .getBytes(java.nio.charset.StandardCharsets.US_ASCII);
                try (var channel =
                        FileChannel.open(
                                marker,
                                StandardOpenOption.CREATE_NEW,
                                StandardOpenOption.WRITE,
                                LinkOption.NOFOLLOW_LINKS)) {
                    privateFile(marker);
                    var data = ByteBuffer.wrap(bytes);
                    while (data.hasRemaining()) channel.write(data);
                    channel.force(true);
                }
                flush(root);
            }
            regular(marker);
            if (Files.size(marker) > 64
                    || !Files.readString(marker, java.nio.charset.StandardCharsets.US_ASCII)
                            .equals(properties.storage().id() + "\n"))
                throw new IOException("Storage identity mismatch");
            if (registered == null) {
                if (!emptyVolume() || !emptyInventory)
                    throw new IOException("Unregistered populated store");
            } else if (!registered.equals(properties.storage().id()))
                throw new IOException("Database storage identity mismatch");
            directory(root.resolve("staging"));
            directory(root.resolve("objects"));
            failure = "VERIFYING";
        } catch (IOException | RuntimeException error) {
            failure = "STORAGE_INITIALIZATION_FAILED";
            releaseWriter();
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
    }

    private boolean emptyVolume() throws IOException {
        try (var entries = Files.newDirectoryStream(root)) {
            for (Path entry : entries) {
                String name = entry.getFileName().toString();
                if (name.equals(".writer.lock") || name.equals(".laslog-store-id")) continue;
                if (!name.equals("objects") && !name.equals("staging")) return false;
                safeDirectory(entry);
                try (var children = Files.newDirectoryStream(entry)) {
                    if (children.iterator().hasNext()) return false;
                }
            }
        }
        return true;
    }

    public void markReady() {
        if (writer == null || !coordinator.safe()) unavailable();
        ready = true;
        failure = "NONE";
    }

    public void fail() {
        ready = false;
        failure = "INTEGRITY_FAILED";
    }

    public boolean ready() {
        return ready && coordinator.safe() && writer != null && writer.isValid();
    }

    public String failure() {
        return coordinator.safe() ? failure : "UNSAFE_CLOSE";
    }

    public void requireReady() {
        if (!ready()) unavailable();
    }

    public UUID storeId() {
        return properties.storage().id();
    }

    public long usableSpace() {
        requireReady();
        try {
            return Files.getFileStore(root).getUsableSpace();
        } catch (IOException e) {
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
    }

    public Stored receive(UUID file, long declared, InputStream source) throws IOException {
        requireReady();
        Path part = part(file);
        long started = time.nanoTime();
        var proof = time.proof();
        var digest = ContentFileStore.sha();
        long count = 0;
        byte[] buffer = new byte[properties.transfer().bufferBytes()];
        try (var output =
                FileChannel.open(
                        part,
                        StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE,
                        LinkOption.NOFOLLOW_LINKS)) {
            privateFile(part);
            var bytes = ByteBuffer.wrap(buffer);
            while (true) {
                time.require(proof);
                if (time.nanoTime() - started >= properties.transfer().softTimeout().toNanos())
                    throw new IOException("Transfer budget ended");
                int maximum = (int) Math.min(buffer.length, declared - count + 1);
                int n = source.read(buffer, 0, maximum);
                time.require(proof);
                if (time.nanoTime() - started >= properties.transfer().softTimeout().toNanos())
                    throw new IOException("Transfer budget ended");
                if (n < 0) break;
                if (n == 0) continue;
                count += n;
                if (count > declared) throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
                digest.update(buffer, 0, n);
                bytes.clear().limit(n);
                while (bytes.hasRemaining()) output.write(bytes);
            }
            if (count != declared) throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
            output.force(true);
        }
        Path finalFile = object(file, true);
        if (Files.exists(finalFile, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Object already exists");
        Files.move(part, finalFile, StandardCopyOption.ATOMIC_MOVE);
        flush(finalFile.getParent());
        flush(part.getParent());
        return new Stored(file, count, HexFormat.of().formatHex(digest.digest()));
    }

    public FileReadLease pinRead(UUID file, long expectedLength, String expectedSha256) {
        requireReady();
        return pin(file, expectedLength, expectedSha256);
    }

    public FileReadLease pinForVerification(UUID file, long expectedLength, String expectedSha256) {
        if (writer == null) unavailable();
        return pin(file, expectedLength, expectedSha256);
    }

    private FileReadLease pin(UUID file, long length, String hash) {
        coordinator.pin(file);
        try {
            return new LocalReadLease(file, length, hash);
        } catch (RuntimeException failure) {
            coordinator.unpin(file);
            throw failure;
        }
    }

    private final class LocalReadLease implements FileReadLease {
        private final UUID id;
        private final long length;
        private final String hash;
        private final Set<InputStream> opened = Collections.newSetFromMap(new IdentityHashMap<>());
        private boolean closed;

        private LocalReadLease(UUID id, long length, String hash) {
            this.id = id;
            this.length = length;
            this.hash = hash;
        }

        public UUID fileId() {
            return id;
        }

        public long length() {
            return length;
        }

        public String sha256() {
            return hash;
        }

        public synchronized InputStream open() throws IOException {
            if (closed) throw new IOException("Read lease ended");
            Path path = object(id, false);
            regular(path);
            var channel =
                    FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
            try {
                if (channel.size() != length) throw new IOException("Object length mismatch");
                var wrapped =
                        new FilterInputStream(Channels.newInputStream(channel)) {
                            private boolean ended;

                            @Override
                            public void close() throws IOException {
                                synchronized (LocalReadLease.this) {
                                    if (ended) return;
                                    try {
                                        super.close();
                                        ended = true;
                                        opened.remove(this);
                                    } catch (IOException failure) {
                                        coordinator.unsafeClose();
                                        throw failure;
                                    }
                                }
                            }
                        };
                opened.add(wrapped);
                return wrapped;
            } catch (IOException failure) {
                try {
                    channel.close();
                } catch (IOException close) {
                    coordinator.unsafeClose();
                    failure.addSuppressed(close);
                }
                throw failure;
            }
        }

        public synchronized void close() throws IOException {
            if (closed) return;
            IOException failure = null;
            for (var input : List.copyOf(opened))
                try {
                    input.close();
                } catch (IOException e) {
                    failure = e;
                }
            if (failure != null) {
                coordinator.unsafeClose();
                throw failure;
            }
            closed = true;
            coordinator.unpin(id);
        }
    }

    public boolean delete(UUID file) throws IOException {
        return delete(file, null);
    }

    private boolean delete(UUID file, Function<List<UUID>, Set<UUID>> active) throws IOException {
        try (var claim = coordinator.claimDelete(file)) {
            if (claim == null) return false;
            // A writer could have committed after the candidate scan but before this claim.
            if (active != null && active.apply(List.of(file)).contains(file)) return false;
            for (Path path : List.of(part(file), object(file, false))) {
                if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                    regular(path);
                    Files.delete(path);
                    flush(path.getParent());
                }
            }
            return true;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Delete failed", e);
        }
    }

    private static final int CANDIDATES = 256;
    private static final int SHARDS_PER_PASS = 8;
    private static final java.util.regex.Pattern OBJECT_NAME =
            java.util.regex.Pattern.compile(
                    "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private int nextShard;

    // Rotate directories rather than keeping an open DirectoryStream across maintenance runs.
    @Override
    public synchronized int cleanupOrphans(
            Instant before, Function<List<UUID>, Set<UUID>> active, int maximum)
            throws IOException {
        if (!ready() || maximum <= 0) return 0;
        var candidates = new ArrayList<UUID>(CANDIDATES);
        Path objects = root.resolve("objects");
        safeDirectory(objects);
        int deleted = scan(root.resolve("staging"), ".part", before, candidates, active, maximum);
        for (int i = 0; i < SHARDS_PER_PASS && deleted < maximum; i++) {
            var directory = objects.resolve(HexFormat.of().toHexDigits((byte) nextShard));
            nextShard = (nextShard + 1) & 255;
            if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) continue;
            deleted += scan(directory, ".bin", before, candidates, active, maximum - deleted);
        }
        return deleted;
    }

    private int scan(
            Path directory,
            String suffix,
            Instant before,
            List<UUID> candidates,
            Function<List<UUID>, Set<UUID>> active,
            int maximum)
            throws IOException {
        safeDirectory(directory);
        int deleted = 0;
        try (var entries = Files.newDirectoryStream(directory)) {
            for (Path path : entries) {
                String name = path.getFileName().toString();
                if (name.length() != 36 + suffix.length()
                        || !name.endsWith(suffix)
                        || !OBJECT_NAME.matcher(name).region(0, 36).matches()) continue;
                UUID id = UUID.fromString(name.substring(0, 36));
                if (suffix.equals(".bin") && !directory.getFileName().toString().equals(shard(id)))
                    continue;
                regular(path);
                if (!Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS)
                        .toInstant()
                        .isBefore(before)) continue;
                candidates.add(id);
                if (candidates.size() == CANDIDATES) {
                    deleted += prune(candidates, active, maximum - deleted);
                    if (deleted >= maximum) return deleted;
                }
            }
        }
        if (!candidates.isEmpty()) deleted += prune(candidates, active, maximum - deleted);
        return deleted;
    }

    private int prune(List<UUID> candidates, Function<List<UUID>, Set<UUID>> active, int maximum)
            throws IOException {
        var retained = active.apply(candidates);
        int deleted = 0;
        for (UUID id : candidates) {
            if (!retained.contains(id) && delete(id, active)) deleted++;
            if (deleted == maximum) break;
        }
        candidates.clear();
        return deleted;
    }

    private Path part(UUID id) throws IOException {
        safeDirectory(root.resolve("staging"));
        return root.resolve("staging").resolve(id + ".part");
    }

    private Path object(UUID id, boolean create) throws IOException {
        Path shard = root.resolve("objects").resolve(shard(id));
        safeDirectory(root.resolve("objects"));
        if (create) directory(shard);
        else if (Files.exists(shard, LinkOption.NOFOLLOW_LINKS)) safeDirectory(shard);
        return shard.resolve(id + ".bin");
    }

    private static String shard(UUID id) {
        String hex = id.toString();
        return hex.substring(hex.length() - 2);
    }

    private void safeDirectory(Path path) throws IOException {
        Path absolute = path.toAbsolutePath().normalize();
        for (Path current = absolute; current != null; current = current.getParent())
            if (Files.isSymbolicLink(current)) throw new IOException("Unsafe directory");
        if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Missing private directory");
        if (!absolute.equals(absolute.toRealPath()))
            throw new IOException("Linked private directory");
    }

    private void directory(Path path) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(path);
            if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null)
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"));
        }
        safeDirectory(path);
    }

    private static void regular(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(path))
            throw new IOException("Unsafe object");
    }

    private static void privateFile(Path path) throws IOException {
        if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null)
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
    }

    private static void flush(Path directory) {
        try (var channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException | UnsupportedOperationException unsupported) {
            /* Some platforms cannot force directories; process recovery only. */
        }
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }

    private synchronized void releaseWriter() {
        ready = false;
        try {
            if (writer != null) writer.close();
        } catch (IOException e) {
            coordinator.unsafeClose();
        } finally {
            writer = null;
        }
        try {
            if (lockChannel != null) lockChannel.close();
        } catch (IOException e) {
            coordinator.unsafeClose();
        } finally {
            lockChannel = null;
        }
    }

    @Override
    public void close() {
        releaseWriter();
    }
}
