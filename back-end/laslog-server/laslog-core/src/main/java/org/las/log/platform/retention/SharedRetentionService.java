package org.las.log.platform.retention;

import java.time.*;
import org.las.log.api.*;
import org.las.log.platform.retention.infrastructure.RetentionMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Independent lanes prevent platform→security-marker lock inversion. No remote I/O or human purge
 * endpoint.
 */
public final class SharedRetentionService {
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
        int shared = shared(now(), limit);
        return shared + security(now(), limit) + business(now(), limit);
    }

    public void reconcileStartup() {
        outside();
        Instant cutoff = now();
        for (int pass = 0; pass < 1000; pass++)
            if (shared(cutoff, 100) + security(cutoff, 100) + business(cutoff, 100) == 0) return;
        throw new IllegalStateException("Shared retention startup budget exceeded");
    }

    private int shared(Instant cutoff, int limit) {
        try {
            return tx.execute(
                    status -> {
                        var result = mapper.shared(cutoff, limit);
                        if (result == null || now().isBefore(cutoff)) throw unavailable();
                        require(
                                mapper.progress(
                                        "SHARED", cutoff, result.deleted(), result.anchored()));
                        return result.work();
                    });
        } catch (RuntimeException failure) {
            failed("SHARED");
            throw failure;
        }
    }

    private int security(Instant cutoff, int limit) {
        try {
            return tx.execute(
                    status -> {
                        var result = mapper.security(cutoff, limit);
                        if (result == null || now().isBefore(cutoff)) throw unavailable();
                        require(mapper.progress("SECURITY", cutoff, result.deleted(), 0));
                        return result.deleted();
                    });
        } catch (RuntimeException failure) {
            failed("SECURITY");
            throw failure;
        }
    }

    private int business(Instant cutoff, int limit) {
        try {
            return tx.execute(
                    status -> {
                        int count = mapper.business(cutoff, limit);
                        if (now().isBefore(cutoff)) throw unavailable();
                        require(mapper.progress("BUSINESS", cutoff, count, 0));
                        return count;
                    });
        } catch (RuntimeException failure) {
            failed("BUSINESS");
            throw failure;
        }
    }

    private void failed(String lane) {
        tx.execute(
                status -> {
                    require(mapper.failed(lane, now()));
                    return null;
                });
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
