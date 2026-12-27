package org.las.log.storage;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.las.log.api.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * After suppression/retention, before any writers start. Never keep a database transaction across
 * disk I/O.
 */
public final class ContentStorageRecovery {
    private static final int OBJECT_BATCH = 256;
    private final RecoverableContentFileStore store;
    private final ContentFileMapper catalog;
    private final ContentStorageSettings properties;
    private final TransactionTemplate tx;

    public ContentStorageRecovery(
            RecoverableContentFileStore store,
            ContentFileMapper catalog,
            ContentStorageSettings properties,
            PlatformTransactionManager transactions) {
        this.store = store;
        this.catalog = catalog;
        this.properties = properties;
        tx = new TransactionTemplate(transactions);
    }

    public void reconcile(BooleanSupplier ownerCatalogsConsistent, Runnable verifyOwners) {
        try {
            if (!tx.execute(s -> ownerCatalogsConsistent.getAsBoolean())) invalid();
            var blobs = tx.execute(s -> catalog.active(null, OBJECT_BATCH));
            UUID registered = tx.execute(s -> catalog.storeId());
            store.initialize(registered, blobs.isEmpty());
            if (registered == null)
                tx.executeWithoutResult(
                        s -> {
                            if (catalog.register(store.storeId()) != 1) invalid();
                        });
            byte[] buffer =
                    properties.storage().verificationMode()
                                    == ContentStorageSettings.VerificationMode.FULL
                            ? new byte[properties.transfer().bufferBytes()]
                            : null;
            while (!blobs.isEmpty()) {
                for (var file : blobs) verifyObject(file, buffer);
                if (blobs.size() < OBJECT_BATCH) break;
                var last = blobs.getLast().fileId();
                blobs = tx.execute(s -> catalog.active(last, OBJECT_BATCH));
            }
            verifyOwners.run();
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

    private static void invalid() {
        throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
    }
}
