package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.server.infrastructure.*;

public final class WhitelistApplicationLifecycle {
    private final WhitelistApplicationMapper mapper;
    private final ServerMapper servers;
    private final EntryMapper entry;
    private final GovernanceMapper governance;
    private final AuthorizationFactsMapper facts;
    private final Clock clock;

    public WhitelistApplicationLifecycle(
            WhitelistApplicationMapper mapper,
            ServerMapper servers,
            EntryMapper entry,
            GovernanceMapper governance,
            AuthorizationFactsMapper facts,
            Clock clock) {
        this.mapper = mapper;
        this.servers = servers;
        this.entry = entry;
        this.governance = governance;
        this.facts = facts;
        this.clock = clock;
    }

    public void record(
            WhitelistApplicationMapper.Row row, EntryActor actor, String action, String requestId) {
        require(governance.advanceGate());
        Instant time = now();
        UUID event = BusinessIds.at(time);
        var until = time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant();
        if (actor == null) {
            var target = facts.target(row.principalId());
            if (target == null) unavailable();
            require(
                    mapper.systemAudit(
                            event,
                            target.issuer(),
                            row.id(),
                            row.endReason() == null ? "MEMBERSHIP_REMOVAL" : row.endReason(),
                            time,
                            until));
        } else
            require(
                    entry.audit(
                            new EntryMapper.Audit(
                                    event,
                                    actor.issuer(),
                                    actor.subject(),
                                    action,
                                    row.id(),
                                    "SUCCEEDED",
                                    "APPLICATION_CONFIRMED",
                                    null,
                                    null,
                                    requestId,
                                    time,
                                    until)));
        var recipients = new TreeSet<UUID>();
        recipients.add(row.principalId());
        for (var role : servers.assignments(row.serverId()))
            if (role.state().equals("ACTIVE")
                    && (role.expiresAt() == null || now().isBefore(role.expiresAt())))
                recipients.add(role.principalId());
        for (UUID recipient : recipients)
            require(
                    entry.notify(
                            event,
                            recipient,
                            action.equals("WHITELIST_APPLICATION_SUBMITTED")
                                    ? "WHITELIST_APPLICATION_SUBMITTED"
                                    : "WHITELIST_APPLICATION_ENDED",
                            time));
    }

    public void close(WhitelistApplicationMapper.Row row) {
        close(row, "MEMBERSHIP_REMOVAL");
    }

    public void close(WhitelistApplicationMapper.Row row, String reason) {
        if (row.revision() == Long.MAX_VALUE) unavailable();
        require(mapper.end(row.id(), "CLOSED", reason, now()));
        record(mapper.get(row.id()), null, "WHITELIST_APPLICATION_CLOSED", row.id().toString());
    }

    public void closeRenewal(UUID entitlement) {
        var row = mapper.pendingRenewal(entitlement);
        if (row == null) return;
        if (row.revision() == Long.MAX_VALUE) unavailable();
        require(mapper.end(row.id(), "CLOSED", "ENTITLEMENT_ENDED", now()));
        record(mapper.get(row.id()), null, "WHITELIST_APPLICATION_CLOSED", row.id().toString());
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
