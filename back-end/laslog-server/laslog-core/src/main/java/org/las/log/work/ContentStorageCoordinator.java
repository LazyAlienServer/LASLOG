package org.las.log.work;

import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.function.LongSupplier;
import org.las.log.api.*;

/** One shared exclusion boundary for every pin and physical-delete claim. */
public final class ContentStorageCoordinator {
    private record Key(UUID actor, String key) {}

    private final WorkProperties properties;
    private final Semaphore uploads, downloads;
    private final Map<UUID, Integer> actorUploads = new HashMap<>(), pins = new HashMap<>();
    private final Map<Key, String> active = new HashMap<>();
    private final Set<UUID> writers = new HashSet<>(), deleting = new HashSet<>();
    private long reserved;
    private boolean unsafe;

    public ContentStorageCoordinator(WorkProperties properties) {
        this.properties = properties;
        uploads = new Semaphore(properties.upload().concurrent());
        downloads = new Semaphore(properties.download().concurrent());
    }

    public synchronized UploadPermit upload(
            UUID actor,
            String key,
            String fingerprint,
            UUID file,
            long bytes,
            LongSupplier usable) {
        requireSafe();
        var identity = new Key(actor, key);
        String prior = active.get(identity);
        if (prior != null)
            throw new ApiException(
                    prior.equals(fingerprint)
                            ? ApiErrorCode.FILE_UPLOAD_IN_PROGRESS
                            : ApiErrorCode.IDEMPOTENCY_CONFLICT);
        int count = actorUploads.getOrDefault(actor, 0);
        if (count >= properties.upload().perActorConcurrent() || !uploads.tryAcquire()) busy();
        try {
            long available = usable.getAsLong();
            if (bytes < 0
                    || reserved > Long.MAX_VALUE - bytes
                    || available < properties.storage().minFreeBytes()
                    || bytes > available - properties.storage().minFreeBytes()
                    || reserved > available - properties.storage().minFreeBytes() - bytes)
                unavailable();
            reserved += bytes;
            active.put(identity, fingerprint);
            actorUploads.put(actor, count + 1);
            writers.add(file);
            return new UploadPermit(identity, file, bytes);
        } catch (RuntimeException failure) {
            uploads.release();
            throw failure;
        }
    }

    public final class UploadPermit implements AutoCloseable {
        private final Key key;
        private final UUID file;
        private final long bytes;
        private boolean closed;

        private UploadPermit(Key key, UUID file, long bytes) {
            this.key = key;
            this.file = file;
            this.bytes = bytes;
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
                uploads.release();
            }
        }
    }

    public synchronized AutoCloseable download() {
        requireSafe();
        if (!downloads.tryAcquire()) busy();
        return new AutoCloseable() {
            private boolean closed;

            public void close() {
                synchronized (ContentStorageCoordinator.this) {
                    if (!closed) {
                        closed = true;
                        downloads.release();
                    }
                }
            }
        };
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

    public synchronized AutoCloseable claimDelete(UUID file) {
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

    private static void busy() {
        throw new ApiException(ApiErrorCode.FILE_TRANSFER_BUSY);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
}
