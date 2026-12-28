package org.las.log.storage;

import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;
import org.las.log.time.TimeAuthority;
import org.slf4j.LoggerFactory;

/** Aggregate-only provider for protected operations consumers. Does not resolve file identities. */
public final class ContentStorageOperations {
    public record Usage(
            Instant observedAt,
            long volumeBytes,
            long usableBytes,
            List<OriginalUsage> originals,
            Inventory pending) {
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

    public record OriginalUsage(String ownerKind, String contentKind, long files, long bytes) {}

    public record Inventory(long files, long bytes) {}

    public record Snapshot(
            boolean ready,
            Usage usage,
            ContentStorageCoordinator.Snapshot transfers,
            ContentFileStore.Derivatives derivatives) {}

    private final ContentFileStore store;
    private final ContentFileMapper catalog;
    private final Supplier<List<OriginalUsage>> originalUsage;
    private final ContentStorageCoordinator coordinator;
    private final TimeAuthority time;
    private volatile Usage usage;

    public ContentStorageOperations(
            ContentFileStore store,
            ContentFileMapper catalog,
            Supplier<List<OriginalUsage>> originalUsage,
            ContentStorageCoordinator coordinator,
            TimeAuthority time) {
        this.store = store;
        this.catalog = catalog;
        this.originalUsage = originalUsage;
        this.coordinator = coordinator;
        this.time = time;
    }

    public Snapshot snapshot() {
        return new Snapshot(store.ready(), usage, coordinator.snapshot(), store.derivatives());
    }

    public Usage currentUsage() {
        return store.ready() ? usage : null;
    }

    public void sample() {
        if (store.ready()) {
            long volume = store.totalSpace(), usable = store.usableSpace();
            var originals = List.copyOf(originalUsage.get());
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
