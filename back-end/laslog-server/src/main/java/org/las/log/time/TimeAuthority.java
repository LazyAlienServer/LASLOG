package org.las.log.time;

import java.time.*;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** One process-local incident; restart is the only way to replace its proof generation. */
public final class TimeAuthority extends Clock {
    public record Proof(UUID generation) { }
    public enum State { HEALTHY, FAULTED }
    public enum Reason { NONE, WALL_REWIND, MONOTONIC_REWIND, WALL_MONOTONIC_DIVERGENCE, SAMPLE_UNAVAILABLE }
    private final Clock wall;
    private final LongSupplier nanos;
    private final Instant origin;
    private final long originNanos;
    private final UUID generation = UUID.randomUUID();
    private final Proof proof = new Proof(generation);
    // Serializes final commit-start reservation with fault publication; never held across JDBC commit.
    private final ReentrantLock commitGate = new ReentrantLock(true);
    private Instant lastWall;
    private Instant lastSafe;
    private long lastNanos;
    private State state = State.HEALTHY;
    private Reason reason = Reason.NONE;
    private final Clock safety = new Clock() {
        @Override public Instant instant() { return safetyInstant(); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    };
    public TimeAuthority(Clock wall, LongSupplier nanos) {
        this.wall = wall; this.nanos = nanos;
        origin = wall.instant(); lastWall = origin; lastSafe = origin;
        originNanos = nanos.getAsLong(); lastNanos = originNanos;
    }
    public Proof proof() { commitGate.lock();try{sample();requireHealthy();return proof;}finally{commitGate.unlock();} }
    public void require(Proof expected) {
        commitGate.lock();try{sample();requireHealthy();if(expected==null || !generation.equals(expected.generation()))unavailable();}finally{commitGate.unlock();}
    }
    @Override public Instant instant() {
        commitGate.lock();
        try {
            sample();requireHealthy();
            if(TransactionSynchronizationManager.isActualTransactionActive() && TransactionSynchronizationManager.isSynchronizationActive()
                    && !TransactionSynchronizationManager.hasResource(this)) {
                var barrier=new CommitBarrier(this);
                TransactionSynchronizationManager.bindResource(this,barrier);
                TransactionSynchronizationManager.registerSynchronization(barrier);
            }
            return lastSafe;
        } finally {commitGate.unlock();}
    }
    /** Narrow an existing proof deadline; final local commit cannot cross it. */
    public void before(Instant deadline){
        if(deadline==null)unavailable();Instant now=instant();if(!now.isBefore(deadline))unavailable();
        if(TransactionSynchronizationManager.isActualTransactionActive() && TransactionSynchronizationManager.isSynchronizationActive()){
            var barrier=(CommitBarrier)TransactionSynchronizationManager.getResource(this);if(barrier.deadline==null || deadline.isBefore(barrier.deadline))barrier.deadline=deadline;
        }
    }
    private static final class CommitBarrier implements TransactionSynchronization {
        private final TimeAuthority owner;
        private Instant deadline;
        CommitBarrier(TimeAuthority owner){this.owner=owner;}
        @Override public int getOrder(){return Integer.MAX_VALUE;}
        @Override public void suspend(){TransactionSynchronizationManager.unbindResource(owner);}
        @Override public void resume(){TransactionSynchronizationManager.bindResource(owner,this);}
        @Override public void beforeCommit(boolean readOnly){
            owner.commitGate.lock();
            try{owner.sample();owner.requireHealthy();if(deadline!=null && !owner.lastSafe.isBefore(deadline))unavailable();}
            finally{owner.commitGate.unlock();}
        }
        @Override public void afterCompletion(int status){
            if(TransactionSynchronizationManager.getResource(owner)==this)TransactionSynchronizationManager.unbindResource(owner);
        }
    }
    public boolean ready(){commitGate.lock();try{sample();return state==State.HEALTHY;}finally{commitGate.unlock();}}
    public State state(){commitGate.lock();try{sample();return state;}finally{commitGate.unlock();}}
    public Reason reason(){commitGate.lock();try{sample();return reason;}finally{commitGate.unlock();}}
    public UUID generation(){return generation;}
    public long nanoTime(){commitGate.lock();try{sample();requireHealthy();return lastNanos;}finally{commitGate.unlock();}}
    /** Never use this clock to authorize or assign new proof lifetimes. */
    public Clock safetyClock(){return safety;}
    private Instant safetyInstant(){commitGate.lock();try{sample();return lastSafe;}finally{commitGate.unlock();}}
    private void sample(){
        try {
            long currentNanos=nanos.getAsLong();long elapsed=currentNanos-originNanos;
            if(currentNanos-lastNanos<0 || elapsed<0)fault(Reason.MONOTONIC_REWIND);
            lastNanos=currentNanos;
            Instant projected=origin.plusNanos(Math.max(0,elapsed));Instant current=wall.instant();
            if(current.isBefore(lastWall))fault(Reason.WALL_REWIND);
            if(Duration.between(projected,current).abs().compareTo(Duration.ofSeconds(1))>0)fault(Reason.WALL_MONOTONIC_DIVERGENCE);
            lastWall=current;
            Instant candidate=state==State.HEALTHY && current.isAfter(projected)?current:projected;
            if(candidate.isAfter(lastSafe))lastSafe=candidate;
        }catch(RuntimeException failure){fault(Reason.SAMPLE_UNAVAILABLE);}
    }
    private void fault(Reason cause){if(state==State.HEALTHY){state=State.FAULTED;reason=cause;}}
    private void requireHealthy(){if(state!=State.HEALTHY)unavailable();}
    private static void unavailable(){throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
    @Override public ZoneId getZone(){return ZoneOffset.UTC;}
    @Override public Clock withZone(ZoneId zone){return this;}
}
