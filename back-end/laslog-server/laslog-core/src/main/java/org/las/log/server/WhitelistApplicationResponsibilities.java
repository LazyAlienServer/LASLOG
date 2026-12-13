package org.las.log.server;

import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.governance.*;
import org.las.log.server.infrastructure.*;

/** Installed application effects are owned even while HTTP is disabled. */
public final class WhitelistApplicationResponsibilities
        implements PlatformResponsibilityParticipant {
    private final WhitelistApplicationMapper mapper;
    private final ServerMapper servers;
    private final WhitelistApplicationLifecycle lifecycle;

    public WhitelistApplicationResponsibilities(
            WhitelistApplicationMapper mapper,
            ServerMapper servers,
            WhitelistApplicationLifecycle lifecycle) {
        this.mapper = mapper;
        this.servers = servers;
        this.lifecycle = lifecycle;
    }

    @Override
    public String domain() {
        return "server-applications";
    }

    @Override
    public List<Impact> preview(UUID principal, PlatformAccessAction action) {
        if (action != PlatformAccessAction.DEMOTE) return List.of();
        return mapper.pendingFor(principal).stream()
                .map(
                        row ->
                                new Impact(
                                        domain(),
                                        row.id(),
                                        "CLOSE_MEMBER_APPLICATION",
                                        Long.toString(row.revision())))
                .sorted(Comparator.comparing(impact -> impact.resourceId().toString()))
                .toList();
    }

    @Override
    public Set<UUID> apply(UUID principal, PlatformAccessAction action, List<Impact> expected) {
        if (!preview(principal, action).equals(expected))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (action != PlatformAccessAction.DEMOTE) return Set.of();
        var rows = mapper.pendingFor(principal);
        for (var row : rows) {
            servers.lock(row.serverId());
            var current = mapper.lock(row.id());
            lifecycle.close(current);
        }
        return rows.isEmpty() ? Set.of() : Set.of(principal);
    }
}
