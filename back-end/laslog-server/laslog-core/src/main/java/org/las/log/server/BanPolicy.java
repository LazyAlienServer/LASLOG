package org.las.log.server;

import java.time.Clock;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.server.infrastructure.BanMapper;

/** Current restriction inside the owning platform-gated transaction; never a game ALLOW. */
public final class BanPolicy {
    private final BanMapper mapper;
    private final Clock clock;

    public BanPolicy(BanMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    public boolean effective(BanMapper.Ban ban) {
        return ban != null
                && ban.state().equals("ACTIVE")
                && !clock.instant().isBefore(ban.createdAt())
                && (ban.expiresAt() == null || clock.instant().isBefore(ban.expiresAt()));
    }

    public void requireNotBanned(UUID principal, UUID server) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var row = mapper.storedActive(principal, server);
        if (row != null && clock.instant().isBefore(row.createdAt()))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (effective(row)) throw new ApiException(ApiErrorCode.SERVER_BANNED);
    }
}
