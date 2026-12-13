package org.las.log.server;

import java.time.Clock;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.governance.*;
import org.las.log.server.infrastructure.ServerMapper;

public final class ServerResponsibilityParticipant implements PlatformResponsibilityParticipant {
    private final ServerMapper mapper;
    private final ServerAssignmentLifecycle lifecycle;
    private final Clock clock;

    public ServerResponsibilityParticipant(
            ServerMapper mapper, ServerAssignmentLifecycle lifecycle, Clock clock) {
        this.mapper = mapper;
        this.lifecycle = lifecycle;
        this.clock = clock;
    }

    @Override
    public String domain() {
        return "servers";
    }

    @Override
    public List<Impact> preview(UUID principal, PlatformAccessAction action) {
        if (action != PlatformAccessAction.DEMOTE) return List.of();
        return mapper.activeFor(principal).stream()
                .map(ServerMapper.Assignment::serverId)
                .distinct()
                .map(
                        id -> {
                            var row = mapper.get(id);
                            if (row == null)
                                throw new ApiException(
                                        ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                            return new Impact(
                                    domain(),
                                    id,
                                    "END_SERVER_ADMINISTRATION",
                                    Long.toString(row.revision()));
                        })
                .sorted(Comparator.comparing(impact -> impact.resourceId().toString()))
                .toList();
    }

    @Override
    public Set<UUID> apply(UUID principal, PlatformAccessAction action, List<Impact> expected) {
        // Registry validates the complete versioned snapshot before any domain applies effects
        // under the exclusive gate.
        // Earlier owned entitlement cleanup may legitimately advance this same server revision
        // within that transaction.
        if (!preview(principal, action).stream()
                .map(i -> i.domain() + ":" + i.resourceId() + ":" + i.effect())
                .toList()
                .equals(
                        expected.stream()
                                .map(i -> i.domain() + ":" + i.resourceId() + ":" + i.effect())
                                .toList())) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (action != PlatformAccessAction.DEMOTE) return Set.of();
        var recipients = new TreeSet<UUID>();
        for (var role : mapper.activeFor(principal)) {
            mapper.lock(role.serverId());
            var current = mapper.lockAssignment(role.id());
            boolean expired =
                    current.expiresAt() != null && !clock.instant().isBefore(current.expiresAt());
            lifecycle.end(
                    current,
                    expired ? "EXPIRED" : "MEMBERSHIP_REMOVAL",
                    expired ? "EXPIRATION" : "MEMBERSHIP_REMOVAL",
                    null,
                    current.id().toString());
            recipients.add(current.principalId());
        }
        return Set.copyOf(recipients);
    }
}
