package org.las.log.gateway.login;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Connection;

/** Supplies exact connection evidence in the caller's scoped END transaction, not authorization. */
public final class ScopedEndTargets {
    public record Target(UUID gateway, UUID handle, long version) {}

    private final GatewayLoginMapper login;
    private final Clock clock;

    public ScopedEndTargets(GatewayLoginMapper login, Clock clock) {
        this.login = login;
        this.clock = clock;
    }

    public Target readConfirmed(UUID connection) {
        return target(confirmed(connection));
    }

    public Target lockConfirmed(UUID connection) {
        var initial = confirmed(connection);
        if (login.lockNative(initial.gateway(), initial.handle()) == null)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return target(confirmed(connection));
    }

    public boolean currentForClaim(UUID connection, long connectionVersion, long executionVersion) {
        var row = login.connection(connection);
        return row != null
                && row.version() == connectionVersion
                && row.state().equals("IDENTITY_CONFIRMED")
                && login.scopedEndTargetCurrent(
                        connection,
                        executionVersion,
                        clock.instant().truncatedTo(ChronoUnit.MICROS));
    }

    private Connection confirmed(UUID connection) {
        var row = login.connection(connection);
        if (row == null || !row.state().equals("IDENTITY_CONFIRMED"))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private static Target target(Connection row) {
        return new Target(row.gateway(), row.handle(), row.version());
    }
}
