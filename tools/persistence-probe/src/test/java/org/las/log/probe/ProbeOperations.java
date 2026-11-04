package org.las.log.probe;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Candidate-independent transaction flow; no external calls or production authorization fixture. */
public final class ProbeOperations {
    private final TransactionTemplate tx;
    public ProbeOperations(PlatformTransactionManager transactions) { tx = new TransactionTemplate(transactions); }

    public String redeem(Candidate candidate, UUID invitation, UUID principal, Supplier<Instant> now, boolean fail) {
        return tx.execute(status -> {
            var current = candidate.lockInvitation(invitation);
            if (!now.get().isBefore(current.expiresAt())) return "EXPIRED";
            if (candidate.redeemed(invitation, principal)) return "EXISTING";
            if (current.redeemed() >= current.capacity()) return "EXHAUSTED";
            candidate.consumePlace(invitation, principal);
            candidate.audit(invitation);
            candidate.outbox(invitation);
            if (fail) throw new IllegalStateException("fixture-rollback");
            return "CREATED";
        });
    }
    public boolean claim(Candidate candidate, UUID minecraftUuid, UUID owner) {
        return tx.execute(status -> {
            if (!candidate.claimIdentity(minecraftUuid, owner)) return false;
            candidate.audit(minecraftUuid);
            candidate.outbox(minecraftUuid);
            return true;
        });
    }
}
