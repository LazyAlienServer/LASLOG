package org.las.log.work;

import java.time.*;
import java.util.UUID;
import org.las.log.api.ContentCommandChecks;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.deletion.*;
import org.las.log.platform.governance.AuthorityRevision;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;

/**
 * Only V50 eligible permanent facts enqueue personal roots; demotion/suspension never enter this
 * owner.
 */
public final class PersonalWorkDeletionExecutor implements SuppressionReplay.Owner {
    private final WorkDeletionMapper mapper;
    private final AuthorityRevision governance;
    private final SuppressionLedger ledger;
    private final UUID ledgerId;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate tx;

    public PersonalWorkDeletionExecutor(
            WorkDeletionMapper mapper,
            AuthorityRevision governance,
            SuppressionLedger ledger,
            UUID ledgerId,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.governance = governance;
        this.ledger = ledger;
        this.ledgerId = ledgerId;
        this.clock = clock;
        this.issuer = issuer;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public SuppressionLedger.Kind kind() {
        return SuppressionLedger.Kind.PRINCIPAL_WORKS;
    }

    public int replayTrustedMarkers() {
        outside();
        return tx.execute(
                status -> {
                    lock();
                    return mapper.enqueue();
                });
    }

    public int runBatch(int limit) {
        outside();
        if (limit < 1 || limit > 10)
            throw new IllegalArgumentException("Invalid personal work deletion batch");
        int completed = 0;
        for (int i = 0; i < limit; i++) {
            var request =
                    tx.execute(
                            status -> {
                                lock();
                                var current = mapper.nextPrincipal();
                                if (current == null) return null;
                                if (current.claimedAt() == null) {
                                    ContentCommandChecks.required(
                                            mapper.claimPrincipal(current.principalId(), now()));
                                    audit(root(current, 0));
                                }
                                ContentCommandChecks.required(
                                        mapper.attemptPrincipal(current.principalId()));
                                return current;
                            });
            if (request == null) break;
            var root =
                    ledger.append(
                            kind(),
                            request.principalId(),
                            request.deletedAt(),
                            1,
                            request.auditId(),
                            request.executionId(),
                            null);
            replayRoot(root);
            completed++;
        }
        return completed;
    }

    public void replayRoot(SuppressionLedger.Root root) {
        outside();
        if (root == null
                || root.kind() != kind()
                || root.sequence() < 1
                || root.ownerType() != null) throw unavailable();
        tx.executeWithoutResult(
                status -> {
                    lock();
                    int inserted = mapper.root(root, ledgerId);
                    if (inserted != 0 && inserted != 1 || !mapper.rootMatches(root, ledgerId))
                        throw unavailable();
                    if (now().isBefore(ContentCommandAudit.retain(root.deletedAt()))) audit(root);
                    mapper.purgePersonal(root.rootId());
                    int changed = mapper.finishPrincipal(root.rootId());
                    if (changed != 0 && changed != 1) throw unavailable();
                });
    }

    private SuppressionLedger.Root root(WorkDeletionMapper.Principal request, long sequence) {
        return new SuppressionLedger.Root(
                kind(),
                request.principalId(),
                sequence,
                request.deletedAt(),
                1,
                request.auditId(),
                request.executionId(),
                null);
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
                "Personal work suppression or trusted local state unavailable");
    }
}
