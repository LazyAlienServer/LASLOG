package org.las.log.platform.entry;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.entry.infrastructure.InvitationHistoryMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Service
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
public final class InvitationHistory {
    private static final Set<String> KINDS =
            Set.of("MEMBER_INVITATION", "BASIC_VISITOR", "SCOPED_VISITOR");
    private static final Set<String> STATES = Set.of("ACTIVE", "EXPIRED", "EXHAUSTED", "REVOKED");

    public record Filter(
            String kind,
            UUID issuerPrincipalId,
            String state,
            Instant createdFrom,
            Instant createdBefore) {}

    public record Invitation(
            UUID invitationId,
            String kind,
            UUID issuerPrincipalId,
            String issuerHandle,
            UUID targetPrincipalId,
            int maxRedemptions,
            int redeemedCount,
            Instant createdAt,
            Instant expiresAt,
            String state,
            Instant revokedAt,
            UUID revokedByPrincipalId,
            boolean hasAttachments,
            boolean canRevoke)
            implements AdminHistoryPage.Positioned {
        @Override
        public Instant positionTime() {
            return createdAt;
        }

        @Override
        public UUID positionId() {
            return invitationId;
        }
    }

    public record Redemption(
            UUID recipientPrincipalId,
            String recipientHandle,
            Instant redeemedAt,
            String relationship,
            String activationState,
            String activationReason,
            Instant activateBefore,
            Instant completedAt) {}

    public record Redemptions(Invitation invitation, List<Redemption> items, String nextCursor) {}

    private final PlatformEntryService entry;
    private final InvitationHistoryMapper mapper;
    private final ProtectedCursor cursors;

    public InvitationHistory(
            PlatformEntryService entry, InvitationHistoryMapper mapper, ProtectedCursor cursors) {
        this.entry = entry;
        this.mapper = mapper;
        this.cursors = cursors;
    }

    public AdminHistoryPage<Invitation> list(
            EntryActor actor, Filter filter, Integer limit, String cursor, String requestId) {
        return entry.readInvitationHistory(
                actor,
                null,
                requestId,
                (caller, now) -> {
                    if ((filter.kind() != null && !KINDS.contains(filter.kind()))
                            || (filter.state() != null && !STATES.contains(filter.state()))
                            || (filter.createdFrom() != null
                                    && filter.createdBefore() != null
                                    && !filter.createdFrom().isBefore(filter.createdBefore())))
                        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
                    return AdminHistoryPage.read(
                            cursors,
                            actor,
                            caller,
                            "INVITATION_HISTORY",
                            filter.toString(),
                            limit,
                            cursor,
                            (position, size) ->
                                    mapper.list(actor.issuer(), now, filter, position, size));
                });
    }

    public Redemptions redemptions(
            EntryActor actor, UUID id, Integer limit, String cursor, String requestId) {
        return entry.readInvitationHistory(
                actor,
                id,
                requestId,
                (caller, now) -> {
                    var invitation = mapper.detail(actor.issuer(), id, now);
                    if (invitation == null) throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                    var page =
                            AdminHistoryPage.read(
                                    cursors,
                                    actor,
                                    caller,
                                    "INVITATION_REDEMPTIONS",
                                    id.toString(),
                                    limit,
                                    cursor,
                                    (position, size) ->
                                            mapper.redemptions(actor.issuer(), id, position, size));
                    return new Redemptions(
                            invitation,
                            page.items().stream()
                                    .map(InvitationHistoryMapper.RedemptionRow::view)
                                    .toList(),
                            page.nextCursor());
                });
    }
}
