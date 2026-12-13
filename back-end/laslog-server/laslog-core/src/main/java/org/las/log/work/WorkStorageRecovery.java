package org.las.log.work;

import java.io.*;
import java.util.*;
import org.las.log.api.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Runs only after suppression/retention; no repair invents a missing successful blob. */
public final class WorkStorageRecovery {
    private final ContentFileStore store;
    private final WorkMapper works;
    private final WorkFileMapper files;
    private final ContentFileMapper catalog;
    private final WorkImageReferences references;
    private final WorkProperties properties;
    private final TransactionTemplate tx;

    public WorkStorageRecovery(
            ContentFileStore store,
            WorkMapper works,
            WorkFileMapper files,
            ContentFileMapper catalog,
            WorkImageReferences references,
            WorkProperties properties,
            PlatformTransactionManager transactions) {
        this.store = store;
        this.works = works;
        this.files = files;
        this.catalog = catalog;
        this.references = references;
        this.properties = properties;
        tx = new TransactionTemplate(transactions);
    }

    public void reconcile() {
        if (!tx.execute(s -> catalog.consistent())) {
            store.fail();
            invalid();
        }
        try {
            var inventory = tx.execute(s -> files.active());
            var blobs = tx.execute(s -> catalog.active());
            UUID registered = tx.execute(s -> catalog.storeId());
            store.initialize(registered, blobs.isEmpty());
            if (registered == null)
                tx.executeWithoutResult(
                        s -> WorkCommands.required(catalog.register(store.storeId())));
            var totals = new HashMap<UUID, Long>();
            var inline = new HashMap<UUID, Set<UUID>>();
            byte[] buffer = new byte[properties.transfer().bufferBytes()];
            for (var file : inventory) {
                if (!store.storeId().equals(file.storeId())) invalid();
                totals.merge(file.workId(), file.size(), Math::addExact);
                if (file.uses().contains("INLINE_IMAGE")) {
                    inline.computeIfAbsent(file.workId(), ignored -> new HashSet<>())
                            .add(file.fileId());
                    if (file.imageMediaType() == null) invalid();
                }
                if (file.uses().contains("COVER") && file.imageMediaType() == null) invalid();
            }
            for (var file : blobs) {
                if (!store.storeId().equals(file.storeId())) invalid();
                try (var lease =
                                store.pinForVerification(
                                        file.fileId(), file.size(), file.sha256());
                        var input = lease.open()) {
                    if (properties.storage().verificationMode()
                            == WorkProperties.VerificationMode.FULL) {
                        var digest = ContentFileStore.sha();
                        long size = 0;
                        for (int n; (n = input.read(buffer)) >= 0; ) {
                            if (n == 0) continue;
                            size += n;
                            digest.update(buffer, 0, n);
                        }
                        if (size != file.size()
                                || !HexFormat.of().formatHex(digest.digest()).equals(file.sha256()))
                            invalid();
                    }
                }
            }
            for (var work : tx.execute(s -> works.all())) {
                if (work.fileBytes() != totals.getOrDefault(work.workId(), 0L)
                        || !references
                                .localImageIds(work.workId(), work.body())
                                .equals(inline.getOrDefault(work.workId(), Set.of()))) invalid();
            }
            store.markReady();
        } catch (IOException | RuntimeException failure) {
            store.fail();
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
}
