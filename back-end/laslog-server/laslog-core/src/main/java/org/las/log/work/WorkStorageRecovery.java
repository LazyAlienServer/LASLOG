package org.las.log.work;

import java.util.*;
import java.util.function.BooleanSupplier;
import org.las.log.api.*;
import org.las.log.project.ProjectMediaIntegrity;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.ContentStorageRecovery;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * After suppression/retention, before any writers start. Never keep a database transaction across
 * disk I/O.
 */
public final class WorkStorageRecovery {
    private static final int WORK_BATCH = 64;
    private final ContentFileStore store;
    private final ContentStorageRecovery storage;
    private final BooleanSupplier ownerCatalogsConsistent;
    private final WorkMapper works;
    private final WorkImageReferences references;
    private final ProjectMediaIntegrity projectMedia;
    private final TransactionTemplate tx;

    WorkStorageRecovery(
            ContentFileStore store,
            ContentStorageRecovery storage,
            BooleanSupplier ownerCatalogsConsistent,
            WorkMapper works,
            WorkImageReferences references,
            ProjectMediaIntegrity projectMedia,
            PlatformTransactionManager transactions) {
        this.store = store;
        this.storage = storage;
        this.ownerCatalogsConsistent = ownerCatalogsConsistent;
        this.works = works;
        this.references = references;
        this.projectMedia = projectMedia;
        tx = new TransactionTemplate(transactions);
    }

    public void reconcile() {
        storage.reconcile(
                ownerCatalogsConsistent,
                () -> {
                    verifyWorks();
                    projectMedia.verifyDocuments();
                });
    }

    private void verifyWorks() {
        UUID cursor = null;
        while (true) {
            UUID after = cursor;
            var page = tx.execute(s -> works.integrityPage(after, WORK_BATCH, store.storeId()));
            for (var work : page) {
                if (!work.valid()) invalid();
                var expected = references.localImageIds(work.workId(), work.body());
                if (work.inlineIds() == null) {
                    if (!expected.isEmpty()) invalid();
                } else {
                    var ids = work.inlineIds().split(",");
                    if (ids.length != expected.size()) invalid();
                    for (var id : ids) if (!expected.contains(UUID.fromString(id))) invalid();
                }
            }
            if (page.size() < WORK_BATCH) return;
            cursor = page.getLast().workId();
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
}
