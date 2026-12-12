package org.las.log.time;

import java.time.*;
import java.util.UUID;
import java.util.function.LongSupplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Host UTC for deadlines, process-local elapsed time for budgets, and a restart generation. */
public final class TimeAuthority extends Clock {
    public record Proof(UUID generation) { }
    private final Clock wall;
    private final LongSupplier nanos;
    private final UUID generation = UUID.randomUUID();
    private final Proof proof = new Proof(generation);
    public TimeAuthority(Clock wall, LongSupplier nanos) {
        this.wall = wall; this.nanos = nanos;
    }
    public Proof proof() { return proof; }

    public void require(Proof expected) {
        if (!proof.equals(expected)) unavailable();
    }

    @Override public Instant instant() { return wall.instant(); }

    public long nanoTime() { return nanos.getAsLong(); }

    public UUID generation() { return generation; }

    /** Narrow an existing proof deadline; final local commit cannot cross it. */
    public void before(Instant deadline) {
        if (deadline == null || !instant().isBefore(deadline)) unavailable();
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) return;
        var barrier = (CommitBarrier) TransactionSynchronizationManager.getResource(this);
        if (barrier == null) {
            barrier = new CommitBarrier(this, deadline);
            TransactionSynchronizationManager.bindResource(this, barrier);
            TransactionSynchronizationManager.registerSynchronization(barrier);
        } else if (deadline.isBefore(barrier.deadline)) {
            barrier.deadline = deadline;
        }
    }
    private static final class CommitBarrier implements TransactionSynchronization {
        private final TimeAuthority owner;
        private Instant deadline;
        CommitBarrier(TimeAuthority owner, Instant deadline) {
            this.owner = owner;
            this.deadline = deadline;
        }
        @Override public int getOrder(){return Integer.MAX_VALUE;}
        @Override public void suspend(){TransactionSynchronizationManager.unbindResource(owner);}
        @Override public void resume(){TransactionSynchronizationManager.bindResource(owner,this);}
        @Override public void beforeCommit(boolean readOnly) {
            if (!owner.instant().isBefore(deadline)) unavailable();
        }
        @Override public void afterCompletion(int status){
            if(TransactionSynchronizationManager.getResource(owner)==this)TransactionSynchronizationManager.unbindResource(owner);
        }
    }
    private static void unavailable(){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    @Override public ZoneId getZone(){return ZoneOffset.UTC;}
    @Override public Clock withZone(ZoneId zone){return this;}
}
