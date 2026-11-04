package org.las.log.authorization;

import java.time.Instant;
import java.util.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;

/** Actual domain source proof in the caller's pinned identity/platform transaction; no network or detached permit. */
public interface DomainAuthority {
    record Proof(boolean candidate,String source,String scopeType,UUID scopeId,List<AuthorizationExplanationService.Dependency> dependencies,Instant until) {
        public Proof {dependencies=List.copyOf(dependencies);}
    }
    Set<String> capabilities();
    Proof resolve(Facts subject,AuthorizationExplanationService.Request request);
    void recheck(Facts subject,AuthorizationExplanationService.Request request,Proof proof);
}
