package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.platform.ContentCommandAudit.retain;

import java.time.Instant;
import java.util.UUID;
import org.las.log.api.BusinessIds;
import org.las.log.platform.PlatformGate;
import org.las.log.platform.PlatformJournal;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The deadline remains authoritative; recovery materializes closure before any retention or blob
 * activation.
 */
public final class PollMaintenance {
    private final PollMapper polls;
    private final PlatformGate entry;
    private final TimeAuthority time;
    private final TransactionTemplate tx;
    private final PlatformJournal journal;

    public PollMaintenance(
            PollMapper polls,
            PlatformGate entry,
            TimeAuthority time,
            PlatformTransactionManager transactions,
            PlatformJournal journal) {
        this.polls = polls;
        this.entry = entry;
        this.time = time;
        this.tx = new TransactionTemplate(transactions);
        this.journal = journal;
    }

    public int reconcileOverdue(int maximum) {
        if (maximum < 1 || maximum > 100)
            throw new IllegalArgumentException("Invalid closure batch");
        return tx.execute(
                status -> {
                    if (!entry.shareGate()) unavailable();
                    Instant at = time.instant();
                    int count = 0;
                    for (UUID id : polls.due(at, maximum)) {
                        var row = polls.lock(id);
                        if (row == null || !PollAuthority.deadlineReached(row, at)) continue;
                        materializeDeadline(polls, journal, row, at);
                        count++;
                    }
                    return count;
                });
    }

    // Both the worker and lifecycle commands already hold the exact poll row lock.
    static void materializeDeadline(
            PollMapper polls, PlatformJournal journal, PollMapper.Row stored, Instant at) {
        UUID id = stored.pollId();
        required(polls.materializeDeadline(id, stored.version()));
        polls.anchor(id);
        UUID event = BusinessIds.at(at);
        Instant retention = retain(at);
        required(
                polls.audit(
                        event,
                        id,
                        null,
                        "POLL_DEADLINE_CLOSED",
                        "DEADLINE_REACHED",
                        at,
                        retention));
        required(polls.systemCloseAudit(event, id, at, retention));
        PollNotices.participants(polls, journal, id, event, "POLL_CLOSE", at);
    }

    public void startup() {
        for (int pass = 0; pass < 10000; pass++) if (reconcileOverdue(100) == 0) return;
        throw new IllegalStateException("Poll closure startup budget exceeded");
    }
}
