package org.las.log.identity.session;

import java.util.UUID;
import java.util.function.Supplier;

/** Server-owned authorization initiation checkpoint; neither identity nor business authority. */
public interface InitialLoginFence {
    record Checkpoint(String issuer, UUID generation, long securityRevision)
            implements java.io.Serializable {
        @Override
        public String toString() {
            return "InitialLoginCheckpoint[REDACTED]";
        }
    }

    Checkpoint capture(String issuer);

    <T> T accept(Checkpoint checkpoint, String issuer, UUID subject, Supplier<T> operation);
}
