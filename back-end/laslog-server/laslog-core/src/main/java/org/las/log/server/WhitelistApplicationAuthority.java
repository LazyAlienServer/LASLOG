package org.las.log.server;

import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.server.infrastructure.ServerMapper;

public final class WhitelistApplicationAuthority implements DomainAuthority {
    private final ServerMapper servers;
    private final ServerParticipationPolicy participation;

    public WhitelistApplicationAuthority(
            ServerMapper servers, ServerParticipationPolicy participation) {
        this.servers = servers;
        this.participation = participation;
    }

    @Override
    public Set<String> capabilities() {
        return Set.of(
                "server.whitelist.apply",
                "server.whitelist.renew",
                "server.relationship.self.read",
                "server.whitelist.withdraw",
                "server.whitelist.surrender",
                "server.ban_appeal.submit");
    }

    @Override
    public Proof resolve(Facts subject, AuthorizationRequest request) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var row = servers.share(request.resourceId());
        boolean apply =
                Set.of("server.whitelist.apply", "server.whitelist.renew")
                        .contains(request.capability());
        var participant = apply ? participation.resolve(subject, request.resourceId()) : null;
        boolean candidate =
                row != null
                        && subject.entered()
                        && !subject.terminal()
                        && !subject.suspended()
                        && (!apply || participant != null);
        return candidate
                ? new Proof(
                        true,
                        apply
                                ? (participant.visitor() == null
                                        ? "MEMBERSHIP"
                                        : "VISITOR_ASSIGNMENT")
                                : "BASELINE",
                        "SERVER",
                        row.id(),
                        List.of(
                                new AuthorizationDependency(
                                        "RESOURCE", Long.toString(row.revision()))),
                        participant == null || participant.visitor() == null
                                ? null
                                : participant.visitor().supportUntil())
                : new Proof(false, null, null, null, List.of(), null);
    }

    @Override
    public void recheck(Facts subject, AuthorizationRequest request, Proof proof) {
        if (!resolve(subject, request).equals(proof))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }
}
