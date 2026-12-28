package org.las.log.server;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Ordered effective sources. Admission fingerprints include the full ordered source representation.
 */
public interface WhitelistSupport {
    record Source(
            UUID entitlementId,
            String eligibility,
            long revision,
            Instant expiresAt,
            Instant supportedFrom,
            Instant supportedUntil) {}

    Long revision(UUID principal, UUID server);

    List<Source> sources(UUID principal, UUID server, Instant time);
}
