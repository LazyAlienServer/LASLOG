package org.las.log.platform.visitor;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.api.pagination.VisibleWindow;
import org.las.log.gateway.execution.GameExecutionQuery;
import org.las.log.gateway.execution.GameExecutionStatus;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.entry.EntryActor;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.governance.infrastructure.GovernanceMapper;
import org.las.log.platform.visitor.VisitorCapability.ScopeType;
import org.las.log.platform.visitor.infrastructure.VisitorMapper;
import org.las.log.platform.visitor.infrastructure.VisitorMapper.Row;
import org.las.log.platform.visitor.infrastructure.VisitorMapper.ScopeKey;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Scoped support is independent from membership and is consumed only with current resource-owned
 * admission.
 */
public final class VisitorAssignmentService {
    public record Capability(String key, String scopeType, boolean ownerAvailable) {}

    public record Overview(
            UUID principalId,
            String issuer,
            UUID subject,
            String revision,
            List<VisitorAssignment> assignments) {}

    public record AuthorityProof(
            boolean candidate,
            VisitorResourceOwner.Resource resource,
            VisitorResourceOwner.Resource readable,
            Instant supportUntil) {}

    private final VisitorMapper mapper;
    private final GameExecutionQuery executions;
    private final EntryMapper entry;
    private final GovernanceMapper governance;
    private final VisitorResourceRegistry resources;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final PasswordEvidenceCustody passwords;
    private final Clock clock;
    private final String issuer;
    private final TransactionTemplate tx;
    private final TransactionTemplate auditTx;

