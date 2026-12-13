package org.las.log.platform.profile;

import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;

/** Non-queuing, process-local admission for all avatar entrypoints. */
public final class AvatarBudget {
    private static final long DECODE = ProfileAvatar.MAX_DECODE_BYTES;
    private static final long UPLOAD =
            2L * ProfileAvatar.MAX_INPUT
                    + DECODE
                    + 4L * (ProfileAvatar.MAX_OUTPUT + ProfileAvatar.MAX_THUMB_OUTPUT);
    private final Semaphore database;
    private final Semaphore writes;
    private final int requestLimit,
            perActor,
            databaseLimit,
            writeLimit,
            uploadLimit,
            perActorUploads;
    private final long bufferBytes, decodeBytes, writeTimeoutMillis;
    private final HashMap<UUID, Counts> actors = new HashMap<>();
    private final LongAdder dbRejections = new LongAdder(), writeRejections = new LongAdder();
    private long requestRejections, uploadRejections, memoryRejections;
    private int inFlight, uploads;
    private long reservedBuffer, reservedDecode, peakBuffer, peakDecode;

    private volatile boolean open;

    boolean isOpen() {
        return open;
    }

    void openReads() {
        open = true;
    }

    void requireOpen() {
        if (!open) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    public AvatarBudget(
            int requestLimit,
            int perActor,
            int databaseLimit,
            int writeLimit,
            int uploadLimit,
            int perActorUploads,
            long bufferBytes,
            long decodeBytes,
            long writeTimeoutMillis) {
        if (requestLimit < 1
                || perActor < 1
                || databaseLimit < 1
                || writeLimit < 1
                || uploadLimit < 1
                || perActorUploads < 1
                || bufferBytes < UPLOAD
                || decodeBytes < DECODE
                || writeTimeoutMillis < 1
                || writeTimeoutMillis > 60000)
            throw new IllegalArgumentException("invalid avatar budget");
        this.requestLimit = requestLimit;
        this.perActor = perActor;
        this.uploadLimit = uploadLimit;
        this.perActorUploads = perActorUploads;
        this.databaseLimit = databaseLimit;
        this.writeLimit = writeLimit;
        this.bufferBytes = bufferBytes;
        this.decodeBytes = decodeBytes;
        this.writeTimeoutMillis = writeTimeoutMillis;
        database = new Semaphore(databaseLimit);
        writes = new Semaphore(writeLimit);
    }

    public Lease acquireRead(UUID actor, boolean thumbnail) {
        return acquire(
                actor,
                3L * (thumbnail ? ProfileAvatar.MAX_THUMB_OUTPUT : ProfileAvatar.MAX_OUTPUT),
                0,
                false);
    }

    Lease acquireCommand(UUID actor) {
        return acquire(actor, 0, 0, false);
    }

    Lease acquireUpload(UUID actor) {
        return acquire(actor, UPLOAD, DECODE, true);
    }

    Lease acquireBackfill() {
        return acquire(null, UPLOAD, DECODE, true);
    }

    private synchronized Lease acquire(UUID actor, long bytes, long decode, boolean upload) {
        Counts count = actors.get(actor);
        if (inFlight == requestLimit || count != null && count.requests == perActor) {
            requestRejections++;
            throw busy();
        }
        if (upload
                && (uploads == uploadLimit || count != null && count.uploads == perActorUploads)) {
            uploadRejections++;
            throw busy();
        }
        if (bytes > bufferBytes - reservedBuffer || decode > decodeBytes - reservedDecode) {
            memoryRejections++;
            throw busy();
        }
        if (count == null) {
            count = new Counts();
            actors.put(actor, count);
        }
        count.requests++;
        inFlight++;
        if (upload) {
            count.uploads++;
            uploads++;
        }
        reservedBuffer += bytes;
        reservedDecode += decode;
        peakBuffer = Math.max(peakBuffer, reservedBuffer);
        peakDecode = Math.max(peakDecode, reservedDecode);
        return new Lease(actor, bytes, decode, upload);
    }

    public synchronized Stats stats() {
        return new Stats(
                inFlight,
                uploads,
                databaseLimit - database.availablePermits(),
                writeLimit - writes.availablePermits(),
                reservedBuffer,
                reservedDecode,
                peakBuffer,
                peakDecode,
                requestRejections,
                uploadRejections,
                memoryRejections,
                dbRejections.sum(),
                writeRejections.sum());
    }

    public record Stats(
            int requests,
            int uploads,
            int database,
            int writes,
            long bufferBytes,
            long decodeBytes,
            long peakBufferBytes,
            long peakDecodeBytes,
            long requestRejected,
            long uploadRejected,
            long memoryRejected,
            long databaseRejected,
            long writeRejected) {}

    private static final class Counts {
        int requests, uploads;
    }

    private static ApiException busy() {
        return new ApiException(ApiErrorCode.FILE_TRANSFER_BUSY);
    }

    public final class Lease implements AutoCloseable {
        private final UUID actor;
        private final long bytes, decode;
        private final boolean upload;
        private final AtomicBoolean closed = new AtomicBoolean();
        private boolean writeHeld;

        private Lease(UUID actor, long bytes, long decode, boolean upload) {
            this.actor = actor;
            this.bytes = bytes;
            this.decode = decode;
            this.upload = upload;
        }

        public <T> T database(Supplier<T> operation) {
            if (!database.tryAcquire()) {
                dbRejections.increment();
                throw busy();
            }
            try {
                return operation.get();
            } finally {
                database.release();
            }
        }

        void beginWrite() {
            if (!writes.tryAcquire()) {
                writeRejections.increment();
                throw busy();
            }
            writeHeld = true;
        }

        long writeTimeoutMillis() {
            return writeTimeoutMillis;
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) return;
            if (writeHeld) writes.release();
            synchronized (AvatarBudget.this) {
                Counts count = actors.get(actor);
                if (--count.requests == 0) actors.remove(actor);
                if (upload) {
                    count.uploads--;
                    uploads--;
                }
                inFlight--;
                reservedBuffer -= bytes;
                reservedDecode -= decode;
            }
        }
    }
}
