package org.las.log.identity.access;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.function.LongSupplier;

/** Single-issuer process budget: no unbounded queue or HTTP retries; independent reserved lanes. */
public final class SsoQueryAdmission {
    public enum Lane {
        ACTIVE,
        INACTIVE,
        FOREGROUND
    }

    public final class Permit implements AutoCloseable {
        private final Lane lane;
        private boolean closed;

        private Permit(Lane lane) {
            this.lane = lane;
        }

        @Override
        public void close() {
            synchronized (SsoQueryAdmission.this) {
                if (!closed) {
                    closed = true;
                    running.put(lane, running.get(lane) - 1);
                }
            }
        }
    }

    private final SsoReconciliationProperties policy;
    private final LongSupplier nanos;
    private final SsoQueryCooldownStore cooldowns;
    private final EnumMap<Lane, ArrayDeque<Long>> starts = new EnumMap<>(Lane.class);
    private final EnumMap<Lane, Integer> running = new EnumMap<>(Lane.class);
    private long cooldownUntil = Long.MIN_VALUE, last = Long.MIN_VALUE;
    private boolean fault;

    public SsoQueryAdmission(SsoReconciliationProperties policy, LongSupplier nanos) {
        this(policy, nanos, null);
    }

    public SsoQueryAdmission(
            SsoReconciliationProperties policy,
            LongSupplier nanos,
            SsoQueryCooldownStore cooldowns) {
        this.policy = policy;
        this.nanos = nanos;
        this.cooldowns = cooldowns;
        for (var lane : Lane.values()) {
            starts.put(lane, new ArrayDeque<>());
            running.put(lane, 0);
        }
    }

    public synchronized Permit acquire(Lane lane) {
        long now = nanos.getAsLong();
        if (fault || now < last) {
            fault = true;
            throw new SsoStateUnavailableException();
        }
        last = now;
        if (cooldowns != null) {
            var remaining = cooldowns.remaining();
            if (!remaining.isZero())
                throw new SsoStateUnavailableException(
                        SsoStateUnavailableException.Kind.RATE_LIMITED, remaining);
        }
        if (now < cooldownUntil)
            throw new SsoStateUnavailableException(
                    SsoStateUnavailableException.Kind.RATE_LIMITED,
                    Duration.ofNanos(cooldownUntil - now));
        var recent = starts.get(lane);
        while (!recent.isEmpty() && now - recent.getFirst() >= 1_000_000_000L) recent.removeFirst();
        int quota =
                switch (lane) {
                    case ACTIVE -> policy.activeQueriesPerSecond();
                    case INACTIVE -> policy.inactiveQueriesPerSecond();
                    case FOREGROUND -> policy.foregroundQueriesPerSecond();
                };
        int slots =
                switch (lane) {
                    case ACTIVE -> policy.activeWorkers();
                    case INACTIVE -> policy.inactiveWorkers();
                    case FOREGROUND ->
                            policy.maxQueryConcurrency()
                                    - policy.activeWorkers()
                                    - policy.inactiveWorkers();
                };
        if (recent.size() >= quota || running.get(lane) >= slots)
            throw new SsoStateUnavailableException(
                    SsoStateUnavailableException.Kind.QUERY_BUDGET, null);
        recent.addLast(now);
        running.put(lane, running.get(lane) + 1);
        return new Permit(lane);
    }

    public synchronized void rateLimited(Duration delay) {
        long now = nanos.getAsLong();
        Duration bounded = delay == null ? Duration.ofSeconds(1) : delay;
        if (bounded.isNegative() || bounded.isZero()) bounded = Duration.ofSeconds(1);
        if (bounded.compareTo(Duration.ofHours(24)) > 0) bounded = Duration.ofHours(24);
        cooldownUntil = Math.max(cooldownUntil, Math.addExact(now, bounded.toNanos()));
        if (cooldowns != null) cooldowns.postpone(bounded);
    }

    public synchronized boolean coolingDown() {
        return nanos.getAsLong() < cooldownUntil;
    }
}
