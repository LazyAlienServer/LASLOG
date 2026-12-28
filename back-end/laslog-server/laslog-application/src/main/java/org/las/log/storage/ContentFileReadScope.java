package org.las.log.storage;

import jakarta.servlet.http.HttpServletRequest;
import java.io.*;
import java.time.Instant;
import java.util.*;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.las.log.time.TimeAuthority;

/** Synchronous request owner; child stream close never relinquishes the blob pin. */
public final class ContentFileReadScope implements AutoCloseable {
    public static final String ATTRIBUTE = ContentFileReadScope.class.getName();
    private final ContentStorageSettings properties;
    private final ContentStorageCoordinator coordinator;
    private final TimeAuthority time;
    private final Set<InputStream> handles = Collections.newSetFromMap(new IdentityHashMap<>());
    private ContentFileStore.FileReadLease lease;
    private ContentStorageCoordinator.DownloadPermit slot;
    private InputStream first;
    private TimeAuthority.Proof proof;
    private Instant deadline;
    private long started;
    private boolean closed, suppressRange;

    public ContentFileReadScope(
            ContentStorageSettings properties,
            ContentStorageCoordinator coordinator,
            TimeAuthority time) {
        this.properties = properties;
        this.coordinator = coordinator;
        this.time = time;
    }

    public synchronized void adopt(
            UUID principal,
            ContentFileStore.FileReadLease lease,
            TimeAuthority.Proof proof,
            Instant deadline) {
        try {
            if (this.lease != null || closed) throw new IllegalStateException("Read scope reused");
            slot = coordinator.download(principal, lease);
        } catch (RuntimeException error) {
            try {
                lease.close();
            } catch (IOException close) {
                coordinator.unsafeClose();
                error.addSuppressed(close);
            }
            throw error;
        }
        this.lease = lease;
        this.proof = proof;
        this.deadline = deadline;
        started = time.nanoTime();
    }

    public boolean derived() {
        return lease instanceof ContentFileStore.VariantReadLease;
    }

    public void requireRaster(String media) {
        if (!derived()
                && !ImageHeaderInspector.inspect(lease, properties.images().headerMaxBytes())
                        .mediaType()
                        .equals(media))
            throw new org.las.log.api.ApiException(
                    org.las.log.api.ApiErrorCode.IMAGE_NOT_DISPLAYABLE);
    }

    public OpenedContentFile response(String name, String originalMedia, ReadMode mode) {
        String media = originalMedia;
        boolean animated = false;
        if (lease instanceof ContentFileStore.VariantReadLease variant) {
            media = variant.mediaType();
            animated = variant.animatedSource();
            int dot = name.lastIndexOf('.');
            if (dot > 0) name = name.substring(0, dot);
            name += media.equals("image/png") ? ".png" : ".jpg";
        }
        return new OpenedContentFile(
                new PinnedContentFileResource(this, lease.fileId(), name, lease.length()),
                name,
                lease.length(),
                lease.sha256(),
                media,
                mode,
                animated);
    }

    public synchronized void failed() {
        if (slot != null) slot.failed();
    }

    public synchronized void narrow(Instant value) {
        if (value != null && (deadline == null || value.isBefore(deadline))) deadline = value;
    }

    public synchronized void preflight() throws IOException {
        if (first != null) throw new IllegalStateException("Already preflighted");
        first = controlled(lease.open());
    }

    synchronized InputStream open() throws IOException {
        check();
        if (first != null) {
            var stream = first;
            first = null;
            return stream;
        }
        return controlled(lease.open());
    }

    private InputStream controlled(InputStream input) {
        var stream =
                new FilterInputStream(input) {
                    private boolean ended;

                    @Override
                    public int read() throws IOException {
                        check();
                        int n = in.read();
                        check();
                        if (n >= 0) slot.read(1);
                        return n;
                    }

                    @Override
                    public int read(byte[] b, int o, int l) throws IOException {
                        check();
                        int n = in.read(b, o, l);
                        check();
                        if (n > 0) slot.read(n);
                        return n;
                    }

                    @Override
                    public long skip(long n) throws IOException {
                        check();
                        long skipped = in.skip(n);
                        check();
                        return skipped;
                    }

                    @Override
                    public void close() throws IOException {
                        synchronized (ContentFileReadScope.this) {
                            if (ended) return;
                            try {
                                in.close();
                                ended = true;
                                handles.remove(this);
                            } catch (IOException failure) {
                                coordinator.unsafeClose();
                                throw failure;
                            }
                        }
                    }
                };
        handles.add(stream);
        return stream;
    }

    private synchronized void check() throws IOException {
        if (closed) throw new IOException("Request ended");
        try {
            time.require(proof);
            if (deadline != null) time.before(deadline);
            if (time.nanoTime() - started >= properties.transfer().softTimeout().toNanos())
                throw new IOException("Transfer budget ended");
        } catch (org.las.log.api.ApiException invalid) {
            throw new IOException("Read authority ended", invalid);
        }
    }

    public synchronized void suppressRange(boolean value) {
        suppressRange = value;
    }

    public synchronized boolean suppressRange() {
        return suppressRange;
    }

    public static ContentFileReadScope current(HttpServletRequest request) {
        Object scope = request.getAttribute(ATTRIBUTE);
        if (!(scope instanceof ContentFileReadScope value))
            throw new IllegalStateException("Missing request read scope");
        return value;
    }

    @Override
    public synchronized void close() throws IOException {
        if (closed) return;
        closed = true;
        IOException failure = null;
        for (var handle : List.copyOf(handles))
            try {
                handle.close();
            } catch (IOException error) {
                failure = error;
            }
        if (failure == null && lease != null)
            try {
                lease.close();
            } catch (IOException error) {
                failure = error;
            }
        if (failure != null) {
            coordinator.unsafeClose();
            failed();
        }
        if (slot != null) slot.close();
        if (failure != null) throw failure;
    }
}
