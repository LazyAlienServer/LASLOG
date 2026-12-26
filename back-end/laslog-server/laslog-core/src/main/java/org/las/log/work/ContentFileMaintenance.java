package org.las.log.work;

import static org.las.log.work.WorkCommands.required;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Retire committed deletion intents and sweep untracked files with separate bounded budgets. */
public final class ContentFileMaintenance {
    private final WorkFileMapper files;
    private final ContentFileMapper catalog;
    private final ContentFileStore store;
    private final WorkProperties properties;
    private final TimeAuthority time;
    private final TransactionTemplate tx;

    ContentFileMaintenance(
            WorkFileMapper files,
            ContentFileMapper catalog,
            ContentFileStore store,
            WorkProperties properties,
            TimeAuthority time,
            PlatformTransactionManager transactions) {
        this.files = files;
        this.catalog = catalog;
        this.store = store;
        this.properties = properties;
        this.time = time;
        tx = new TransactionTemplate(transactions);
    }

    private Instant now() {
        return time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    void discardUncommitted(UUID file) {
        try {
            if (!tx.execute(s -> catalog.known(file))) store.delete(file);
        } catch (Exception unknown) {
            /* A commit outcome or database outage must never delete possibly committed content. */
        }
    }

    void processDeletions() {
        if (!store.ready()) return;
        var intents = tx.execute(s -> files.intents(now(), properties.cleanup().batch()));
        for (var intent : intents) {
            if (!store.storeId().equals(intent.storeId())) {
                store.fail();
                throw new ApiException(ApiErrorCode.FILE_STORAGE_UNAVAILABLE);
            }
            boolean deleted;
            try {
                deleted = store.delete(intent.fileId());
            } catch (IOException failure) {
                tx.executeWithoutResult(
                        s -> required(files.failed(intent.storeId(), intent.fileId(), now())));
                continue;
            }
            if (deleted)
                tx.executeWithoutResult(
                        s -> required(files.completed(intent.storeId(), intent.fileId())));
            else
                // The holder can finish deletion and retire the intent before this update.
                tx.executeWithoutResult(
                        s -> files.deferBusy(intent.storeId(), intent.fileId(), now()));
        }
    }

    public void cleanup() {
        processDeletions();
        if (!store.ready()) return;
        try {
            store.cleanupOrphans(
                    now().minus(properties.cleanup().orphanGrace()),
                    ids -> tx.execute(s -> catalog.trackedIds(ids)),
                    properties.cleanup().batch());
        } catch (IOException error) {
            store.fail();
        }
    }
}
