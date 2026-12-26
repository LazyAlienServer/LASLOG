package org.las.log.storage;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import org.las.log.api.*;
import org.las.log.time.TimeAuthority;

/** Operator-owned volume. Only generated UUID names ever reach a path operation. */
public final class LocalContentFileStore implements RecoverableContentFileStore {

    private final ContentStorageSettings properties;
    private final ContentStorageCoordinator coordinator;
    private final TimeAuthority time;
    private final LocalImageDerivation images;
    private static final int VARIANT_MAGIC = 0x4c495632; // LIV2, includes source animation
    private static final int SHA_BYTES = 32;
    static final int VARIANT_HEADER_BYTES = Integer.BYTES + SHA_BYTES * 2 + Long.BYTES + 1;
    private Path root;
    private FileChannel lockChannel;
    private FileLock writer;
    private volatile boolean ready;
    private volatile String failure = "NOT_INITIALIZED";

    public LocalContentFileStore(
            ContentStorageSettings properties,
            ContentStorageCoordinator coordinator,
            TimeAuthority time,
            Predicate<UUID> active) {
        this.properties = properties;
        this.coordinator = coordinator;
        this.time = time;
        images = new LocalImageDerivation(this, active);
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
        return volumeSpace(false);
    }

    public long totalSpace() {
        return volumeSpace(true);
    }

