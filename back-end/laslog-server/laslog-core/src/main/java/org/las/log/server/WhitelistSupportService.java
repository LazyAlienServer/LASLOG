package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.server.infrastructure.WhitelistSupportMapper;

/**
 * Current temporal whitelist support only; SSO, platform restrictions, archive and bans are
 * separate gates.
 */
public final class WhitelistSupportService {
    public record Support(
            UUID principalId,
            UUID serverId,
            String revision,
            List<UUID> sourceIds,
            Instant effectiveUntil,
            Instant nextRecheckAt) {}

    private final WhitelistSupportMapper mapper;
    private final Clock clock;

    public WhitelistSupportService(WhitelistSupportMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    public List<WhitelistSupportMapper.Source> sources(UUID principal, UUID server) {
        transaction();
        var rows = mapper.sources(principal, server, now());
        if (rows.size() > 100) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return rows;
    }

    public Support snapshot(UUID principal, UUID server) {
        var rows = sources(principal, server);
        var revision = mapper.revision(principal, server);
        Instant until =
                rows.stream().anyMatch(r -> r.supportedUntil() == null)
                        ? null
                        : rows.stream()
                                .map(WhitelistSupportMapper.Source::supportedUntil)
                                .max(Comparator.naturalOrder())
                                .orElse(null);
        Instant next =
                rows.stream()
                        .map(WhitelistSupportMapper.Source::supportedUntil)
                        .filter(Objects::nonNull)
                        .min(Comparator.naturalOrder())
                        .orElse(null);
        return new Support(
                principal,
                server,
                revision == null ? "0" : Long.toString(revision),
                rows.stream().map(WhitelistSupportMapper.Source::entitlementId).toList(),
                until,
                next);
    }

    public void recheck(Support original) {
        if (!snapshot(original.principalId(), original.serverId()).equals(original))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void transaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
