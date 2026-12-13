package org.las.log.poll;

import static org.las.log.work.WorkCommands.*;

import java.time.Instant;
import java.util.UUID;
import org.las.log.api.BusinessIds;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The deadline remains authoritative; recovery materializes closure before any retention or blob
 * activation.
 */
public final class PollMaintenance {
    @FunctionalInterface
    public interface ClosureNotice {
        void closed(PollMapper.Row row, UUID event, Instant at);
    }

    private final PollMapper polls;
    private final EntryMapper entry;
    private final TimeAuthority time;
    private final TransactionTemplate tx;
    private final ClosureNotice notices;

    public PollMaintenance(
            PollMapper polls,
            EntryMapper entry,
            TimeAuthority time,
            PlatformTransactionManager transactions,
            ClosureNotice notices) {
        this.polls = polls;
        this.entry = entry;
        this.time = time;
        this.tx = new TransactionTemplate(transactions);
        this.notices = notices;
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
                        if (row == null
                                || !row.state().equals("OPEN")
                                || row.deadline() == null
                                || at.isBefore(row.deadline())) continue;
                        var closed =
                                new PollMapper.Row(
                                        id,
                                        row.scopeKind(),
                                        row.serverId(),
                                        row.projectId(),
                                        row.title(),
                                        row.description(),
                                        "CLOSED",
                                        row.archived(),
                                        true,
                                        row.version(),
                                        row.privacy(),
                                        row.selectionMode(),
                                        row.maxSelections(),
                                        row.abstention(),
                                        row.resultVisibility(),
                                        row.outcomeType(),
                                        row.quorum(),
                                        row.ratioNumerator(),
                                        row.ratioDenominator(),
                                        row.visitorAdmission(),
                                        row.visitorVoting(),
                                        row.deadline(),
                                        row.openedAt(),
                                        row.deadline(),
                                        null,
                                        null,
                                        null,
                                        row.createdAt(),
                                        at,
                                        row.notifyEligible());
                        required(polls.update(closed));
                        polls.anchor(id);
                        UUID event = BusinessIds.at(at);
                        required(
                                polls.audit(
                                        event,
                                        id,
                                        null,
                                        "POLL_DEADLINE_CLOSED",
                                        "DEADLINE_REACHED",
                                        at,
                                        retain(at)));
                        required(polls.systemCloseAudit(event, id, at, retain(at)));
                        notices.closed(closed, event, at);
                        count++;
                    }
                    return count;
                });
    }

    public void startup() {
        for (int pass = 0; pass < 10000; pass++) if (reconcileOverdue(100) == 0) return;
        throw new IllegalStateException("Poll closure startup budget exceeded");
    }
}
