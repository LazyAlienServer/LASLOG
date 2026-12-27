package org.las.log.work;

import java.time.*;
import java.util.*;
import org.las.log.api.BusinessIds;
import org.las.log.api.ContentCommandChecks;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.deletion.*;
import org.las.log.platform.governance.AuthorityRevision;
import org.las.log.platform.notification.NotificationPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;

/**
 * Irreversible local facts survive parent purge and append retries. No ledger I/O in a business
 * transaction.
 */
public final class WorkDeletionExecutor implements SuppressionReplay.Owner {
    private final WorkDeletionMapper mapper;
    private final WorkMapper works;
    private final AuthorityRevision governance;
    private final NotificationPublisher publisher;
    private final SuppressionLedger ledger;
    private final UUID ledgerId;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate tx;

    public WorkDeletionExecutor(
            WorkDeletionMapper mapper,
            WorkMapper works,
            AuthorityRevision governance,
            NotificationPublisher publisher,
            SuppressionLedger ledger,
            UUID ledgerId,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.works = works;
        this.governance = governance;
        this.publisher = publisher;
        this.ledger = ledger;
        this.ledgerId = ledgerId;
        this.clock = clock;
        this.issuer = issuer;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public SuppressionLedger.Kind kind() {
        return SuppressionLedger.Kind.WORK;
    }

    public int runBatch(int limit) {
        outside();
        if (limit < 1 || limit > 10)
            throw new IllegalArgumentException("Invalid work deletion batch");
        int completed = 0;
        for (int i = 0; i < limit; i++) {
            var execution =
                    tx.execute(
                            status -> {
                                lock();
                                var current = mapper.nextExecution();
                                if (current == null) {
                                    var request = mapper.next(now());
                                    if (request == null) return null;
                                    var initial = works.find(request.workId());
                                    if (initial == null) throw unavailable();
                                    if (initial.projectId() != null)
                                        works.lockReadParents(List.of(initial.projectId()));
                                    var work = works.lock(initial.workId());
                                    var fresh = mapper.current(work.workId());
                                    if (fresh == null
                                            || !fresh.requestId().equals(request.requestId())
                                            || !fresh.state().equals("WAITING")
                                            || now().isBefore(fresh.dueAt())) throw unavailable();
                                    Instant at = now();
                                    current =
                                            new WorkDeletionMapper.Execution(
                                                    work.workId(),
                                                    work.ownerType(),
                                                    BusinessIds.at(at),
                                                    BusinessIds.at(at),
                                                    at,
                                                    0);
                                    ContentCommandChecks.required(mapper.executionInsert(current));
                                    ContentCommandChecks.required(
                                            mapper.begin(
                                                    fresh.requestId(),
                                                    current.executionId(),
                                                    current.auditId(),
                                                    at));
                                    ContentCommandChecks.required(
                                            works.advance(work.workId(), false, at));
                                    audit(root(current, 0));
                                }
                                ContentCommandChecks.required(mapper.attempt(current.workId()));
                                return current;
                            });
            if (execution == null) break;
            var root =
                    ledger.append(
                            kind(),
                            execution.workId(),
                            execution.irreversibleAt(),
                            1,
                            execution.auditId(),
                            execution.executionId(),
                            execution.ownerType());
            replayRoot(root);
            completed++;
        }
        return completed;
    }

    public void replayRoot(SuppressionLedger.Root root) {
        outside();
        if (root == null || root.kind() != kind() || root.sequence() < 1) throw unavailable();
        tx.executeWithoutResult(
                status -> {
                    lock();
                    int inserted = mapper.root(root, ledgerId);
                    if (inserted != 0 && inserted != 1 || !mapper.rootMatches(root, ledgerId))
                        throw unavailable();
                    var initial = works.find(root.rootId());
                    if (initial != null && initial.projectId() != null)
                        works.lockReadParents(List.of(initial.projectId()));
                    var work = works.lock(root.rootId());
                    if (work != null && !work.ownerType().equals(root.ownerType()))
                        throw unavailable();
                    if (work != null
                            || now().isBefore(ContentCommandAudit.retain(root.deletedAt())))
                        audit(root);
                    if (work != null)
                        for (UUID recipient : works.recipients(work.workId())) {
                            int notified =
                                    publisher.publish(
                                            root.auditId(),
                                            recipient,
                                            "WORK_DELETED",
                                            root.deletedAt());
                            if (notified != 0 && notified != 1
                                    || !mapper.notificationMatches(root, recipient))
                                throw unavailable();
                        }
                    mapper.purgeWork(root.rootId());
                });
    }

    private SuppressionLedger.Root root(WorkDeletionMapper.Execution execution, long sequence) {
        return new SuppressionLedger.Root(
                kind(),
                execution.workId(),
                sequence,
                execution.irreversibleAt(),
                1,
                execution.auditId(),
                execution.executionId(),
                execution.ownerType());
    }

    private void audit(SuppressionLedger.Root root) {
        int inserted =
                mapper.systemAudit(root, issuer, ContentCommandAudit.retain(root.deletedAt()));
        if (inserted != 0 && inserted != 1 || !mapper.auditMatches(root)) throw unavailable();
    }

    private void lock() {
        if (governance.lockGate() == null) throw unavailable();
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void outside() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) throw unavailable();
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException(
                "Work deletion suppression or required local state unavailable");
    }
}
