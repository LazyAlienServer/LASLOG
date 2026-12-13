package org.las.log.platform.deletion;

import java.util.*;
import org.las.log.platform.deletion.infrastructure.SuppressionReplayMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** One global prefix and checkpoint; each kind is handled only by its actual storage owner. */
public final class SuppressionReplay {
    public interface Owner {
        SuppressionLedger.Kind kind();

        void replayRoot(SuppressionLedger.Root root);
    }

    private final SuppressionLedger ledger;
    private final UUID ledgerId;
    private final SuppressionReplayMapper mapper;
    private final GovernanceMapper governance;
    private final TransactionTemplate tx;
    private final EnumMap<SuppressionLedger.Kind, Owner> owners =
            new EnumMap<>(SuppressionLedger.Kind.class);

    public SuppressionReplay(
            SuppressionLedger ledger,
            UUID ledgerId,
            SuppressionReplayMapper mapper,
            GovernanceMapper governance,
            PlatformTransactionManager transactions,
            Collection<? extends Owner> installed) {
        this.ledger = ledger;
        this.ledgerId = ledgerId;
        this.mapper = mapper;
        this.governance = governance;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        for (var owner : installed)
            if (owner.kind() == null || owners.putIfAbsent(owner.kind(), owner) != null)
                throw unavailable();
    }

    public int reconcile() {
        if (org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) throw unavailable();
        var head = ledger.head();
        if (!ledgerId.equals(head.ledgerId())) throw unavailable();
        var saved =
                tx.execute(
                        status -> {
                            lock();
                            return mapper.checkpoint();
                        });
        if (saved != null
                && (!saved.ledgerId().equals(ledgerId) || saved.sequence() > head.sequence()))
            throw unavailable();
        long after = 0;
        int roots = 0;
        while (after < head.sequence()) {
            var page = ledger.after(after, head.sequence(), 100);
            if (page.isEmpty()) throw unavailable();
            for (var root : page) {
                if (root.sequence() != after + 1
                        || root.sequence() > head.sequence()
                        || root.scopeVersion() != 1
                        || root.deletedAt() == null
                        || ++roots > 100000) throw unavailable();
                var owner = owners.get(root.kind());
                if (owner == null) throw unavailable();
                owner.replayRoot(root);
                after = root.sequence();
            }
        }
        long through = after;
        tx.execute(
                status -> {
                    lock();
                    if (mapper.checkpointSave(ledgerId, through) != 1) throw unavailable();
                    return null;
                });
        return roots;
    }

    private void lock() {
        if (governance.lockGate() == null) throw unavailable();
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException("Typed suppression replay unavailable or inconsistent");
    }
}
