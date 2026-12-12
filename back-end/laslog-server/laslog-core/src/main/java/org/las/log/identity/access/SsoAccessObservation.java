package org.las.log.identity.access;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/** Query validity is measured from its start, independently of upstream changedAt. */
public record SsoAccessObservation(String issuer, UUID subject, SsoAccessState state, UUID queryId,
                                   long issuanceOrder, Instant queryStartedAt, Instant validUntil, boolean conflicted) {
    public SsoAccessObservation {
        Objects.requireNonNull(issuer);
        Objects.requireNonNull(subject);
        Objects.requireNonNull(state);
        Objects.requireNonNull(queryId);
        Objects.requireNonNull(queryStartedAt);
        Objects.requireNonNull(validUntil);
        queryStartedAt = queryStartedAt.truncatedTo(ChronoUnit.MICROS);
        validUntil = validUntil.truncatedTo(ChronoUnit.MICROS);
        if (issuer.isBlank() || issuer.length() > 2048 || issuanceOrder < 0 || !validUntil.isAfter(queryStartedAt)
                || validUntil.isAfter(queryStartedAt.plus(SsoAccessObservationService.MAX_AGE))) {
            throw new IllegalArgumentException("Invalid SSO observation");
        }
    }
}
