package org.las.log.authorization;

import java.time.Instant;
import java.util.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;

/**
 * Actual domain source proof in the caller's pinned identity/platform transaction; no network or
 * detached permit.
 */
public interface DomainAuthority {
    record Proof(
            boolean candidate,
            String source,
            String scopeType,
            UUID scopeId,
            List<AuthorizationDependency> dependencies,
            Instant until) {
        public Proof {
            dependencies = List.copyOf(dependencies);
        }
    }

    Set<String> capabilities();

    Proof resolve(Facts subject, AuthorizationRequest request);

    void recheck(Facts subject, AuthorizationRequest request, Proof proof);
}
