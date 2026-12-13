package org.las.log.project;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Advances the fixture clock at the transaction boundary, independent of the SQL query count. */
final class ProjectCommitClock extends Clock {
    final Instant origin = Instant.parse("2026-11-05T00:00:00Z");
    Instant current = origin;
    Instant advanceAtNextCommit;
    boolean commitAdvanced;

    @Override
    public Instant instant() {
        if (advanceAtNextCommit != null
                && TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            Instant deadline = advanceAtNextCommit;
            advanceAtNextCommit = null;
            // Register inside the real REQUIRES_NEW read transaction, before TimeAuthority's final
            // barrier.
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public int getOrder() {
                            return Integer.MAX_VALUE - 1;
                        }

                        @Override
                        public void beforeCommit(boolean readOnly) {
                            current = deadline;
                            commitAdvanced = true;
                        }
                    });
        }
        return current;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