    private long volumeSpace(boolean total) {
        requireReady();
        try {
            var volume = Files.getFileStore(root);
            return total ? volume.getTotalSpace() : volume.getUsableSpace();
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
        } finally {
            coordinator.received(count);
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

    @Override
    public FileReadLease selectRead(
            UUID file, long size, String sha256, String media, Variant variant) {
        if (variant == null) return pinRead(file, size, sha256);
        if (media != null && !LocalImageDerivation.raster(media))
            throw new ApiException(ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
        requireReady();
        coordinator.pin(file);
        try {
            var metadata = variantMetadata(file, sha256, variant);
            if (metadata != null && (metadata.animated() || metadata.length() < size))
                return new LocalVariantLease(file, variant, metadata);
            var original = new LocalReadLease(file, size, sha256);
            ImageMotion motion;
            try (var input = original.open()) {
                motion = ImageMotion.read(input, size, properties.images().headerMaxBytes());
            }
            if (motion == ImageMotion.STILL) return original;
            if (motion == ImageMotion.UNSAFE)
                throw new ApiException(ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
            // The owner has authorized an existing original, but the cache is not ready.
            // Queue from committed inventory and fail closed instead of handing off the original.
            images.submit(file, size, sha256, media);
            throw new ApiException(
                    motion == ImageMotion.ANIMATED
                            ? ApiErrorCode.ANIMATED_PREVIEW_UNAVAILABLE
                            : ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        } catch (IOException failure) {
            coordinator.unpin(file);
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        } catch (RuntimeException failure) {
            coordinator.unpin(file);
            throw failure;
        }
    }

    int imageHeaderLimit() {
        return properties.images().headerMaxBytes();
    }

    @Override
    public void queueVariants(UUID file, long size, String sha256, String media) {
        if (ready()) images.submit(file, size, sha256, media);
    }

    @Override
    public synchronized Derivatives derivatives() {
        return images.snapshot(lastScanFiles, lastScanBytes);
    }

    @Override
    public void verifySize(UUID file, long length) throws IOException {
        if (writer == null) unavailable();
        if (attributes(object(file, false)).size() != length)
            throw new IOException("Object length mismatch");
    }

    private record VariantMetadata(long length, String hash, String media, boolean animated) {}

    long variantLength(UUID file, String sha256, Variant variant) {
        var metadata = variantMetadata(file, sha256, variant);
        return metadata == null ? 0 : metadata.length();
    }

    private VariantMetadata variantMetadata(UUID file, String sha256, Variant variant) {
        try {
            var path = object(file, false, "." + variant.suffix);
            long size = attributes(path).size();
            if (size <= VARIANT_HEADER_BYTES
                    || size > VARIANT_HEADER_BYTES + LocalImageDerivation.MAX_ENCODED) return null;
            try (var channel =
                    FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                var header = ByteBuffer.allocate(VARIANT_HEADER_BYTES);
                while (header.hasRemaining()) if (channel.read(header) < 0) return null;
                header.flip();
                if (header.getInt() != VARIANT_MAGIC) return null;
                var digest = new byte[SHA_BYTES];
                header.get(digest);
                if (!HexFormat.of().formatHex(digest).equals(sha256)) return null;
                header.get(digest);
                long length = header.getLong();
                byte format = header.get();
                if (length != size - VARIANT_HEADER_BYTES || format < 0 || format > 3) return null;
                return new VariantMetadata(
                        length,
                        HexFormat.of().formatHex(digest),
                        (format & 1) != 0 ? "image/png" : "image/jpeg",
                        (format & 2) != 0);
            }
        } catch (IOException unavailable) {
            // Cache loss/corruption does not change original readiness or authorization.
            return null;
        }
    }

    void publishVariant(
            UUID file,
            String sha256,
            Variant variant,
            boolean png,
            boolean animated,
            byte[] bytes,
            int size)
            throws IOException {
        requireReady();
        Path part = part(file, "." + variant.suffix + ".part");
        Path target = object(file, false, "." + variant.suffix);
        long length = VARIANT_HEADER_BYTES + (long) size;
        try (var reservation = coordinator.reserveVariant(length, this::usableSpace)) {
            Files.deleteIfExists(part);
            try {
                try (var output =
                        FileChannel.open(
                                part,
                                StandardOpenOption.CREATE_NEW,
                                StandardOpenOption.WRITE,
                                LinkOption.NOFOLLOW_LINKS)) {
                    privateFile(part);
                    var sha = ContentFileStore.sha();
                    sha.update(bytes, 0, size);
                    var header = ByteBuffer.allocate(VARIANT_HEADER_BYTES);
                    header.putInt(VARIANT_MAGIC)
                            .put(HexFormat.of().parseHex(sha256))
                            .put(sha.digest())
                            .putLong(size)
                            .put((byte) ((png ? 1 : 0) | (animated ? 2 : 0)))
                            .flip();
                    while (header.hasRemaining()) output.write(header);
                    var data = ByteBuffer.wrap(bytes, 0, size);
                    while (data.hasRemaining()) output.write(data);
                    output.force(true);
                }
                Files.move(
                        part,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                flush(target.getParent());
                flush(part.getParent());
            } finally {
                Files.deleteIfExists(part);
            }
        }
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

    private class LocalReadLease implements FileReadLease {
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

        Path path() throws IOException {
            return object(id, false);
        }

        long offset() {
            return 0;
        }

        public synchronized InputStream open() throws IOException {
            if (closed) throw new IOException("Read lease ended");
            Path path = path();
            regular(path);
            var channel =
                    FileChannel.open(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
            try {
                long offset = offset();
                if (channel.size() != length + offset)
                    throw new IOException("Object length mismatch");
                if (offset != 0) channel.position(offset);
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

    private final class LocalVariantLease extends LocalReadLease implements VariantReadLease {
        private final Variant variant;
        private final String media;
        private final boolean animated;

        LocalVariantLease(UUID file, Variant variant, VariantMetadata metadata) {
            super(file, metadata.length(), metadata.hash());
            this.variant = variant;
            media = metadata.media();
            animated = metadata.animated();
        }

        @Override
        Path path() throws IOException {
            return object(fileId(), false, "." + variant.suffix);
        }

        @Override
        long offset() {
            return VARIANT_HEADER_BYTES;
        }

        @Override
        public String mediaType() {
            return media;
        }

        @Override
        public boolean animatedSource() {
            return animated;
        }
    }

    public boolean delete(UUID file) throws IOException {
        try (var claim = coordinator.claimDelete(file)) {
            if (claim == null) return false;
            for (var variant : VARIANTS) {
                remove(part(file, "." + variant.suffix + ".part"), null);
                remove(object(file, false, "." + variant.suffix), null);
            }
            remove(part(file), null);
            remove(object(file, false), null);
            return true;
        }
    }

    private static boolean remove(Path path, Instant before) throws IOException {
        try {
            var current = attributes(path);
            if (before != null && !current.lastModifiedTime().toInstant().isBefore(before))
                return false;
            Files.delete(path);
            flush(path.getParent());
            return true;
        } catch (NoSuchFileException alreadyGone) {
            return false;
        }
    }

    private static final Variant[] VARIANTS = Variant.values();
    private static final int CANDIDATES = 256;
    private static final int DIRECTORIES_PER_PASS = 64;
    private static final int ENTRIES_PER_PASS = 4096;
    private static final long SCAN_NANOS = Duration.ofSeconds(5).toNanos();
    private static final java.util.regex.Pattern OBJECT_NAME =
            java.util.regex.Pattern.compile(
                    "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private int nextDirectory;
    private Path scanDirectory;
    private boolean stagingScan;
    private DirectoryStream<Path> scanStream;
    private Iterator<Path> scanEntries;
    private long scanFiles, scanBytes;
    private Long lastScanFiles, lastScanBytes;

    private record Orphan(UUID id, Path path, boolean staging) {}

    // Hold at most one directory cursor so a busy shard resumes after the last visited entry,
    // even on filesystems with unordered listings; each complete rotation starts a fresh view.
    @Override
    public synchronized int cleanupOrphans(
            Instant before, Function<List<UUID>, Set<UUID>> active, int maximum)
            throws IOException {
        if (!ready() || maximum <= 0) return 0;
        var candidates = new ArrayList<Orphan>(CANDIDATES);
        long started = System.nanoTime();
        int deleted = 0, directories = 0, entries = 0;
        try {
            while (entries < ENTRIES_PER_PASS && System.nanoTime() - started < SCAN_NANOS) {
                if (scanEntries == null || !scanEntries.hasNext()) {
                    closeOrphanCursor();
                    if (nextDirectory == 257) {
                        lastScanFiles = scanFiles;
                        lastScanBytes = scanBytes;
                        scanFiles = 0;
                        scanBytes = 0;
                        nextDirectory = 0;
                        break;
                    }
                    if (directories++ == DIRECTORIES_PER_PASS) break;
                    stagingScan = nextDirectory == 0;
                    scanDirectory =
                            stagingScan
                                    ? root.resolve("staging")
                                    : root.resolve("objects")
                                            .resolve(
                                                    HexFormat.of()
                                                            .toHexDigits(
                                                                    (byte) (nextDirectory - 1)));
                    nextDirectory++;
                    if (!stagingScan && Files.notExists(scanDirectory, LinkOption.NOFOLLOW_LINKS))
                        continue;
                    safeDirectory(scanDirectory);
                    scanStream = Files.newDirectoryStream(scanDirectory);
                    scanEntries = scanStream.iterator();
                    continue;
                }
                entries++;
                collect(scanEntries.next(), before, candidates);
                if (candidates.size() == CANDIDATES) {
                    deleted += prune(candidates, before, active, maximum - deleted);
                    candidates.clear();
                    if (deleted == maximum) return deleted;
                }
            }
            if (!candidates.isEmpty())
                deleted += prune(candidates, before, active, maximum - deleted);
            return deleted;
        } catch (DirectoryIteratorException failure) {
            throw failure.getCause();
        }
    }

    private void collect(Path path, Instant before, List<Orphan> candidates) throws IOException {
        String name = path.getFileName().toString();
        if (name.length() < 40 || !OBJECT_NAME.matcher(name).region(0, 36).matches()) return;
        String suffix = name.substring(36);
        boolean variant = suffix.equals(".thumb") || suffix.equals(".preview");
        if (stagingScan) {
            if (!suffix.equals(".part")
                    && !suffix.equals(".thumb.part")
                    && !suffix.equals(".preview.part")) return;
        } else if ((!variant && !suffix.equals(".bin"))
                || !name.regionMatches(34, scanDirectory.getFileName().toString(), 0, 2)) return;

        try {
            var attr = attributes(path);
            if (variant) {
                scanFiles++;
                scanBytes += attr.size();
            }
            if (attr.lastModifiedTime().toInstant().isBefore(before))
                candidates.add(
                        new Orphan(UUID.fromString(name.substring(0, 36)), path, stagingScan));
        } catch (NoSuchFileException changedDuringScan) {
            // An intent may have removed an entry already observed by the cursor.
        }
    }

    private int prune(
            List<Orphan> candidates,
            Instant before,
            Function<List<UUID>, Set<UUID>> active,
            int maximum)
            throws IOException {
        var catalogIds =
                candidates.stream()
                        .filter(item -> !item.staging())
                        .map(Orphan::id)
                        .distinct()
                        .toList();
        var retained = catalogIds.isEmpty() ? Set.<UUID>of() : active.apply(catalogIds);
        Map<UUID, ContentStorageCoordinator.Claim> claims = new HashMap<>();
        try {
            for (var item : candidates) {
                // A retained inventory object does not retain its expired staging files.
                if (claims.containsKey(item.id())
                        || (!item.staging() && retained.contains(item.id()))) continue;
                var claim = coordinator.claimDelete(item.id());
                if (claim != null) claims.put(item.id(), claim);
            }
            // Recheck in one query after the claims block any new upload/derivative or read pin.
            var possible =
                    catalogIds.stream()
                            .filter(id -> !retained.contains(id) && claims.containsKey(id))
                            .toList();
            var nowActive = possible.isEmpty() ? Set.<UUID>of() : active.apply(possible);
            int deleted = 0;
            for (var item : candidates) {
                if (claims.containsKey(item.id())
                        && (item.staging()
                                || (!retained.contains(item.id())
                                        && !nowActive.contains(item.id())))
                        && remove(item.path(), before)
                        && ++deleted == maximum) break;
            }
            return deleted;
        } finally {
            claims.values().forEach(ContentStorageCoordinator.Claim::close);
        }
    }

    private synchronized void closeOrphanCursor() throws IOException {
        scanEntries = null;
        if (scanStream != null) {
            var stream = scanStream;
            scanStream = null;
            stream.close();
        }
    }

    private Path part(UUID id) throws IOException {
        return part(id, ".part");
    }

    private Path part(UUID id, String suffix) throws IOException {
        var staging = root.resolve("staging");
        safeDirectory(staging);
        return staging.resolve(id + suffix);
    }

    private Path object(UUID id, boolean create) throws IOException {
        return object(id, create, ".bin");
    }

    private Path object(UUID id, boolean create, String suffix) throws IOException {
        var objects = root.resolve("objects");
        Path shard = objects.resolve(shard(id));
        safeDirectory(objects);
        if (create) directory(shard);
        else if (Files.exists(shard, LinkOption.NOFOLLOW_LINKS)) safeDirectory(shard);
        return shard.resolve(id + suffix);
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
        attributes(path);
    }

    private static BasicFileAttributes attributes(Path path) throws IOException {
        var attributes =
                Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile()) throw new IOException("Unsafe object");
        return attributes;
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
        images.close();
        try {
            closeOrphanCursor();
        } catch (IOException close) {
            coordinator.unsafeClose();
        } finally {
            releaseWriter();
        }
    }
}
