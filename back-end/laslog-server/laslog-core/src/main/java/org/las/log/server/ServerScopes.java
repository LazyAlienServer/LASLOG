package org.las.log.server;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Scope checks for other owners. Locking reads use the caller's transaction. */
public interface ServerScopes {
    record Scope(UUID id, String state, long revision, Instant createdAt) {}

    record ActiveAssignment(UUID id, Instant expiresAt) {}

    Scope shareScope(UUID id);

    List<Scope> shareScopes(List<UUID> ids);

    List<UUID> shareActiveIds(List<UUID> ids);

    ActiveAssignment activeAssignment(UUID server, UUID principal, Instant time);
}
