package org.las.log.server;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.server.infrastructure.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Entitlement facts/effects commit together with V41 execution commands;physical ACK is separate.
 */
public final class WhitelistEntitlementLifecycle {
    private final WhitelistReviewMapper mapper;
    private final ServerMapper servers;
    private final EntryMapper entry;
    private final GovernanceMapper governance;
    private final AuthorizationFactsMapper facts;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final WhitelistApplicationLifecycle applications;
    private final EntitlementGovernanceMapper extensions;

    public WhitelistEntitlementLifecycle(
            WhitelistReviewMapper mapper,
            ServerMapper servers,
            EntryMapper entry,
            GovernanceMapper governance,
            AuthorizationFactsMapper facts,
            Clock clock,
            PlatformTransactionManager transactions,
            WhitelistApplicationLifecycle applications,
            EntitlementGovernanceMapper extensions) {
        this.mapper = mapper;
        this.servers = servers;
        this.entry = entry;
        this.governance = governance;
        this.facts = facts;
        this.clock = clock;
        this.applications = applications;
        this.extensions = extensions;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void record(
            WhitelistReviewMapper.Entitlement row,
            String action,
            EntryActor actor,
            String requestId) {
        require(governance.advanceGate());
        require(servers.advance(row.serverId(), now()));
        Instant time = now();
        UUID event = BusinessIds.at(time);
        var target = facts.target(row.principalId());
        if (target == null) unavailable();
        var change =
                new WhitelistReviewMapper.Change(
                        event,
                        row.id(),
                        row.principalId(),
                        row.serverId(),
                        actor == null ? "SYSTEM" : "HUMAN",
                        actor == null ? target.issuer() : actor.issuer(),
                        actor == null ? null : actor.subject(),
                        action,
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
                                    action.equals("CREATED")
                                            ? "WHITELIST_ENTITLEMENT_CREATED"
                                            : action.equals("EXTENDED")
                                                    ? "WHITELIST_ENTITLEMENT_EXTENDED"
                                                    : "WHITELIST_ENTITLEMENT_ENDED",
                                    row.id(),
                                    "SUCCEEDED",
                                    action.equals("CREATED") ? row.source() : action,
                                    null,
                                    null,
                                    requestId,
                                    time,
                                    change.until())));
        var recipients = new TreeSet<UUID>();
        recipients.add(row.principalId());
        for (var role : servers.assignments(row.serverId()))
            if (role.state().equals("ACTIVE")
                    && (role.expiresAt() == null || now().isBefore(role.expiresAt())))
                recipients.add(role.principalId());
        for (UUID recipient : recipients)
            require(entry.notify(event, recipient, "WHITELIST_ENTITLEMENT_CHANGED", time));
    }

    public void end(WhitelistReviewMapper.Entitlement row, String state) {
        if (row.revision() == Long.MAX_VALUE) unavailable();
        require(mapper.end(row.id(), state, now()));
        record(row, state, null, row.id().toString());
    }

    public void endBy(
            WhitelistReviewMapper.Entitlement row,
            String state,
            EntryActor actor,
            String requestId,
            Instant time) {
        if (row.revision() == Long.MAX_VALUE) unavailable();
        require(mapper.end(row.id(), state, time));
        if (Set.of("ADMINISTRATIVE_REMOVAL", "VOLUNTARY_SURRENDER").contains(state))
            applications.closeRenewal(row.id());
        record(row, state, actor, requestId);
    }

    public void renew(
            WhitelistReviewMapper.Entitlement row,
            UUID application,
            Instant expiry,
            UUID reviewer,
            String note,
            EntryActor actor,
            String requestId) {
        if (row.revision() == Long.MAX_VALUE) unavailable();
        Instant time = now();
        if (!row.state().equals("ACTIVE")
                || row.expiresAt() == null
                || !time.isBefore(row.expiresAt())
                || (expiry != null && !expiry.isAfter(row.expiresAt())))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        require(extensions.extend(row.id(), expiry));
        require(
                extensions.insertRenewalExtension(
                        new EntitlementGovernanceMapper.Extension(
                                BusinessIds.at(time),
                                row.id(),
                                row.principalId(),
                                row.serverId(),
                                reviewer,
                                row.expiresAt(),
                                expiry,
                                row.revision() + 1,
                                note == null ? "RENEWAL_APPROVAL" : note,
                                time),
                        application));
        record(row, "EXTENDED", actor, requestId);
    }

    public int expireScope(UUID principal, UUID server) {
        int count = 0;
        for (var row : mapper.storedActive(principal, server))
            if (row.expiresAt() != null && !now().isBefore(row.expiresAt())) {
                end(row, "EXPIRED");
                count++;
            }
        return count;
    }

    public int expireBatch(int limit) {
        if (limit < 1 || limit > 100)
            throw new IllegalArgumentException("Invalid entitlement expiry batch");
        return tx.execute(
                status -> {
                    governance.lockGate();
                    var due = mapper.due(now(), limit);
                    int changed = 0;
                    for (var row : due) {
                        servers.lock(row.serverId());
                        var current = mapper.lockEntitlement(row.id());
                        if (current.state().equals("ACTIVE")
                                && current.expiresAt() != null
                                && !now().isBefore(current.expiresAt())) {
                            end(current, "EXPIRED");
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
        if (count != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
