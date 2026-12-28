package org.las.log.server;

import java.time.Clock;
import java.util.*;
import org.las.log.api.*;
import org.las.log.platform.visitor.*;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.server.infrastructure.*;

/**
 * Actual server qualification;ending dependent support queues game reductions,physical ACK stays
 * separate.
 */
public final class ServerVisitorResourceOwner implements VisitorResourceOwner {
    private final ServerMapper servers;
    private final WhitelistReviewMapper entitlements;
    private final WhitelistApplicationMapper applications;
    private final WhitelistEntitlementLifecycle lifecycle;
    private final WhitelistApplicationLifecycle applicationLifecycle;
    private final Clock clock;

    public ServerVisitorResourceOwner(
            ServerMapper servers,
            WhitelistReviewMapper entitlements,
            WhitelistApplicationMapper applications,
            WhitelistEntitlementLifecycle lifecycle,
            WhitelistApplicationLifecycle applicationLifecycle,
            Clock clock) {
        this.servers = servers;
        this.entitlements = entitlements;
        this.applications = applications;
        this.lifecycle = lifecycle;
        this.applicationLifecycle = applicationLifecycle;
        this.clock = clock;
    }

    @Override
    public ScopeType type() {
        return ScopeType.SERVER;
    }

    @Override
    public boolean supports(VisitorCapability capability) {
        return capability == VisitorCapability.SERVER_ACCESS_QUALIFY;
    }

    private void transaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    @Override
    public Scope assignmentScope(UUID id, VisitorCapability capability) {
        transaction();
        if (!supports(capability))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var row = servers.shareScope(id);
        return row == null ? null : scope(row);
    }

    @Override
    public Resource resolve(UUID id, VisitorCapability capability) {
        var scope = assignmentScope(id, capability);
        return scope == null ? null : resource(scope);
    }

    @Override
    public Map<UUID, Resource> resolveBatch(List<UUID> ids, VisitorCapability capability) {
        transaction();
        if (!supports(capability))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (ids.isEmpty()) return Map.of();
        var result = new LinkedHashMap<UUID, Resource>();
        for (var row : servers.shareScopes(ids)) result.put(row.id(), resource(scope(row)));
        return result;
    }

    private Scope scope(ServerScopes.Scope row) {
        return new Scope(
                type(), row.id(), Long.toString(row.revision()), row.state().equals("ACTIVE"));
    }

    private static Resource resource(Scope scope) {
        return new Resource(scope.id(), scope, scope.revision(), scope.assignable(), false);
    }

    @Override
    public void assignmentsChanged(
            UUID principal,
            VisitorCapability capability,
            Scope scope,
            List<VisitorAssignment> effective) {
        transaction();
        if (!supports(capability) || scope.type() != type() || servers.lock(scope.id()) == null)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (effective.stream()
                .anyMatch(a -> a.expiresAt() == null || clock.instant().isBefore(a.expiresAt())))
            return;
        for (var row : entitlements.storedActive(principal, scope.id()))
            if (row.eligibility().equals("VISITOR")) {
                var current = entitlements.lockEntitlement(row.id());
                boolean due =
                        current.expiresAt() != null
                                && !clock.instant().isBefore(current.expiresAt());
                lifecycle.end(current, due ? "EXPIRED" : "VISITOR_ACCESS_ENDED");
            }
        var pending = applications.pending(principal, scope.id());
        if (pending != null && pending.source().equals("VISITOR_SELF"))
            applicationLifecycle.close(applications.lock(pending.id()), "VISITOR_ACCESS_ENDED");
    }
}
