package org.las.log.platform.retention;

import java.time.*;
import org.las.log.platform.retention.infrastructure.RetentionMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Independent lanes prevent platform→security-marker lock inversion. No remote I/O or human purge
 * endpoint.
 */
public final class SharedRetentionService {
    private enum Lane {
        SHARED,
        SECURITY,
        BUSINESS
    }

    private static final Lane[] RUNTIME_LANES = Lane.values();

    private final RetentionMapper mapper;
    private final Clock clock;
    private final TransactionTemplate tx;

    public SharedRetentionService(
            RetentionMapper mapper, Clock clock, PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.clock = clock;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public int runBatch(int limit) {
        outside();
        validate(limit);
        int work = 0;
        RuntimeException first = null;
        for (var lane : RUNTIME_LANES) {
            try {
                work += runLane(lane, now(), limit);
            } catch (RuntimeException failure) {
                if (first == null) first = failure;
                else if (first != failure) first.addSuppressed(failure);
            }
        }
        if (first != null) throw first;
        return work;
    }

    public void reconcileStartup() {
        outside();
        Instant cutoff = now();
        for (int pass = 0; pass < 1000; pass++)
            if (runLane(Lane.SHARED, cutoff, 100)
                            + runLane(Lane.SECURITY, cutoff, 100)
                            + runLane(Lane.BUSINESS, cutoff, 100)
                    == 0) return;
        throw new IllegalStateException("Shared retention startup budget exceeded");
    }

    private int runLane(Lane lane, Instant cutoff, int limit) {
        try {
            return tx.execute(
                    status -> {
                        int anchored = 0;
                        int deleted =
                                switch (lane) {
                                    case SHARED -> {
                                        var result = mapper.shared(cutoff, limit);
                                        if (result == null) throw unavailable();
                                        anchored = result.anchored();
                                        yield result.deleted();
                                    }
                                    case SECURITY -> {
                                        var result = mapper.security(cutoff, limit);
                                        if (result == null) throw unavailable();
                                        yield result.deleted();
                                    }
                                    case BUSINESS -> mapper.business(cutoff, limit);
                                };
                        if (now().isBefore(cutoff)) throw unavailable();
                        require(mapper.progress(lane.name(), cutoff, deleted, anchored));
                        return deleted + anchored;
                    });
        } catch (RuntimeException failure) {
            try {
                tx.executeWithoutResult(status -> require(mapper.failed(lane.name(), now())));
            } catch (RuntimeException recordingFailure) {
                if (failure != recordingFailure) failure.addSuppressed(recordingFailure);
            }
            throw failure;
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void validate(int value) {
        if (value < 1 || value > 100) throw new IllegalArgumentException("Invalid retention batch");
    }

    private static void outside() {
        if (org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive()) throw unavailable();
    }

    private static void require(int count) {
        if (count != 1) throw unavailable();
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException("Required retention state unavailable");
    }
}
