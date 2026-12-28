package org.las.log.gateway.login;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Native;
import org.las.log.platform.PlatformGate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** One transaction per candidate. A scan is not authority to expire or erase the locked row. */
public final class GatewayLoginCleanup {
    private static final Duration PRIVATE_RETENTION = Duration.ofDays(90);
    private final GatewayLoginMapper mapper;
    private final MinecraftBindingMapper bindings;
    private final PlatformGate gate;
    private final Clock clock;
    private final TransactionTemplate transactions;

    public GatewayLoginCleanup(
            GatewayLoginMapper mapper,
            MinecraftBindingMapper bindings,
            PlatformGate gate,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.bindings = bindings;
        this.gate = gate;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactions);
    }

    public int maintain(int limit) {
        if (limit < 1 || limit > 100) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        int count = 0;
        for (var candidate : mapper.expired(now(), limit))
            count += transactions.execute(status -> expire(locked(candidate)));
        for (var candidate : mapper.privateExpired(now().minus(PRIVATE_RETENTION), limit))
            count += transactions.execute(status -> purge(locked(candidate)));
        return count + transactions.execute(status -> eraseExpiredEvidence(limit));
    }

    private Native locked(Native candidate) {
        if (!gate.shareGate()) throw unavailable();
        return mapper.lockNative(candidate.gateway(), candidate.handle());
    }

    private int expire(Native current) {
        if (current.endedAt() != null) return 0;
        var connection = mapper.connectionByNative(current.gateway(), current.handle());
        if (connection != null) {
            if (!connection.pendingConfirmationExpired(now())) return 0;
        } else {
            var attempt = mapper.byNative(current.gateway(), current.handle());
            if (attempt == null || now().isBefore(attempt.expiresAt())) return 0;
        }
        NativeTermination.end(
                mapper, current.gateway(), current.handle(), "REGISTRATION_EXPIRED", now());
        return 1;
    }

    private int purge(Native current) {
        if (current.endedAt() == null) return 0;
        var due = current.endedAt().plus(PRIVATE_RETENTION);
        if (now().isBefore(due)) return 0;
        var gateway = current.gateway();
        var handle = current.handle();
        if (mapper.preparePrivatePurge(gateway, handle, now()) != 1) throw unavailable();
        mapper.deleteAdmissionDetails(gateway, handle);
        mapper.deleteConnection(gateway, handle);
        mapper.deleteAttempt(gateway, handle);
        mapper.deleteObservations(gateway, handle);
        if (mapper.connectionByNative(gateway, handle) != null
                || mapper.byNative(gateway, handle) != null
                || mapper.observationCount(gateway, handle) != 0
                || now().isBefore(due)) throw unavailable();
        if (mapper.finishPrivatePurge(gateway, handle) != 1) throw unavailable();
        return 1;
    }

    private int eraseExpiredEvidence(int limit) {
        Instant start = now();
        int erased = mapper.purgeReceiptFingerprints(start, limit);
        erased += bindings.expiredChallenges(start, limit);
        if (now().isBefore(start)) throw unavailable();
        return erased;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException unavailable() {
        return new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
