package org.las.log.project;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.function.Function;
import org.las.log.storage.ContentFileMaintenance;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageCoordinator;
import org.las.log.storage.ImageHeaderInspector;

/** Uses the existing physical store, shared permits and post-commit derivative queue. */
public final class PrivateProjectMediaStorage implements ProjectMediaStorage {
    private final ContentFileStore store;
    private final ContentStorageCoordinator coordinator;
    private final ImageHeaderInspector inspector;
    private final ContentFileMaintenance maintenance;

    public PrivateProjectMediaStorage(
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            ImageHeaderInspector inspector,
            ContentFileMaintenance maintenance) {
        this.store = store;
        this.coordinator = coordinator;
        this.inspector = inspector;
        this.maintenance = maintenance;
    }

    @Override
    public <T> T upload(
            UUID actor,
            UUID key,
            String binding,
            long bytes,
            InputStream input,
            Function<Image, T> commit)
            throws IOException {
        UUID id = UUID.randomUUID();
        boolean committed = false;
        try (var permit =
                coordinator.upload(actor, key.toString(), binding, id, bytes, store::usableSpace)) {
            ContentFileStore.Stored stored;
            try (input) {
                stored = store.receive(id, bytes, input);
            }
            ImageHeaderInspector.ImageInfo info;
            boolean animated;
            try (var lease = store.pinRead(id, stored.size(), stored.sha256())) {
                info = inspector.inspect(lease);
                animated = inspector.mayAnimate(lease);
            }
            var result =
                    commit.apply(
                            new Image(
                                    id,
                                    store.storeId(),
                                    stored.size(),
                                    stored.sha256(),
                                    info.mediaType(),
                                    info.width(),
                                    info.height(),
                                    animated));
            committed = true;
            permit.completed();
            store.queueVariants(id, stored.size(), stored.sha256(), info.mediaType());
            return result;
        } finally {
            if (!committed) maintenance.discardUncommitted(id);
        }
    }
}
