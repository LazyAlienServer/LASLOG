package org.las.log.work;

import java.io.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.project.ProjectMediaIntegrity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * After suppression/retention, before any writers start. Never keep a database transaction across
 * disk I/O.
 */
public final class WorkStorageRecovery {
    private static final int OBJECT_BATCH = 256;
    private static final int WORK_BATCH = 64;
    private final RecoverableContentFileStore store;
    private final WorkMapper works;
    private final ContentFileMapper catalog;
    private final WorkImageReferences references;
    private final WorkProperties properties;
    private final ProjectMediaIntegrity projectMedia;
    private final TransactionTemplate tx;

    WorkStorageRecovery(
            RecoverableContentFileStore store,
            WorkMapper works,
            ContentFileMapper catalog,
            WorkImageReferences references,
            WorkProperties properties,
            ProjectMediaIntegrity projectMedia,
            PlatformTransactionManager transactions) {
        this.store = store;
        this.works = works;
        this.catalog = catalog;
        this.references = references;
        this.properties = properties;
        this.projectMedia = projectMedia;
        tx = new TransactionTemplate(transactions);
    }

    public void reconcile() {
        try {
            if (!tx.execute(s -> catalog.consistent() && catalog.projectMediaConsistent()))
                invalid();
            var blobs = tx.execute(s -> catalog.active(null, OBJECT_BATCH));
            UUID registered = tx.execute(s -> catalog.storeId());
            store.initialize(registered, blobs.isEmpty());
            if (registered == null)
                tx.executeWithoutResult(
                        s -> WorkCommands.required(catalog.register(store.storeId())));
            byte[] buffer =
                    properties.storage().verificationMode() == WorkProperties.VerificationMode.FULL
                            ? new byte[properties.transfer().bufferBytes()]
                            : null;
            while (!blobs.isEmpty()) {
                for (var file : blobs) verifyObject(file, buffer);
                if (blobs.size() < OBJECT_BATCH) break;
                var last = blobs.getLast().fileId();
                blobs = tx.execute(s -> catalog.active(last, OBJECT_BATCH));
            }
            verifyWorks();
            projectMedia.verifyDocuments();
            store.markReady();
        } catch (IOException | RuntimeException failure) {
            store.fail();
            throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
        }
    }

    private void verifyObject(ContentFileMapper.Blob file, byte[] buffer) throws IOException {
        if (!store.storeId().equals(file.storeId())) invalid();
        if (buffer == null) {
            store.verifySize(file.fileId(), file.size());
            return;
        }
        try (var lease = store.pinForVerification(file.fileId(), file.size(), file.sha256());
                var input = lease.open()) {
            var digest = ContentFileStore.sha();
            long size = 0;
            for (int n; (n = input.read(buffer)) >= 0; ) {
                if (n == 0) continue;
                size = Math.addExact(size, n);
                digest.update(buffer, 0, n);
            }
            if (size != file.size()
                    || !HexFormat.of().formatHex(digest.digest()).equals(file.sha256())) invalid();
        }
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
