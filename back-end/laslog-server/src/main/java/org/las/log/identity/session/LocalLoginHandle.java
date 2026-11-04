package org.las.log.identity.session;

import java.util.Objects;
import java.util.UUID;

/** Server-owned handle; never construct from an HTTP input or expose as a session response. */
public record LocalLoginHandle(UUID loginId, UUID processGeneration, String httpSessionDigest) {
    public LocalLoginHandle {
        Objects.requireNonNull(loginId);
        Objects.requireNonNull(processGeneration);
        if (httpSessionDigest == null || !httpSessionDigest.matches("[0-9a-f]{64}")) {
            throw new SecurityStateException();
        }
    }

    @Override
    public String toString() { return "LocalLoginHandle[REDACTED]"; }
}
