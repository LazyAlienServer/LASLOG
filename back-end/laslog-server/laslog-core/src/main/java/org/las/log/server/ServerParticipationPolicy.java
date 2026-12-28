package org.las.log.server;

import java.util.*;
import java.util.function.Function;
import org.las.log.api.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.platform.visitor.*;
import org.las.log.server.infrastructure.ServerMapper;

/** Current participant audience is separate from management and never creates qualification. */
public final class ServerParticipationPolicy {
    public record Proof(ServerMapper.Row server, VisitorAssignmentService.AuthorityProof visitor) {}

    private final ServerMapper servers;
    private final VisitorResourceRegistry resources;
    private final VisitorAssignmentService visitors;

    public ServerParticipationPolicy(
            ServerMapper servers,
            VisitorResourceRegistry resources,
            VisitorAssignmentService visitors) {
        this.servers = servers;
        this.resources = resources;
        this.visitors = visitors;
    }

    public boolean qualificationOwnerAvailable() {
        return resources.available(VisitorCapability.SERVER_ACCESS_QUALIFY);
    }

    public boolean visitorQualified(Facts subject, UUID serverId) {
        return subject != null
                && subject.entered()
                && !subject.terminal()
                && !subject.suspended()
                && qualificationOwnerAvailable()
                && visitors.authorityProof(
                                subject.id(),
                                VisitorCapability.ScopeType.SERVER,
                                serverId,
                                "server.access.qualify")
                        .candidate();
    }

    /** Same ordered shared locks and final suppression check as resolve/recheck. */
    List<ServerMapper.Row> memberDirectory(Facts subject, List<ServerMapper.Row> candidates) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive()
                || !subject.entered()
                || subject.terminal()
                || subject.suspended()
                || !subject.member())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (candidates.isEmpty()) return List.of();
        var ids = candidates.stream().map(ServerMapper.Row::id).toList();
        var current = servers.shareActiveRows(ids);
        if (!current.isEmpty()
                && !current.equals(
                        servers.shareActiveRows(
                                current.stream().map(ServerMapper.Row::id).toList())))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return current;
    }

    <T> T visitorDirectory(
            Facts subject,
            List<ServerMapper.Row> candidates,
            Function<List<ServerMapper.Row>, T> query) {
        if (candidates.isEmpty()) return query.apply(List.of());
        // Discovery is UUID-ordered and the directory consumes its entire bounded page.
        var initial =
                servers.shareOrderedRows(candidates.stream().map(ServerMapper.Row::id).toList());
        var active = initial.stream().filter(row -> row.state().equals("ACTIVE")).toList();
        return visitors.withServerQualifications(
                subject.id(),
                active.stream().map(ServerMapper.Row::id).toList(),
                eligible -> {
                    var qualified =
                            active.stream().filter(row -> eligible.contains(row.id())).toList();
                    T result = query.apply(qualified);
                    if (!qualified.isEmpty()
                            && !qualified.equals(
                                    servers.shareOrderedRows(
                                            qualified.stream().map(ServerMapper.Row::id).toList())))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return result;
                });
    }

    /**
     * Batch member locks in directory order, including archived candidates for manager fallback.
     */
    public Set<UUID> memberActivityScopes(Facts subject, List<UUID> candidates) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive()
                || !subject.entered()
                || subject.terminal()
                || subject.suspended()
                || !subject.member())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (candidates.isEmpty()) return Set.of();
        var current = servers.shareOrderedRows(candidates);
        if (current.isEmpty()) return Set.of();
        if (!current.equals(
                servers.shareOrderedRows(current.stream().map(ServerMapper.Row::id).toList())))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        var active = new HashSet<UUID>();
        for (var row : current) if ("ACTIVE".equals(row.state())) active.add(row.id());
        return active;
    }

    public Proof resolve(Facts subject, UUID serverId) {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        if (subject == null || !subject.entered() || subject.terminal() || subject.suspended())
            return null;
        var row = servers.share(serverId);
        if (row == null || !row.state().equals("ACTIVE")) return null;
        if (subject.member()) return new Proof(row, null);
        if (!qualificationOwnerAvailable()) return null;
        var visitor =
                visitors.authorityProof(
                        subject.id(),
                        VisitorCapability.ScopeType.SERVER,
                        serverId,
                        "server.access.qualify");
        return visitor.candidate() ? new Proof(row, visitor) : null;
    }

    public Proof require(Facts subject, UUID serverId) {
        var proof = resolve(subject, serverId);
        if (proof == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return proof;
    }

    public void reconcileVisitor(UUID principal, UUID serverId) {
        visitors.reconcileScope(principal, VisitorCapability.SERVER_ACCESS_QUALIFY, serverId);
    }

    public void requireVisitorSupport(UUID principal, UUID serverId) {
        if (!visitors.authorityProof(
                        principal,
                        VisitorCapability.ScopeType.SERVER,
                        serverId,
                        "server.access.qualify")
                .candidate()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    public Proof requireEligibility(Facts subject, UUID serverId, String eligibility) {
        var proof = require(subject, serverId);
        if ("MEMBER".equals(eligibility)) {
            if (!subject.member()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
            return proof;
        }
        if (!"VISITOR".equals(eligibility))
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        var visitor =
                visitors.authorityProof(
                        subject.id(),
                        VisitorCapability.ScopeType.SERVER,
                        serverId,
                        "server.access.qualify");
        if (!visitor.candidate()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return new Proof(proof.server(), visitor);
    }

    public void recheckEligibility(Facts subject, Proof proof) {
        var row = servers.share(proof.server().id());
        if (row == null || !row.state().equals("ACTIVE"))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (proof.visitor() != null) {
            if (!visitors.authorityProof(
                            subject.id(),
                            VisitorCapability.ScopeType.SERVER,
                            row.id(),
                            "server.access.qualify")
                    .candidate()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        } else if (!subject.member()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    public void recheck(Facts subject, Proof proof) {
        var current = resolve(subject, proof.server().id());
        if (current == null || !current.server().equals(proof.server()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (proof.visitor() != null)
            visitors.recheckAuthorityProof(
                    subject.id(),
                    VisitorCapability.ScopeType.SERVER,
                    proof.server().id(),
                    "server.access.qualify",
                    proof.visitor());
    }
}
