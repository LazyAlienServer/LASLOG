package org.las.log.server;

import java.util.*;
import org.las.log.authorization.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;

/**
 * Self acknowledgement source only; candidate does not complete confirmation/current-version
 * validation.
 */
public final class ServerParticipantAuthority implements DomainAuthority {
    private final ServerParticipationPolicy policy;

    public ServerParticipantAuthority(ServerParticipationPolicy policy) {
        this.policy = policy;
    }

    @Override
    public Set<String> capabilities() {
        return Set.of("server.rules.self.accept");
    }

    @Override
    public Proof resolve(Facts subject, AuthorizationRequest request) {
        var current = policy.resolve(subject, request.resourceId());
        if (current == null || current.server().rulesId() == null)
            return new Proof(false, null, null, null, List.of(), null);
        return new Proof(
                true,
                "BASELINE",
                "SERVER",
                current.server().id(),
                List.of(
                        new AuthorizationDependency(
                                "RESOURCE", Long.toString(current.server().revision()))),
                current.visitor() == null ? null : current.visitor().supportUntil());
    }

    @Override
    public void recheck(Facts subject, AuthorizationRequest request, Proof proof) {
        var current = resolve(subject, request);
        if (!current.candidate() || !current.equals(proof))
            throw new org.las.log.api.ApiException(org.las.log.api.ApiErrorCode.STATE_CONFLICT);
    }
}
