package org.las.log.gateway.activity;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.gateway.GatewayServiceIdentity.Proof;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

final class ActivityStore {
    private final ActivityMapper mapper;
    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    ActivityStore(ActivityMapper mapper, JdbcClient jdbc, PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.jdbc = jdbc;
        transaction = new TransactionTemplate(transactions);
        transaction.setTimeout(4);
    }

    <T> T transact(Supplier<T> work) {
        try {
            return transaction.execute(status -> {
                jdbc.sql("SELECT set_config('lock_timeout','1000ms',true), set_config('statement_timeout','2500ms',true)")
                        .query((rs, row) -> rs.getString(1)).single();
                return work.get();
            });
        } catch (ApiException denied) {
            throw denied;
        } catch (RuntimeException failure) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    boolean hasTarget(UUID gateway) { return mapper.hasTarget(gateway); }

    void ensureSession(Proof proof, UUID process, UUID generation, UUID token, Instant now) {
        mapper.ensureSession(proof.gatewayId(), process, generation, proof.generation(), token, now);
    }

    ActivityMapper.Session lockSession(UUID gateway) { return mapper.lockSession(gateway); }

    void replaceSession(Proof proof, UUID process, UUID generation, UUID token, Instant at) {
        var gateway = proof.gatewayId();
        mapper.clearLive(gateway);
        required(mapper.replaceSession(gateway, process, generation, proof.generation(), token, at));
    }

    void lockArrivals(UUID gateway, String active) {
        // Closure updates the game row in the same transaction as the native tombstone.
        // Share that row so admission can keep taking its native lock without waiting on statistics.
        mapper.lockArrivals(gateway, active);
    }

    void pinCoverage() {
        if (!mapper.pinCoverage()) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    boolean acceptSnapshot(UUID gateway, String active, int size, Instant previous, Instant at, int staleSeconds) {
        int result = mapper.acceptSnapshot(gateway, active, previous, at, staleSeconds);
        if (result < 0) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return result == size;
    }

    void advance(UUID gateway, long sequence, UUID token, byte[] fingerprint, Instant now) {
        required(mapper.advance(gateway, sequence, token, fingerprint, now));
    }

    void lockMaintenance() {
        if (!mapper.lockMaintenance()) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    boolean maintain(Instant at, ActivitySettings settings) {
        boolean moreActivity = mapper.maintain(at, settings == null ? null : settings.processGeneration(),
                settings == null ? null : settings.sampleMinutes(), settings == null ? null : settings.staleSeconds());
        int expiredRanks = mapper.expireRankSnapshots(at);
        return moreActivity || expiredRanks == 1000;
    }

    private static void required(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
