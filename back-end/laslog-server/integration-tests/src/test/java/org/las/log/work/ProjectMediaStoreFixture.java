package org.las.log.work;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import org.las.log.project.ProjectMediaStorage;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Exact scratch-volume adapter shared by the project owner regression cases. */
public record ProjectMediaStoreFixture(
        ContentFileStore store, ContentFileMaintenance maintenance, ProjectMediaStorage media) {
    public static ProjectMediaStoreFixture open(
            Path root,
            ContentFileMapper catalog,
            WorkFileMapper files,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        var tx = new TransactionTemplate(transactions);
        var registered = tx.execute(s -> catalog.storeId());
        var properties =
                new WorkProperties(
                        new WorkProperties.Storage(
                                root,
                                registered == null ? UUID.randomUUID() : registered,
                                0,
                                WorkProperties.VerificationMode.FULL),
                        new WorkProperties.Files(50_000_000),
                        new WorkProperties.Text(128, 2000, 100_000),
                        new WorkProperties.Transfer(Duration.ofMinutes(1), 4096),
                        new WorkProperties.Upload(4, 2),
                        new WorkProperties.Download(8, 6, 4, 2),
                        new WorkProperties.Cleanup(
                                Duration.ofMinutes(15), 100, Duration.ofHours(24)),
                        new WorkProperties.Http(1_572_864),
                        new WorkProperties.Uses(100),
                        new WorkProperties.Images(262_144));
        var coordinator = new ContentStorageCoordinator(properties);
        var store = new LocalContentFileStore(properties, coordinator, time, catalog::known);
        store.initialize(registered, registered == null);
        if (registered == null) tx.execute(s -> catalog.register(store.storeId()));
        store.markReady();
        var maintenance =
                new ContentFileMaintenance(files, catalog, store, properties, time, transactions);
        return new ProjectMediaStoreFixture(
                store,
                maintenance,
                new PrivateProjectMediaStorage(
                        store, coordinator, new WorkImageInspector(properties), maintenance));
    }

    public static Path object(Path root, UUID file) {
        return root.resolve("objects")
                .resolve(file.toString().substring(34))
                .resolve(file + ".bin");
    }
}
