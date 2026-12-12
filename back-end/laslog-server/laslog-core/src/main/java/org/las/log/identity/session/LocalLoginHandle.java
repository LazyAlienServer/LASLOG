package org.las.log.identity.session;

import java.util.Objects;
import java.util.UUID;

/** Server-owned handle; never construct from an HTTP input or expose as a session response. */
public record LocalLoginHandle(UUID loginId, UUID processGeneration, String httpSessionDigest, IndependentScope independent) {
    public record IndependentScope(String issuer, String recipient, String sid, String epoch) { }
    public String independentEpoch() { return independent == null ? null : independent.epoch(); }
    public LocalLoginHandle(UUID loginId, UUID processGeneration, String httpSessionDigest) {
        this(loginId, processGeneration, httpSessionDigest, null);
    }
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
