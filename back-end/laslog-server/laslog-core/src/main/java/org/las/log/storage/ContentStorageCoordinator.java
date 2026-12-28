package org.las.log.storage;

import java.util.*;
import java.util.function.LongSupplier;
import org.las.log.api.*;

/** One shared exclusion boundary for every pin and physical-delete claim. */
public final class ContentStorageCoordinator {
    private record Key(UUID actor, String key) {}

    private final ContentStorageSettings properties;
    private final Map<UUID, Integer> actorUploads = new HashMap<>(), pins = new HashMap<>();
    private final Map<UUID, DownloadCounts> actorDownloads = new HashMap<>();
    private final TransferStats uploadStats = new TransferStats();
    private final TransferStats ordinaryStats = new TransferStats();
    private final TransferStats previewStats = new TransferStats();
    private int uploads, downloads, ordinaryDownloads;
    private final Map<Key, String> active = new HashMap<>();
    private final Set<UUID> writers = new HashSet<>(), deleting = new HashSet<>();
    private long reserved;
    private boolean unsafe;

    public ContentStorageCoordinator(ContentStorageSettings properties) {
        this.properties = properties;
    }

    public synchronized UploadPermit upload(
            UUID actor,
            String key,
            String fingerprint,
            UUID file,
            long bytes,
            LongSupplier usable) {
        requireSafe();
        if (deleting.contains(file)) unavailable();
        var identity = new Key(actor, key);
        String prior = active.get(identity);
        if (prior != null)
            throw new ApiException(
                    prior.equals(fingerprint)
                            ? ApiErrorCode.FILE_UPLOAD_IN_PROGRESS
                            : ApiErrorCode.IDEMPOTENCY_CONFLICT);
        int count = actorUploads.getOrDefault(actor, 0);
        if (count >= properties.upload().perActorConcurrent()) uploadStats.reject(false);
        if (uploads >= properties.upload().concurrent()) uploadStats.reject(true);
        requireSpace(bytes, usable);
        reserved += bytes;
        uploads++;
        active.put(identity, fingerprint);
        actorUploads.put(actor, count + 1);
        writers.add(file);
        return new UploadPermit(identity, file, bytes);
    }

    public final class UploadPermit implements AutoCloseable {
        private final Key key;
        private final UUID file;
        private final long bytes;
        private final long started = System.nanoTime();
        private boolean closed, completed;

        private UploadPermit(Key key, UUID file, long bytes) {
            this.key = key;
            this.file = file;
            this.bytes = bytes;
        }

        public void completed() {
            completed = true;
        }

        @Override
        public void close() {
            synchronized (ContentStorageCoordinator.this) {
                if (closed) return;
                closed = true;
                writers.remove(file);
                reserved -= bytes;
                active.remove(key);
                int count = actorUploads.get(key.actor()) - 1;
                if (count == 0) actorUploads.remove(key.actor());
                else actorUploads.put(key.actor(), count);
                uploads--;
                uploadStats.finish(0, System.nanoTime() - started, !completed);
            }
        }
    }

    synchronized void received(long bytes) {
        uploadStats.bytes += bytes;
    }

    public synchronized DownloadPermit download(UUID actor, ContentFileStore.FileReadLease lease) {
        requireSafe();
        Objects.requireNonNull(actor);
        boolean preview = lease instanceof ContentFileStore.VariantReadLease;
        var stats = preview ? previewStats : ordinaryStats;
        var limits = properties.download();
        var counts = actorDownloads.get(actor);
        if (counts != null
                && (counts.total >= limits.actorLimit()
                        || (!preview && counts.ordinary >= limits.actorOrdinaryLimit())))
            stats.reject(false);
        if (downloads >= limits.concurrent()
                || (!preview && ordinaryDownloads >= limits.ordinaryLimit())) stats.reject(true);
        if (counts == null) {
            counts = new DownloadCounts();
            actorDownloads.put(actor, counts);
        }
        counts.total++;
        downloads++;
        if (!preview) {
            counts.ordinary++;
            ordinaryDownloads++;
        }
        return new DownloadPermit(actor, preview);
    }

