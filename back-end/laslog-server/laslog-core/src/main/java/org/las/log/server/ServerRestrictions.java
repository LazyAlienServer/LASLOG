package org.las.log.server;

import java.time.Instant;
import java.util.UUID;

/** Stored state, not an effective-at-time decision. Reasons are private to the ban owner. */
public interface ServerRestrictions {
    record StoredBan(UUID banId, Instant createdAt, Instant expiresAt, long revision) {}

    StoredBan storedBan(UUID principal, UUID server);
}
