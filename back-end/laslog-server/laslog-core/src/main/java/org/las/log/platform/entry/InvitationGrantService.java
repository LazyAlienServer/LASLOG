package org.las.log.platform.entry;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.platform.entry.infrastructure.InvitationGrantMapper;
import org.las.log.platform.visitor.VisitorAssignmentService;
import org.las.log.platform.visitor.VisitorCapability;
import org.las.log.platform.visitor.VisitorResourceRegistry;

/**
 * Source snapshots participate in the owning invitation transaction; never start another
 * browser/SSO transaction.
 */
public final class InvitationGrantService {
    public record View(String capability, String scopeType, UUID scopeId, Instant expiresAt) {}

    private final InvitationGrantMapper mapper;
    private final VisitorResourceRegistry resources;
    private final VisitorAssignmentService assignments;
    private final Clock clock;

    public InvitationGrantService(
            InvitationGrantMapper mapper,
            VisitorResourceRegistry resources,
            VisitorAssignmentService assignments,
            Clock clock) {
        this.mapper = mapper;
        this.resources = resources;
        this.assignments = assignments;
        this.clock = clock;
    }

    public static List<InvitationGrant> canonical(List<InvitationGrant> grants) {
        if (grants == null || grants.size() > 10) invalid();
        var normalized = new java.util.ArrayList<InvitationGrant>();
        for (var grant : grants) {
            if (grant == null || grant.scopeId() == null) invalid();
            VisitorCapability.from(grant.capability());
            normalized.add(
                    new InvitationGrant(
                            grant.capability(),
                            grant.scopeId(),
                            grant.expiresAt() == null
                                    ? null
                                    : grant.expiresAt()
                                            .truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
        }
        if (normalized.stream().map(g -> g.capability() + ":" + g.scopeId()).distinct().count()
                != normalized.size()) invalid();
        return normalized.stream()
                .sorted(
                        java.util.Comparator.comparing(InvitationGrant::capability)
                                .thenComparing(g -> g.scopeId().toString()))
                .toList();
    }

    public void capture(UUID invitation, List<InvitationGrant> grants) {
        transaction();
        validate(grants);
        int position = 0;
        for (var grant : grants)
            require(
                    mapper.snapshot(
                            new InvitationGrantMapper.Snapshot(
                                    invitation,
                                    position++,
                                    grant.capability(),
                                    VisitorCapability.from(grant.capability()).scopeType().name(),
                                    grant.scopeId(),
                                    grant.expiresAt())));
        require(mapper.seal(invitation));
    }

    public List<View> views(UUID invitation) {
        return snapshots(invitation).stream()
                .map(s -> new View(s.capability(), s.scopeType(), s.scopeId(), s.expiresAt()))
                .toList();
    }

    public void preflight(EntryActor actor, UUID principal, UUID invitation) {
        transaction();
        var rows = snapshots(invitation);
        if (rows.isEmpty()) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        assignments.preflightInvitationCapacity(actor, principal, rows.size());
        validate(
                rows.stream()
                        .map(s -> new InvitationGrant(s.capability(), s.scopeId(), s.expiresAt()))
                        .toList());
    }

    public void recheck(UUID invitation) {
        transaction();
        validate(
                snapshots(invitation).stream()
                        .map(s -> new InvitationGrant(s.capability(), s.scopeId(), s.expiresAt()))
                        .toList());
    }

    public void apply(EntryActor actor, UUID principal, UUID invitation, String requestId) {
        transaction();
        var rows = snapshots(invitation);
        if (rows.isEmpty()) invalid();
        var grants =
                rows.stream()
                        .map(s -> new InvitationGrant(s.capability(), s.scopeId(), s.expiresAt()))
                        .toList();
        validate(grants);
        for (var row : rows) {
            var assignment =
                    assignments.fromInvitation(
                            actor,
                            principal,
                            invitation,
                            row.capability(),
                            row.scopeId(),
                            row.expiresAt(),
                            requestId);
            require(mapper.source(invitation, row.position(), principal, assignment.id()));
        }
        validate(grants);
    }

    private void validate(List<InvitationGrant> grants) {
        for (var grant : grants) {
            if (grant.expiresAt() != null && !clock.instant().isBefore(grant.expiresAt()))
                throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
            if (!resources
                    .scope(VisitorCapability.from(grant.capability()), grant.scopeId())
                    .assignable()) throw new ApiException(ApiErrorCode.INVITATION_UNAVAILABLE);
        }
    }

    private List<InvitationGrantMapper.Snapshot> snapshots(UUID invitation) {
        var rows = mapper.snapshots(invitation);
        if (rows.size() > 10) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return rows;
    }

    private static void transaction() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager
                .isActualTransactionActive())
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void require(int n) {
        if (n != 1) throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