    public final class DownloadPermit implements AutoCloseable {
        private final UUID actor;
        private final boolean preview;
        private final long started = System.nanoTime();
        private long bytes;
        private boolean failed, closed;

        private DownloadPermit(UUID actor, boolean preview) {
            this.actor = actor;
            this.preview = preview;
        }

        public void read(long count) {
            bytes += count;
        }

        public void failed() {
            failed = true;
        }

        @Override
        public void close() {
            synchronized (ContentStorageCoordinator.this) {
                if (closed) return;
                closed = true;
                var counts = actorDownloads.get(actor);
                if (!preview) {
                    counts.ordinary--;
                    ordinaryDownloads--;
                }
                if (--counts.total == 0) actorDownloads.remove(actor);
                downloads--;
                (preview ? previewStats : ordinaryStats)
                        .finish(bytes, System.nanoTime() - started, failed);
            }
        }
    }

    private static final class DownloadCounts {
        int total, ordinary;
    }

    public record Transfer(
            int active,
            int limit,
            int principalLimit,
            long completed,
            long failed,
            long bytes,
            long elapsedNanos,
            long globalRejected,
            long principalRejected) {}

    public record Snapshot(
            int downloads,
            int downloadLimit,
            Transfer upload,
            Transfer ordinary,
            Transfer preview) {}

    public synchronized Snapshot snapshot() {
        var limits = properties.download();
        return new Snapshot(
                downloads,
                limits.concurrent(),
                uploadStats.snapshot(
                        uploads,
                        properties.upload().concurrent(),
                        properties.upload().perActorConcurrent()),
                ordinaryStats.snapshot(
                        ordinaryDownloads, limits.ordinaryLimit(), limits.actorOrdinaryLimit()),
                previewStats.snapshot(
                        downloads - ordinaryDownloads, limits.concurrent(), limits.actorLimit()));
    }

    private static final class TransferStats {
        long completed, failed, bytes, elapsedNanos, globalRejected, principalRejected;

        void finish(long bytes, long nanos, boolean failed) {
            if (failed) this.failed++;
            else completed++;
            this.bytes += bytes;
            elapsedNanos += nanos;
        }

        void reject(boolean global) {
            if (global) globalRejected++;
            else principalRejected++;
            throw new ApiException(ApiErrorCode.FILE_TRANSFER_BUSY);
        }

        Transfer snapshot(int active, int limit, int principalLimit) {
            return new Transfer(
                    active,
                    limit,
                    principalLimit,
                    completed,
                    failed,
                    bytes,
                    elapsedNanos,
                    globalRejected,
                    principalRejected);
        }
    }

    synchronized Claim reserveVariant(long bytes, LongSupplier usable) {
        requireSafe();
        requireSpace(bytes, usable);
        reserved += bytes;
        return () -> {
            synchronized (ContentStorageCoordinator.this) {
                reserved -= bytes;
            }
        };
    }

    private void requireSpace(long bytes, LongSupplier usable) {
        long available = usable.getAsLong();
        long minimum = properties.storage().minFreeBytes();
        if (bytes < 0
                || available < minimum
                || bytes > available - minimum
                || reserved > available - minimum - bytes) unavailable();
    }

    public synchronized void pin(UUID file) {
        requireSafe();
        if (deleting.contains(file)) unavailable();
        pins.merge(file, 1, Integer::sum);
    }

    public synchronized void unpin(UUID file) {
        Integer count = pins.get(file);
        if (count == null) throw new IllegalStateException("Unknown file pin");
        if (count == 1) pins.remove(file);
        else pins.put(file, count - 1);
    }

    @FunctionalInterface
    public interface Claim extends AutoCloseable {
        @Override
        void close();
    }

    public synchronized Claim claimDelete(UUID file) {
        requireSafe();
        if (pins.containsKey(file) || writers.contains(file) || !deleting.add(file)) return null;
        return () -> {
            synchronized (ContentStorageCoordinator.this) {
                deleting.remove(file);
            }
        };
    }

    public synchronized void unsafeClose() {
        unsafe = true;
    }

    public synchronized boolean safe() {
        return !unsafe;
    }

    public synchronized long reservedBytes() {
        return reserved;
    }

    private void requireSafe() {
        if (unsafe) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
}
