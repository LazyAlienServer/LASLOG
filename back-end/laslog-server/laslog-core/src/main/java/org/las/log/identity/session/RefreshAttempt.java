package org.las.log.identity.session;

import java.util.Objects;
import java.util.UUID;

/** Committed intent and prior snapshot for one external refresh; never log this value. */
public record RefreshAttempt(UUID attemptId, UUID loginId, UUID processGeneration, String registrationId,
                             long expectedRevision, TokenSnapshot previous) {
    public RefreshAttempt {
        Objects.requireNonNull(attemptId);
        Objects.requireNonNull(loginId);
        Objects.requireNonNull(processGeneration);
        Objects.requireNonNull(registrationId);
        Objects.requireNonNull(previous);
        if (expectedRevision < 0) throw new SecurityStateException();
    }

    @Override public String toString() { return "RefreshAttempt[REDACTED]"; }
}
