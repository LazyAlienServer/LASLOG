package org.las.log.server;

import java.time.Clock;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.governance.*;
import org.las.log.server.infrastructure.*;

public final class WhitelistEntitlementResponsibilities
        implements PlatformResponsibilityParticipant {
    private final WhitelistReviewMapper mapper;
    private final ServerMapper servers;
    private final WhitelistEntitlementLifecycle lifecycle;
    private final Clock clock;

    public WhitelistEntitlementResponsibilities(
            WhitelistReviewMapper mapper,
            ServerMapper servers,
            WhitelistEntitlementLifecycle lifecycle,
            Clock clock) {
        this.mapper = mapper;
        this.servers = servers;
        this.lifecycle = lifecycle;
        this.clock = clock;
    }

    @Override
    public String domain() {
        return "server-entitlements";
    }

    @Override
    public List<Impact> preview(UUID principal, PlatformAccessAction action) {
        if (action != PlatformAccessAction.DEMOTE) return List.of();
        return mapper.activeFor(principal).stream()
                .map(
                        row ->
                                new Impact(
                                        domain(),
                                        row.id(),
                                        "END_MEMBER_ENTITLEMENT",
                                        Long.toString(row.revision())))
                .sorted(Comparator.comparing(i -> i.resourceId().toString()))
                .toList();
    }

    @Override
    public Set<UUID> apply(UUID principal, PlatformAccessAction action, List<Impact> expected) {
        if (!preview(principal, action).equals(expected))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (action != PlatformAccessAction.DEMOTE) return Set.of();
        var rows = mapper.activeFor(principal);
        for (var row : rows) {
            servers.lock(row.serverId());
            var current = mapper.lockEntitlement(row.id());
            boolean due =
                    current.expiresAt() != null && !clock.instant().isBefore(current.expiresAt());
            lifecycle.end(current, due ? "EXPIRED" : "MEMBERSHIP_REMOVAL");
        }
        return rows.isEmpty() ? Set.of() : Set.of(principal);
    }
}
