package org.las.log.identity.access;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Explicit deployment budget, not a measured SSO capacity promise. */
@ConfigurationProperties("laslog.sso.reconciliation")
public record SsoReconciliationProperties(
        boolean enabled,
        Duration activeInterval,
        Duration inactiveInterval,
        Duration tickInterval,
        int activeWorkers,
        int inactiveWorkers,
        int activeQueriesPerSecond,
        int inactiveQueriesPerSecond,
        int foregroundQueriesPerSecond,
        int maxQueryConcurrency,
        Duration applicationReserve,
        Duration margin,
        Duration lease,
        Duration backoff,
        Duration maxBackoff,
        int maxActive,
        int maxKnown) {
    public SsoReconciliationProperties {
        if (enabled) {
            if (!positive(activeInterval)
                    || !positive(inactiveInterval)
                    || !positive(tickInterval)
                    || activeInterval.compareTo(Duration.ofSeconds(1)) < 0
                    || inactiveInterval.compareTo(Duration.ofHours(1)) < 0
                    || tickInterval.compareTo(Duration.ofMillis(100)) < 0
                    || tickInterval.compareTo(Duration.ofSeconds(5)) > 0
                    || activeWorkers < 1
                    || activeWorkers > 32
                    || inactiveWorkers < 1
                    || inactiveWorkers > 4
                    || activeQueriesPerSecond < 1
                    || activeQueriesPerSecond > 100
                    || inactiveQueriesPerSecond < 1
                    || inactiveQueriesPerSecond > 100
                    || foregroundQueriesPerSecond < 1
                    || foregroundQueriesPerSecond > 100
                    || maxQueryConcurrency <= activeWorkers + inactiveWorkers
                    || maxQueryConcurrency > 64
                    || !positive(applicationReserve)
                    || applicationReserve.compareTo(Duration.ofMillis(1)) < 0
                    || applicationReserve.compareTo(Duration.ofSeconds(10)) > 0
                    || !positive(margin)
                    || !positive(lease)
                    || lease.compareTo(Duration.ofMinutes(1)) > 0
                    || !positive(backoff)
                    || backoff.compareTo(tickInterval) < 0
                    || !positive(maxBackoff)
                    || maxBackoff.compareTo(backoff) < 0
                    || maxBackoff.compareTo(Duration.ofMinutes(1)) > 0
                    || maxActive != 100
                    || maxKnown != 1000) invalid();
        }
    }

    public void verify(Duration queryTimeout) {
        if (!enabled
                || !positive(queryTimeout)
                || lease.compareTo(queryTimeout.plus(applicationReserve).plus(tickInterval)) <= 0
                || budget(
                                        activeInterval,
                                        maxActive,
                                        activeWorkers,
                                        activeQueriesPerSecond,
                                        queryTimeout)
                                .compareTo(Duration.ofSeconds(60))
                        > 0
                || budget(
                                        inactiveInterval,
                                        maxKnown,
                                        inactiveWorkers,
                                        inactiveQueriesPerSecond,
                                        queryTimeout)
                                .compareTo(Duration.ofHours(24))
                        > 0) invalid();
    }

    public Duration budget(
            Duration interval, int subjects, int workers, int qps, Duration timeout) {
        return interval.plus(tickInterval)
                .plus(
                        timeout.plus(applicationReserve)
                                .multipliedBy((subjects + workers - 1L) / workers))
                .plusSeconds((subjects + qps - 1L) / qps)
                .plus(margin);
    }

    private static boolean positive(Duration value) {
        return value != null && !value.isNegative() && !value.isZero();
    }

    private static void invalid() {
        throw new IllegalArgumentException("Invalid LASLOG SSO reconciliation budget");
    }
}
