package org.las.log.server;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.server.infrastructure.RuleAcceptanceMapper;
import org.las.log.server.infrastructure.ServerMapper;

/** A participant summary. No entry is a game admission decision or a mutation grant. */
public record OwnServerAccess(
        boolean qualificationOwnerAvailable, Instant observedAt, List<Item> items) {
    public enum Status {
        BANNED,
        EXPIRING,
        RENEWING,
        PENDING,
        ACTIVE,
        COOLDOWN,
        OPEN,
        PAUSED
    }

    public record Item(
            UUID serverId,
            String name,
            String revision,
            Status status,
            String intake,
            boolean rulesPublished,
            boolean rulesAccepted,
            int sourceCount,
            Instant supportedUntil,
            UUID pendingApplicationId,
            boolean renewal,
            Instant cooldownUntil,
            Instant banUntil) {
        public Instant deadline() {
            return switch (status) {
                case BANNED -> banUntil;
                case EXPIRING, ACTIVE, RENEWING -> supportedUntil;
                case COOLDOWN -> cooldownUntil;
                default -> null;
            };
        }
    }

    static OwnServerAccess read(
            boolean owner,
            UUID principal,
            List<ServerMapper.Row> servers,
            RuleAcceptanceMapper mapper,
            Clock clock) {
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        if (servers.isEmpty()) return new OwnServerAccess(owner, now, List.of());
        var ids = servers.stream().map(ServerMapper.Row::id).toList();
        var rows = mapper.accessFacts(principal, ids, now);
        if (rows.size() != servers.size()) throw conflict();
        if (!rows.equals(
                mapper.accessFacts(principal, ids, clock.instant().truncatedTo(ChronoUnit.MICROS))))
            throw conflict();
        now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var items = new ArrayList<Item>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            var server = servers.get(i);
            if (!server.id().equals(row.serverId())
                    || (row.nextExpiry() != null && !now.isBefore(row.nextExpiry())))
                throw conflict();
            if (row.sourceCount() > 100
                    || row.futureBan()
                    || (row.acceptedRulesVersion() != null
                            && row.acceptedRulesVersion().longValue() != server.rulesVersion()))
                throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            items.add(
                    new Item(
                            server.id(),
                            server.name(),
                            Long.toString(server.revision()),
                            status(server, row, now),
                            server.intake(),
                            server.rulesId() != null,
                            row.acceptedRulesVersion() != null,
                            row.sourceCount(),
                            row.supportedUntil(),
                            row.pendingId(),
                            row.renewal(),
                            row.cooldownUntil(),
                            row.banUntil()));
        }
        // Stable for equal urgency: both input projections are ordered by the PostgreSQL UUID key.
        items.sort(
                Comparator.comparing(Item::status)
                        .thenComparing(
                                Item::deadline, Comparator.nullsLast(Comparator.naturalOrder())));
        return new OwnServerAccess(owner, now, List.copyOf(items));
    }

    private static Status status(
            ServerMapper.Row server, RuleAcceptanceMapper.AccessFacts row, Instant now) {
        if (row.banned()) return Status.BANNED;
        if (row.renewal()) return Status.RENEWING;
        if (row.supportedUntil() != null
                && !row.supportedUntil().isAfter(now.plusSeconds(30 * 86400L)))
            return Status.EXPIRING;
        if (row.pendingId() != null) return Status.PENDING;
        if (row.sourceCount() > 0) return Status.ACTIVE;
        if (row.cooldownUntil() != null) return Status.COOLDOWN;
        return server.rulesId() != null && server.intake().equals("OPEN")
                ? Status.OPEN
                : Status.PAUSED;
    }

    private static ApiException conflict() {
        return new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
