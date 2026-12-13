package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.server.infrastructure.ServerMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Role ending owns local scope effects/audit/intents; no connection/game source exists in W07-A.
 */
public final class ServerAssignmentLifecycle {
    private final ServerMapper mapper;
    private final EntryMapper entry;
    private final GovernanceMapper governance;
    private final AuthorizationFactsMapper facts;
    private final Clock clock;
    private final TransactionTemplate tx;

    public ServerAssignmentLifecycle(
            ServerMapper mapper,
            EntryMapper entry,
            GovernanceMapper governance,
            AuthorizationFactsMapper facts,
            Clock clock,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.entry = entry;
        this.governance = governance;
        this.facts = facts;
        this.clock = clock;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void record(
            ServerMapper.Assignment assignment,
            String action,
            String reason,
            EntryActor actor,
            String requestId) {
        require(governance.advanceGate());
        Instant time = now();
        UUID event = BusinessIds.at(time);
        var target = facts.target(assignment.principalId());
        if (target == null) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var change =
                new ServerMapper.Change(
                        event,
                        assignment.id(),
                        assignment.serverId(),
                        assignment.principalId(),
                        actor == null ? "SYSTEM" : "HUMAN",
                        actor == null ? target.issuer() : actor.issuer(),
                        actor == null ? null : actor.subject(),
                        action,
                        reason,
                        time,
                        time.atOffset(ZoneOffset.UTC).plusYears(2).toInstant());
        require(mapper.history(change));
        if (actor == null) require(mapper.systemAudit(change));
        else
            require(
                    entry.audit(
                            new EntryMapper.Audit(
                                    event,
                                    actor.issuer(),
                                    actor.subject(),
                                    "SERVER_ADMINISTRATOR_CHANGED",
                                    assignment.serverId(),
                                    "SUCCEEDED",
                                    "CHANGE_CONFIRMED",
                                    null,
                                    null,
                                    requestId,
                                    time,
                                    change.until())));
        var recipients = new TreeSet<UUID>();
        recipients.add(assignment.principalId());
        governance.administrators().forEach(admin -> recipients.add(admin.id()));
        for (var role : mapper.assignments(assignment.serverId()))
            if (role.state().equals("ACTIVE")
                    && (role.expiresAt() == null || now().isBefore(role.expiresAt())))
                recipients.add(role.principalId());
        for (UUID recipient : recipients)
            require(entry.notify(event, recipient, "SERVER_ADMINISTRATOR_CHANGED", time));
    }

    public void end(
            ServerMapper.Assignment assignment,
            String state,
            String reason,
            EntryActor actor,
            String requestId) {
        require(mapper.end(assignment.id(), state, now()));
        require(mapper.advance(assignment.serverId(), now()));
        record(assignment, state, reason, actor, requestId);
    }

    public int expireServer(UUID server) {
        int changed = 0;
        for (var role : mapper.assignments(server))
            if (role.state().equals("ACTIVE")
                    && role.expiresAt() != null
                    && !now().isBefore(role.expiresAt())) {
                end(role, "EXPIRED", "EXPIRATION", null, role.id().toString());
                changed++;
            }
        return changed;
    }

    public int expireBatch(int limit) {
        if (limit < 1 || limit > 100)
            throw new IllegalArgumentException("Invalid server expiry batch");
        return tx.execute(
                status -> {
                    governance.lockGate();
                    var due = mapper.due(now(), limit);
                    int changed = 0;
                    for (var role : due) {
                        mapper.lock(role.serverId());
                        var current = mapper.lockAssignment(role.id());
                        if (current.state().equals("ACTIVE")
                                && current.expiresAt() != null
                                && !now().isBefore(current.expiresAt())) {
                            end(current, "EXPIRED", "EXPIRATION", null, current.id().toString());
                            changed++;
                        }
                    }
                    return changed;
                });
    }

    private Instant now() {
        return clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
