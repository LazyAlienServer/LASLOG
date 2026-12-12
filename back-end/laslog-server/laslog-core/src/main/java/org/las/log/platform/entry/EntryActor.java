package org.las.log.platform.entry;

import java.util.UUID;
import org.las.log.identity.session.LocalLoginHandle;

/** Constructed from verified BFF identity/custody only; never from JSON or an invitation. */
public record EntryActor(String issuer, UUID subject, LocalLoginHandle login) {
    @Override public String toString() { return "EntryActor[REDACTED]"; }
}
