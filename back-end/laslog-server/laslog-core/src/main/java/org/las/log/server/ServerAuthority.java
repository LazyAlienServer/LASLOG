package org.las.log.server;

import java.time.Clock;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper.Facts;
import org.las.log.server.infrastructure.ServerMapper;

public final class ServerAuthority implements DomainAuthority {
    private final ServerMapper mapper;
    private final Clock clock;

    public ServerAuthority(ServerMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    private boolean scopedEndsAvailable;

    public void scopedEndsAvailable(boolean available) {
        scopedEndsAvailable = available;
    }

    @Override
    public Set<String> capabilities() {
        var keys =
                new HashSet<>(
                        Set.of(
                                "server.announcement.manage",
                                "server.poll.manage",
                                "server.create",
                                "server.administrator.manage",
                                "server.profile.update",
                                "server.rules.manage",
                                "server.resources.manage",
                                "server.application_intake.manage",
                                "server.whitelist_application.review",
                                "server.whitelist_entitlement.grant",
                                "server.whitelist_entitlement.remove",
                                "server.whitelist_entitlement.extend",
                                "server.whitelist_cooldown.end",
                                "server.ban.manage",
                                "server.ban_appeal.review",
                                "server.lifecycle.archive",
                                "server.lifecycle.restore",
                                "server.session.read"));
        if (scopedEndsAvailable) keys.add("server.session.end");
        return Set.copyOf(keys);
    }

    @Override
    public Proof resolve(Facts subject, AuthorizationRequest request) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var definition = CapabilityCatalog.require(request.capability());
        if (!capabilities().contains(definition.key()))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        if (definition.key().equals("server.session.read"))
            return inspect(subject, request.resourceId());
        boolean usable =
                subject.entered()
                        && subject.member()
                        && !subject.suspended()
                        && !subject.terminal();
        boolean platform = usable && subject.administrator();
        if (definition.path() == CapabilityCatalog.Path.SERVER_CREATE)
            return new Proof(
                    platform,
                    platform ? "SYSTEM_ROLE" : null,
                    platform ? "PLATFORM" : null,
                    null,
                    List.of(),
                    null);
        var server = mapper.share(request.resourceId());
        boolean archivedAllowed =
                Set.of(
                                "server.lifecycle.archive",
                                "server.lifecycle.restore",
                                "server.ban.manage",
                                "server.ban_appeal.review")
                        .contains(request.capability());
        if (server == null
                || (!server.state().equals("ACTIVE")
                        && !(archivedAllowed && server.state().equals("ARCHIVED")))
                || !usable) return denied();
        var role = platform ? null : mapper.effective(server.id(), subject.id(), clock.instant());
        boolean candidate =
                platform
                        || (definition.path() == CapabilityCatalog.Path.SERVER_ADMIN
                                && role != null);
        return candidate
                ? new Proof(
                        true,
                        platform ? "SYSTEM_ROLE" : "SCOPED_ASSIGNMENT",
                        "SERVER",
                        server.id(),
                        List.of(
                                new AuthorizationDependency(
                                        "RESOURCE", Long.toString(server.revision()))),
                        role == null ? null : role.expiresAt())
                : denied();
    }

    @Override
    public void recheck(Facts subject, AuthorizationRequest request, Proof proof) {
        var current = resolve(subject, request);
        if (!current.candidate() || !current.equals(proof))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    public Proof inspect(Facts subject, UUID id) {
        var row = mapper.share(id);
        if (row == null
                || subject == null
                || !subject.entered()
                || !subject.member()
                || subject.suspended()
                || subject.terminal()) return denied();
        var role =
                subject.administrator()
                        ? null
                        : mapper.effective(id, subject.id(), clock.instant());
        if (!subject.administrator() && role == null) return denied();
        return new Proof(
                true,
                subject.administrator() ? "SYSTEM_ROLE" : "SCOPED_ASSIGNMENT",
                "SERVER",
                id,
                List.of(new AuthorizationDependency("RESOURCE", Long.toString(row.revision()))),
                role == null ? null : role.expiresAt());
    }

    private static Proof denied() {
        return new Proof(false, null, null, null, List.of(), null);
    }
}
