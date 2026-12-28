package org.las.log.identity.session;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Current bindings, after the caller's existing own-identity authorization. */
public interface OwnMinecraftIdentities {
    record Binding(
            UUID linkRef,
            String mode,
            UUID identityUuid,
            Instant linkedAt,
            String gameName,
            boolean defaultDisplay,
            Instant lastObservedAt,
            Long playtimeSeconds) {}

    record DisplayBinding(
            UUID identityUuid,
            String mode,
            Instant linkedAt,
            String gameName,
            boolean defaultDisplay) {}

    List<Binding> bindings(UUID principal, Instant lastTime, UUID lastId, int limit);

    List<DisplayBinding> workspaceBindings(UUID principal);

    boolean chooseDefault(UUID principal, UUID linkRef);
}