    public VisitorAssignmentService(
            VisitorMapper mapper,
            GameExecutionQuery executions,
            EntryMapper entry,
            GovernanceMapper governance,
            VisitorResourceRegistry resources,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            Clock clock,
            String issuer,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.executions = executions;
        this.entry = entry;
        this.governance = governance;
        this.resources = resources;
        this.access = access;
        this.sessions = sessions;
        this.passwords = passwords;
        this.clock = clock;
        this.issuer = issuer;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        auditTx = new TransactionTemplate(transactions);
        auditTx.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public List<Capability> catalog(EntryActor actor) {
        return browser(
                actor,
                List.of(),
                true,
                false,
                () ->
                        java.util.Arrays.stream(VisitorCapability.values())
                                .map(
                                        c ->
                                                new Capability(
                                                        c.key(),
                                                        c.scopeType().name(),
                                                        resources.available(c)))
                                .toList());
    }

    public Overview target(EntryActor actor, UUID principal) {
        return browser(
                actor,
                List.of(),
                true,
                false,
                () -> {
                    var target = targetProfile(principal, false);
                    return new Overview(
                            principal,
                            target.issuer(),
                            target.subject(),
                            Long.toString(governance.lockGate().revision()),
                            views(bounded(principal)));
                });
    }

    <T> T readAssignmentHistory(
            EntryActor actor, java.util.function.BiFunction<UUID, Instant, T> work) {
        return browser(
                actor,
                List.of(),
                true,
                false,
                () -> {
                    UUID caller = principal(actor).id();
                    if (entry.profileSuppressed(caller))
                        throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                    return work.apply(caller, now());
                });
    }

    public List<VisitorAssignment> own(EntryActor actor) {
        return browser(actor, List.of(), false, false, () -> views(bounded(principal(actor).id())));
    }

    public VisitorAssignment create(
            EntryActor actor,
            UUID principal,
            String key,
            UUID scopeId,
            Instant expires,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                null,
                requestId,
                () -> {
                    var capability = VisitorCapability.from(key);
                    validate(reason, confirmed, expected);
                    if (principal == null || scopeId == null) invalid();
                    preflight(actor);
                    var target = targetProfile(principal, true);
                    var observed = access.current(target.subject());
                    return browser(
                            actor,
                            List.of(observed),
                            true,
                            true,
                            () -> {
                                requireExpected(expected);
                                var current = targetProfile(principal, true);
                                if (!current.equals(target))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                var scope = resources.scope(capability, scopeId);
                                if (!scope.assignable())
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                org.las.log.authorization.PeopleAdmission.requireTarget(
                                        entry.profileWithReadiness(principal).ready());
                                reconcile(principal, capability, scope);
                                scope = resources.scope(capability, scopeId);
                                if (bounded(principal).size() >= 100)
                                    throw new ApiException(
                                            ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                                Instant time = now();
                                future(expires, time);
                                var row =
                                        new Row(
                                                BusinessIds.at(time),
                                                principal,
                                                key,
                                                capability.scopeType().name(),
                                                scopeId,
                                                time,
                                                precision(expires),
                                                "ACTIVE",
                                                0,
                                                null);
                                require(mapper.insert(row));
                                scope =
                                        resources.changed(
                                                principal,
                                                capability,
                                                scope,
                                                effective(principal, capability, scopeId));
                                record(
                                        actor,
                                        row,
                                        "CREATED",
                                        null,
                                        row.expiresAt(),
                                        reason,
                                        requestId);
                                future(row.expiresAt(), now());
                                if (!resources.scope(capability, scopeId).equals(scope))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                return view(row);
                            });
                });
    }

    public VisitorAssignment changeExpiry(
            EntryActor actor,
            UUID id,
            Instant expires,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return changeExpiryOutcome(actor, id, expires, reason, confirmed, expected, requestId)
                .data();
    }

    public GameExecutionStatus.Outcome<VisitorAssignment> changeExpiryOutcome(
            EntryActor actor,
            UUID id,
            Instant expires,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    validate(reason, confirmed, expected);
                    preflight(actor);
                    return browser(
                            actor,
                            List.of(),
                            true,
                            true,
                            () -> {
                                requireExpected(expected);
                                var row = existing(id);
                                targetProfile(row.principalId(), false);
                                active(row);
                                var capability = VisitorCapability.from(row.capability());
                                var scope = resources.scope(capability, row.scopeId());
                                if (!scope.assignable())
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                future(expires, now());
                                future(expires, row.createdAt());
                                if (Objects.equals(row.expiresAt(), precision(expires)))
                                    return ended(row);
                                if (expands(row.expiresAt(), precision(expires))) {
                                    org.las.log.authorization.PeopleAdmission.requireTarget(
                                            entry.profileWithReadiness(row.principalId()).ready());
                                }
                                reconcile(row.principalId(), capability, scope);
                                scope = resources.scope(capability, row.scopeId());
                                require(mapper.expiry(id, precision(expires)));
                                var updated = mapper.find(id);
                                scope =
                                        resources.changed(
                                                row.principalId(),
                                                capability,
                                                scope,
                                                effective(
                                                        row.principalId(),
                                                        capability,
                                                        row.scopeId()));
                                record(
                                        actor,
                                        updated,
                                        "EXPIRY_CHANGED",
                                        row.expiresAt(),
                                        updated.expiresAt(),
                                        reason,
                                        requestId);
                                active(updated);
                                if (!resources.scope(capability, row.scopeId()).equals(scope))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                return ended(updated);
                            });
                });
    }

    /**
     * Trusted immutable invitation grant, in the already authenticated redemption transaction; no
     * nested SSO/browser transaction.
     */
    public VisitorAssignment fromInvitation(
            EntryActor accepting,
            UUID principal,
            UUID invitation,
            String key,
            UUID scopeId,
            Instant expires,
            String requestId) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var source = entry.invitation(invitation);
        var identity = entry.findPrincipal(accepting.issuer(), accepting.subject());
        if (source == null
                || !source.kind().equals("SCOPED_VISITOR")
                || identity == null
                || !identity.id().equals(principal)
                || entry.redemption(invitation, principal) == null
                || !entry.invitationGrantMatches(invitation, key, scopeId, precision(expires)))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        principal(accepting);
        var capability = VisitorCapability.from(key);
        var scope = resources.scope(capability, scopeId);
        if (!scope.assignable()) throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
        reconcile(principal, capability, scope);
        scope = resources.scope(capability, scopeId);
        if (bounded(principal).size() >= 100)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        Instant time = now();
        future(expires, time);
        var row =
                new Row(
                        BusinessIds.at(time),
                        principal,
                        key,
                        capability.scopeType().name(),
                        scopeId,
                        time,
                        precision(expires),
                        "ACTIVE",
                        0,
                        null);
        require(mapper.insert(row));
        scope =
                resources.changed(
                        principal, capability, scope, effective(principal, capability, scopeId));
        record(
                accepting,
                row,
                "CREATED",
                null,
                row.expiresAt(),
                "INVITATION_ACCEPTED:" + invitation,
                requestId);
        future(row.expiresAt(), now());
        if (!resources.scope(capability, scopeId).equals(scope))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return view(row);
    }

    public void preflightInvitationCapacity(EntryActor actor, UUID expected, int additions) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive()
                || !principal(actor).id().equals(expected)
                || bounded(expected).size() + additions > 100)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    public OperationImpact revokeImpact(EntryActor actor, UUID id) {
        return browser(
                actor,
                List.of(),
                true,
                false,
                () -> {
                    var row = id == null ? null : mapper.find(id);
                    if (row == null || entry.profileSuppressed(row.principalId()))
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    targetProfile(row.principalId(), false);
                    var at = now();
                    if (!current(row, at)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    var capability = VisitorCapability.from(row.capability());
                    var scope = resources.scope(capability, row.scopeId());
                    int others = 0;
                    Instant next = row.expiresAt();
                    for (var alternative : bounded(row.principalId())) {
                        if (alternative.id().equals(id)
                                || !alternative.capability().equals(row.capability())
                                || !alternative.scopeId().equals(row.scopeId())
                                || !current(alternative, at)) continue;
                        others++;
                        var expiry = alternative.expiresAt();
                        if (expiry != null && (next == null || expiry.isBefore(next)))
                            next = expiry;
                    }
                    var effects = new ArrayList<OperationImpact.Effect>();
                    effects.add(OperationImpact.change("REVOKE_EXACT_VISITOR_ASSIGNMENT"));
                    effects.add(OperationImpact.preserved("OTHER_VISITOR_SUPPORT", others));
                    effects.add(OperationImpact.preserved("VISITOR_RETAINS_INDEPENDENT_RIGHTS"));
                    if (others == 0) {
                        switch (capability) {
                            case SERVER_ACCESS_QUALIFY -> {
                                effects.add(OperationImpact.change("LAST_SERVER_VISITOR_SOURCE"));
                                effects.add(
                                        OperationImpact.unknown("VISITOR_DEPENDENT_SERVER_TOTALS"));
                            }
                            case PROJECT_CONTENT_READ -> {
                                effects.add(OperationImpact.change("LAST_PROJECT_VISITOR_SOURCE"));
                                effects.add(
                                        OperationImpact.unknown(
                                                "VISITOR_DEPENDENT_PROJECT_TOTALS"));
                            }
                            default -> effects.add(OperationImpact.change("LAST_VISITOR_SOURCE"));
                        }
                    }
                    return new OperationImpact(
                                    "VISITOR_REVOKE",
                                    row.scopeId(),
                                    id,
                                    List.of(
                                            Long.toString(governance.lockGate().revision()),
                                            Long.toString(row.revision()),
                                            scope.revision()),
                                    OperationImpact.deadline(at, next),
                                    List.copyOf(effects))
                            .current(now());
                });
    }

    public VisitorAssignment revoke(
            EntryActor actor,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return revokeOutcome(actor, id, reason, confirmed, expected, requestId).data();
    }

    public GameExecutionStatus.Outcome<VisitorAssignment> revokeOutcome(
            EntryActor actor,
            UUID id,
            String reason,
            boolean confirmed,
            String expected,
            String requestId) {
        return mutation(
                actor,
                id,
                requestId,
                () -> {
                    validate(reason, confirmed, expected);
                    preflight(actor);
                    return browser(
                            actor,
                            List.of(),
                            true,
                            true,
                            () -> {
                                requireExpected(expected);
                                var row = existing(id);
                                targetProfile(row.principalId(), false);
                                if (row.state().equals("REVOKED")) return ended(row);
                                active(row);
                                var capability = VisitorCapability.from(row.capability());
                                var scope = resources.scope(capability, row.scopeId());
                                reconcile(row.principalId(), capability, scope);
                                require(mapper.end(id, "REVOKED", now()));
                                var ended = mapper.find(id);
                                resources.changed(
                                        row.principalId(),
                                        capability,
                                        scope,
                                        effective(row.principalId(), capability, row.scopeId()));
                                record(
                                        actor,
                                        ended,
                                        "REVOKED",
                                        row.expiresAt(),
                                        row.expiresAt(),
                                        reason,
                                        requestId);
                                resources.changed(
                                        row.principalId(),
                                        capability,
                                        scope,
                                        effective(row.principalId(), capability, row.scopeId()));
                                return ended(ended);
                            });
                });
    }

    private GameExecutionQuery.Counts executionCounts(Row row) {
        return row.scopeType().equals("SERVER")
                ? executions.forPrincipalOnServer(row.principalId(), row.scopeId())
                : executions.forPrincipal(row.principalId());
    }

    private GameExecutionStatus.Outcome<VisitorAssignment> ended(Row row) {
        return new GameExecutionStatus.Outcome<>(
                view(row), GameExecutionStatus.forMutation(executionCounts(row)));
    }

    private GameExecutionStatus execution(Row row) {
        return GameExecutionStatus.from(executionCounts(row));
    }

    public GameExecutionStatus executionStatus(EntryActor actor, UUID id, boolean own) {
        return browser(
                actor,
                List.of(),
                !own,
                false,
                () -> {
                    var row = existing(id);
                    if (own && !row.principalId().equals(principal(actor).id()))
                        throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    return execution(row);
                });
    }

    /**
     * Owning domain operation remains in the same fresh identity/resource/assignment transaction,
     * never reuses a detached ALLOW.
     */
    public <T> T withVisitorAccess(
            EntryActor actor,
            ScopeType resourceType,
            UUID resourceId,
            String key,
            Supplier<T> operation) {
        var capability = VisitorCapability.from(key);
        return browser(
                actor,
                List.of(),
                false,
                false,
                () -> {
                    var principal = principal(actor);
                    var resource = resources.resource(resourceType, resourceId, capability);
                    check(principal.id(), resource, capability);
                    VisitorResourceOwner.Resource readable =
                            capability == VisitorCapability.POLL_VOTE
                                    ? resources.resource(
                                            resourceType, resourceId, VisitorCapability.POLL_READ)
                                    : null;
                    if (readable != null)
                        check(principal.id(), readable, VisitorCapability.POLL_READ);
                    T result = operation.get();
                    check(principal.id(), resource, capability);
                    if (!resource.equals(resources.resource(resourceType, resourceId, capability)))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    if (readable != null) {
                        check(principal.id(), readable, VisitorCapability.POLL_READ);
                        if (!readable.equals(
                                resources.resource(
                                        resourceType, resourceId, VisitorCapability.POLL_READ)))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    }
                    return result;
                });
    }

    public int reconcileExpiredBatch(int limit) {
        if (limit < 1 || limit > 100)
            throw new IllegalArgumentException("Invalid visitor expiry batch");
        return tx.execute(
                status -> {
                    governance.lockGate();
                    var due = mapper.due(now(), limit);
                    int changed = 0;
                    for (var row : due) {
                        if (changed >= limit) break;
                        var capability = VisitorCapability.from(row.capability());
                        var scope = resources.scope(capability, row.scopeId());
                        changed += reconcile(row.principalId(), capability, scope, limit - changed);
                    }
                    return changed;
                });
    }

    /**
     * Owning command already pins its browser/authority and commits the actual reduction outcome.
     */
    public void reconcileScope(UUID principal, VisitorCapability capability, UUID scopeId) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        governance.lockGate();
        var scope = resources.scope(capability, scopeId);
        int changed = reconcile(principal, capability, scope);
        if (changed == 0 && effective(principal, capability, scopeId).isEmpty())
            resources.changed(principal, capability, scope, List.of());
    }

    private int reconcile(
            UUID principal, VisitorCapability capability, VisitorResourceOwner.Scope scope) {
        return reconcile(principal, capability, scope, 100);
    }

    private int reconcile(
            UUID principal,
            VisitorCapability capability,
            VisitorResourceOwner.Scope scope,
            int maximum) {
        int changed = 0;
        for (var row : mapper.scope(principal, capability.key(), scope.id())) {
            if (changed >= maximum) break;
            if (row.state().equals("ACTIVE")
                    && row.expiresAt() != null
                    && !now().isBefore(row.expiresAt())) {
                require(mapper.end(row.id(), "EXPIRED", now()));
                record(
                        null,
                        mapper.find(row.id()),
                        "EXPIRED",
                        row.expiresAt(),
                        row.expiresAt(),
                        "EXPIRATION",
                        row.id().toString());
                changed++;
            }
        }
        if (changed > 0)
            resources.changed(
                    principal, capability, scope, effective(principal, capability, scope.id()));
        return changed;
    }

    private void check(
            UUID principal, VisitorResourceOwner.Resource resource, VisitorCapability capability) {
        if (!eligible(principal, resource, capability))
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private boolean eligible(
            UUID principal, VisitorResourceOwner.Resource resource, VisitorCapability capability) {
        return supports(resource, capability)
                && mapper.scope(principal, capability.key(), resource.scope().id()).stream()
                        .anyMatch(this::current);
    }

    private static boolean supports(
            VisitorResourceOwner.Resource resource, VisitorCapability capability) {
        return resource.usable()
                && (capability == VisitorCapability.SERVER_ACCESS_QUALIFY
                        || resource.visitorAdmitted());
    }

    /**
     * Same visitor predicate as enforcement; caller pins identity/platform/profile before resolving
     * private resources.
     */
    public AuthorityProof authorityProof(
            UUID principal, ScopeType type, UUID resourceId, String key) {
        requireProofTransaction();
        var capability = VisitorCapability.from(key);
        return authorityProof(
                resources.read(),
                type,
                resourceId,
                capability,
                scope -> mapper.scope(principal, scope.capability(), scope.scopeId()));
    }

    private AuthorityProof authorityProof(
            VisitorResourceRegistry.Read owner,
            ScopeType type,
            UUID resourceId,
            VisitorCapability capability,
            Function<ScopeKey, List<Row>> grants) {
        var resource = owner.resource(type, resourceId, capability);
        var readable =
                capability == VisitorCapability.POLL_VOTE
                        ? owner.resource(type, resourceId, VisitorCapability.POLL_READ)
                        : null;
        return combineProof(resource, capability, readable, grants);
    }

    private AuthorityProof combineProof(
            VisitorResourceOwner.Resource resource,
            VisitorCapability capability,
            VisitorResourceOwner.Resource readable,
            Function<ScopeKey, List<Row>> grants) {
        var grant = grantWindow(resource, capability, grants);
        if (!grant.present()) return new AuthorityProof(false, resource, readable, null);
        Instant until = grant.until();
        if (readable != null) {
            var read = grantWindow(readable, VisitorCapability.POLL_READ, grants);
            if (!read.present()) return new AuthorityProof(false, resource, readable, null);
            var readUntil = read.until();
            if (until == null || (readUntil != null && readUntil.isBefore(until))) until = readUntil;
        }
        return new AuthorityProof(true, resource, readable, until);
    }

    public void recheckAuthorityProof(
            UUID principal, ScopeType type, UUID id, String key, AuthorityProof original) {
        requireSameProof(original, authorityProof(principal, type, id, key));
    }

    private static void requireSameProof(AuthorityProof original, AuthorityProof current) {
        if (!current.candidate()
                || !current.resource().equals(original.resource())
                || !Objects.equals(current.readable(), original.readable()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    public record PollScope(UUID id, UUID project, UUID server) {}

    /** A pending-decision scan prefetches grants, but resolves only the polls it visits. */
    public PollRead pollRead(UUID principal, List<PollScope> candidates) {
        requireProofTransaction();
        if (candidates.isEmpty() || candidates.size() > VisibleWindow.SCAN_LIMIT) invalid();
        return new PollRead(principal, candidates);
    }

    public final class PollRead implements AutoCloseable {
        private final UUID principal;
        private final Set<UUID> ids = new java.util.HashSet<>();
        private final GrantBatch initial;
        private VisitorResourceRegistry.Read owner;
        private VisitorResourceRegistry.Read finalOwner;
        private boolean open = true;

        private PollRead(UUID principal, List<PollScope> candidates) {
            this.principal = principal;
            var keys = new LinkedHashSet<ScopeKey>();
            for (var poll : candidates) {
                ids.add(poll.id());
                keys.add(new ScopeKey(VisitorCapability.POLL_READ.key(), poll.id()));
                keys.add(new ScopeKey(VisitorCapability.POLL_VOTE.key(), poll.id()));
                if (poll.project() != null)
                    keys.add(
                            new ScopeKey(VisitorCapability.PROJECT_CONTENT_READ.key(), poll.project()));
                if (poll.server() != null)
                    keys.add(new ScopeKey(VisitorCapability.SERVER_CONTENT_READ.key(), poll.server()));
            }
            initial = new GrantBatch(principal, keys);
        }

        public AuthorityProof prove(UUID id, VisitorCapability capability) {
            requirePoll(id, capability);
            if (owner == null) owner = resources.read();
            return authorityProof(owner, ScopeType.POLL, id, capability, initial::rows);
        }

        public void recheck(UUID id, VisitorCapability capability, AuthorityProof original) {
            requirePoll(id, capability);
            if (finalOwner == null) finalOwner = resources.read();
            requireSameProof(
                    original,
                    authorityProof(
                            finalOwner,
                            ScopeType.POLL,
                            id,
                            capability,
                            scope -> mapper.scope(principal, scope.capability(), scope.scopeId())));
        }

        private void requirePoll(UUID id, VisitorCapability capability) {
            requireProofTransaction();
            if (!open
                    || !ids.contains(id)
                    || (capability != VisitorCapability.POLL_READ
                            && capability != VisitorCapability.POLL_VOTE
                            && capability != VisitorCapability.PROJECT_CONTENT_READ
                            && capability != VisitorCapability.SERVER_CONTENT_READ)) invalid();
        }

        @Override
        public void close() {
            open = false;
        }
    }

    /** Exact server qualifications after the participation owner has pinned directory candidates. */
    public <T> T withServerQualifications(
            UUID principal, List<UUID> ids, Function<Set<UUID>, T> query) {
        requireProofTransaction();
        if (ids.size() > 100) invalid();
        if (ids.isEmpty()) return query.apply(Set.of());
        var initial = serverQualifications(principal, ids);
        var eligible = new LinkedHashSet<UUID>();
        initial.forEach((id, proof) -> {
            if (proof.candidate()) eligible.add(id);
        });
        T result = query.apply(Set.copyOf(eligible));
        if (!eligible.isEmpty()) {
            var current = serverQualifications(principal, List.copyOf(eligible));
            for (UUID id : eligible) requireSameProof(initial.get(id), current.get(id));
        }
        return result;
    }

    private Map<UUID, AuthorityProof> serverQualifications(UUID principal, List<UUID> ids) {
        var capability = VisitorCapability.SERVER_ACCESS_QUALIFY;
        var rows = resources.read().serverQualifications(ids);
        var keys = new LinkedHashSet<ScopeKey>();
        for (UUID id : ids) keys.add(new ScopeKey(capability.key(), id));
        var grants = new GrantBatch(principal, keys);
        var result = new LinkedHashMap<UUID, AuthorityProof>();
        rows.forEach((id, row) -> result.put(id, combineProof(row, capability, null, grants::rows)));
        return result;
    }

    private final class GrantBatch {
        private final UUID principal;
        private final Set<ScopeKey> keys;
        private Map<ScopeKey, List<Row>> byScope;

        private GrantBatch(UUID principal, Set<ScopeKey> keys) {
            this.principal = principal;
            this.keys = keys;
        }

        List<Row> rows(ScopeKey key) {
            // A child owner, never the scan's candidate, supplies the actual grant scope.
            if (!keys.contains(key)) return mapper.scope(principal, key.capability(), key.scopeId());
            if (byScope == null) {
                byScope = new HashMap<>();
                for (var row : mapper.scopes(principal, keys))
                    byScope.computeIfAbsent(
                                    new ScopeKey(row.capability(), row.scopeId()),
                                    ignored -> new ArrayList<>())
                            .add(row);
            }
            return byScope.getOrDefault(key, List.of());
        }
    }

    private static void requireProofTransaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private record GrantWindow(boolean present, Instant until) {
        private static final GrantWindow NONE = new GrantWindow(false, null);
        private static final GrantWindow UNBOUNDED = new GrantWindow(true, null);
    }

    private GrantWindow grantWindow(
            VisitorResourceOwner.Resource resource, VisitorCapability capability,
            Function<ScopeKey, List<Row>> grants) {
        if (!supports(resource, capability)) return GrantWindow.NONE;
        var rows = grants.apply(new ScopeKey(capability.key(), resource.scope().id()));
        Instant at = now();
        Instant until = null;
        for (var row : rows) {
            if (!current(row, at)) continue;
            var expiry = row.expiresAt();
            if (expiry == null) return GrantWindow.UNBOUNDED;
            if (until == null || expiry.isAfter(until)) until = expiry;
        }
        return until == null ? GrantWindow.NONE : new GrantWindow(true, until);
    }

    private List<VisitorAssignment> effective(
            UUID principal, VisitorCapability capability, UUID scope) {
        return mapper.scope(principal, capability.key(), scope).stream()
                .filter(this::current)
                .map(this::view)
                .toList();
    }

    private boolean current(Row row) {
        return current(row, now());
    }

    private static boolean current(Row row, Instant at) {
        return row.state().equals("ACTIVE")
                && !at.isBefore(row.createdAt())
                && (row.expiresAt() == null || at.isBefore(row.expiresAt()));
    }

    private void active(Row row) {
        if (!current(row)) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private Row existing(UUID id) {
        var row = id == null ? null : mapper.lock(id);
        if (row == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    private List<Row> bounded(UUID principal) {
        var rows = mapper.list(principal);
        if (rows.size() > 100) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return rows;
    }

    private List<VisitorAssignment> views(List<Row> rows) {
        return rows.stream().map(this::view).toList();
    }

    private VisitorAssignment view(Row row) {
        return new VisitorAssignment(
                row.id(),
                row.capability(),
                row.scopeType(),
                row.scopeId(),
                row.state().equals("ACTIVE") && !current(row) ? "EXPIRED" : row.state(),
                row.expiresAt(),
                Long.toString(row.revision()),
                resources.available(VisitorCapability.from(row.capability())));
    }

    private <T> T browser(
            EntryActor actor,
            List<SsoAccessObservation> other,
            boolean admin,
            boolean recent,
            Supplier<T> work) {
        var observed = access.current(actor.subject());
        if (!issuer.equals(actor.issuer()) || !issuer.equals(observed.issuer()))
            throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var evidence = new java.util.ArrayList<>(other);
        evidence.add(observed);
        return access.withCurrentAll(
                evidence,
                () ->
                        sessions.withCurrentLogin(
                                actor.login(),
                                login -> {
                                    if (!login.issuer().equals(actor.issuer())
                                            || !login.subject().equals(actor.subject()))
                                        throw new ApiException(
                                                ApiErrorCode.AUTHENTICATION_REQUIRED);
                                    if (observed.state().decision()
                                            != SsoAccessState.Decision.ALLOWED)
                                        throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                                    if (entry.pinLoginEpoch(
                                                    login.loginId(),
                                                    login.processGeneration(),
                                                    observed.state().stateEpoch())
                                            != 1)
                                        throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
                                    Supplier<T> command =
                                            () -> {
                                                if (admin) governance.lockGate();
                                                else if (!entry.shareGate())
                                                    throw new ApiException(
                                                            ApiErrorCode
                                                                    .AUTHORIZATION_STATE_UNAVAILABLE);
                                                var principal = principal(actor);
                                                if (!admin && !entry.shareProfile(principal.id()))
                                                    throw new ApiException(
                                                            ApiErrorCode
                                                                    .AUTHORIZATION_STATE_UNAVAILABLE);
                                                var profile =
                                                        entry.profileWithReadiness(principal.id());
                                                if (admin)
                                                    org.las.log.platform.PlatformAuthority
                                                            .require(
                                                                    "platform.visitor_access.manage",
                                                                    principal,
                                                                    profile == null
                                                                            ? null
                                                                            : profile.base(),
                                                                    entry.activeAdministrator(
                                                                            principal.id()));
                                                org.las.log.authorization.PeopleAdmission
                                                        .requireCaller(profile.ready());
                                                return work.get();
                                            };
                                    if (!recent) return command.get();
                                    try {
                                        return passwords.withRecent(actor.login(), command);
                                    } catch (SecurityStateException expired) {
                                        throw new ApiException(
                                                ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
                                    }
                                }));
    }

    private void preflight(EntryActor actor) {
        browser(actor, List.of(), true, false, () -> null);
    }

    private EntryMapper.Principal principal(EntryActor actor) {
        var principal = entry.findPrincipal(actor.issuer(), actor.subject());
        if (principal == null || principal.terminal())
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        var profile = entry.profile(principal.id());
        if (profile == null) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        if (profile.suspended()) throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        return principal;
    }

    private GovernanceMapper.Profile targetProfile(UUID id, boolean usable) {
        var target = id == null ? null : governance.profile(id);
        if (target == null || target.terminal())
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        if (!issuer.equals(target.issuer()))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (usable && target.suspended())
            throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
        return target;
    }

    private void requireExpected(String expected) {
        if (!Long.toString(governance.lockGate().revision()).equals(expected))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    private void record(
            EntryActor actor,
            Row row,
            String action,
            Instant before,
            Instant after,
            String reason,
            String requestId) {
        require(governance.advanceGate());
        long revision = governance.lockGate().revision();
        Instant time = now();
        UUID event = BusinessIds.at(time);
        var change =
                new VisitorMapper.Change(
                        event,
                        row.id(),
                        row.principalId(),
                        issuer,
                        actor == null ? null : actor.subject(),
                        action,
                        before,
                        after,
                        reason,
                        revision,
                        time,
                        time.atOffset(java.time.ZoneOffset.UTC).plusYears(2).toInstant());
        require(mapper.change(change));
        if (actor == null) require(mapper.systemAudit(change));
        else
            require(
                    entry.audit(
                            new PlatformJournal.Audit(
                                    event,
                                    actor.issuer(),
                                    actor.subject(),
                                    "VISITOR_ASSIGNMENT_" + action,
                                    row.id(),
                                    "SUCCEEDED",
                                    reason.startsWith("INVITATION_ACCEPTED:")
                                            ? "INVITATION_ACCEPTED"
                                            : "CHANGE_CONFIRMED",
                                    null,
                                    null,
                                    requestId,
                                    time,
                                    change.retainUntil())));
        var recipients = new java.util.TreeSet<UUID>();
        recipients.add(row.principalId());
        recipients.addAll(governance.administratorRecipientIds());
        for (UUID recipient : recipients)
            require(entry.publish(event, recipient, "VISITOR_ASSIGNMENT_CHANGED", time));
    }

    private <T> T mutation(EntryActor actor, UUID target, String requestId, Supplier<T> work) {
        try {
            return work.get();
        } catch (ApiException denied) {
            failure(actor, target, requestId, "DENIED", denied.code().name());
            throw denied;
        } catch (SecurityStateException ended) {
            failure(actor, target, requestId, "DENIED", "SESSION_EXPIRED");
            throw ended;
        } catch (SsoStateUnavailableException unavailable) {
            failure(actor, target, requestId, "UNAVAILABLE", "SSO_STATE_UNAVAILABLE");
            throw unavailable;
        } catch (RuntimeException failure) {
            failure(actor, target, requestId, "UNAVAILABLE", "AUTHORIZATION_STATE_UNAVAILABLE");
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private void failure(
            EntryActor actor, UUID target, String requestId, String outcome, String reason) {
        try {
            auditTx.execute(
                    status -> {
                        Instant time = now();
                        require(
                                entry.audit(
                                        new PlatformJournal.Audit(
                                                BusinessIds.at(time),
                                                actor.issuer(),
                                                actor.subject(),
                                                "VISITOR_ASSIGNMENT_ATTEMPT",
                                                target,
                                                outcome,
                                                reason,
                                                null,
                                                null,
                                                requestId,
                                                time,
                                                time.plusSeconds(90 * 86400L))));
                        return null;
                    });
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private static void validate(String reason, boolean confirmed, String expected) {
        if (!confirmed
                || reason == null
                || reason.isBlank()
                || reason.length() > 512
                || reason.chars().anyMatch(Character::isISOControl)
                || expected == null
                || !expected.matches("0|[1-9][0-9]{0,18}")) invalid();
        try {
            Long.parseLong(expected);
        } catch (NumberFormatException invalid) {
            invalid();
        }
    }

    private static void future(Instant expires, Instant lower) {
        if (expires != null && !precision(expires).isAfter(lower))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static boolean expands(Instant current, Instant requested) {
        return current != null && (requested == null || requested.isAfter(current));
    }

    private Instant now() {
        return precision(clock.instant());
    }

    private static Instant precision(Instant instant) {
        return instant == null ? null : instant.truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    private static void require(int count) {
        if (count != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
