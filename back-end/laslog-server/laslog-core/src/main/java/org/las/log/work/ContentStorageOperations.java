package org.las.log.work;

import java.time.Instant;
import java.util.List;
import org.las.log.time.TimeAuthority;
import org.slf4j.LoggerFactory;

/** Aggregate-only provider for protected operations consumers. Does not resolve file identities. */
public final class ContentStorageOperations {
    public record Usage(
            Instant observedAt,
            long volumeBytes,
            long usableBytes,
            List<ContentFileMapper.Usage> originals,
            ContentFileMapper.Pending pending) {
        /** Private inventory totals; consumers need no catalog/persistence types. */
        public Inventory inventory() {
            long files = 0, bytes = 0;
            for (var group : originals) {
                files += group.files();
                bytes += group.bytes();
            }
            return new Inventory(files, bytes);
        }
    }

    public record Inventory(long files, long bytes) {}

    public record Snapshot(
            boolean ready,
            Usage usage,
            ContentStorageCoordinator.Snapshot transfers,
            ContentFileStore.Derivatives derivatives) {}

    private final ContentFileStore store;
    private final ContentFileMapper catalog;
    private final ContentStorageCoordinator coordinator;
    private final TimeAuthority time;
    private volatile Usage usage;

    public ContentStorageOperations(
            ContentFileStore store,
            ContentFileMapper catalog,
            ContentStorageCoordinator coordinator,
            TimeAuthority time) {
        this.store = store;
        this.catalog = catalog;
        this.coordinator = coordinator;
        this.time = time;
    }

    public Snapshot snapshot() {
        return new Snapshot(store.ready(), usage, coordinator.snapshot(), store.derivatives());
    }

    Usage currentUsage() {
        return store.ready() ? usage : null;
    }

    public void sample() {
        if (store.ready()) {
            long volume = store.totalSpace(), usable = store.usableSpace();
            var originals = List.copyOf(catalog.usage());
            var pending = catalog.pending();
            usage = new Usage(time.instant(), volume, usable, originals, pending);
        } else usage = null;
        var snapshot = snapshot();
        // The existing protected service log is the only telemetry sink; no management route.
        LoggerFactory.getLogger(ContentStorageOperations.class)
                .info(
                        "private_content_storage_snapshot ready={} usage={} transfers={} derivatives={}",
                        snapshot.ready(),
                        snapshot.usage(),
                        snapshot.transfers(),
                        snapshot.derivatives());
    }
}
