package org.las.log.identity.access;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** Verified upstream account eligibility, never LASLOG membership or business authority. */
public record SsoAccessState(String stateEpoch, Decision decision, Reason reason, long version, Instant changedAt) {

    public SsoAccessState {
        Objects.requireNonNull(stateEpoch);
        Objects.requireNonNull(decision);
        Objects.requireNonNull(reason);
        if (stateEpoch.isBlank() || stateEpoch.length() > 64) {
            throw new IllegalArgumentException("Invalid SSO state epoch");
        }
        // PostgreSQL stores microseconds; normalize before comparing a repeated version.
        changedAt = changedAt == null ? null : changedAt.truncatedTo(ChronoUnit.MICROS);
        if ((decision == Decision.ALLOWED) != (reason == Reason.ACTIVE)
                || (reason == Reason.PRINCIPAL_NOT_FOUND
                    ? version != 0 || changedAt != null : version <= 0 || changedAt == null)) {
            throw new IllegalArgumentException("Invalid SSO service-access state");
        }
    }

    public enum Decision { ALLOWED, DENIED }

    public enum Reason {
        ACTIVE, PRINCIPAL_NOT_FOUND, ACCOUNT_DELETED, ACCOUNT_FROZEN, DELETION_PENDING,
        DELETION_HELD, PASSWORD_CHANGE_REQUIRED, CREDENTIALS_DISABLED, ACCOUNT_STATE_INVALID
    }
}
