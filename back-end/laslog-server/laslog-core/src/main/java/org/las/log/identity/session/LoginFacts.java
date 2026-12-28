package org.las.log.identity.session;

import java.time.Instant;
import java.util.UUID;

/**
 * Login facts inside the current, locked session callback. Not a handle, permission or proof of
 * recent authentication. The owning use case still has to enforce any earlier authority deadline.
 */
public interface LoginFacts {
    UUID loginId();

    UUID processGeneration();

    String issuer();

    UUID subject();

    /** Exclusive: the earlier of idle expiry and absolute expiry. */
    Instant expiresAt();
}
