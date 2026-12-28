package org.las.log.gateway.binding;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.gateway.binding.infrastructure.MinecraftDisplayMapper;
import org.las.log.identity.session.OwnMinecraftIdentities;
import org.springframework.stereotype.Service;

/** Display only: these operations neither authorize entry nor modify identity ownership. */
@Service
public final class MinecraftDisplay implements OwnMinecraftIdentities {
    public record Summary(
            UUID principalId,
            String defaultGameName,
            Long playtimeSeconds,
            Instant lastObservedAt) {}

    public record Account(
            String mode,
            String gameName,
            boolean defaultDisplay,
            Instant lastObservedAt,
            Long playtimeSeconds) {}

    private final MinecraftDisplayMapper mapper;

    public MinecraftDisplay(MinecraftDisplayMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<Binding> bindings(UUID principal, Instant lastTime, UUID lastId, int limit) {
        return mapper.bindings(principal, lastTime, lastId, limit);
    }

    @Override
    public List<DisplayBinding> workspaceBindings(UUID principal) {
        return mapper.workspaceBindings(principal);
    }

    @Override
    public boolean chooseDefault(UUID principal, UUID linkRef) {
        return mapper.choose(principal, linkRef) == 1;
    }

    /** Consume only already authorized profile IDs, while the original platform gate is held. */
    public List<Summary> summaries(List<UUID> authorized) {
        return authorized.isEmpty() ? List.of() : mapper.summaries(authorized);
    }

    public List<Account> accounts(UUID authorized) {
        return mapper.accounts(authorized);
    }
}
