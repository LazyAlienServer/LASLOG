package org.las.log.platform.entry.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.entry.InvitationHistory;

@Mapper
public interface InvitationHistoryMapper {
    record RedemptionRow(
            UUID principalId,
            UUID visiblePrincipalId,
            String handle,
            Instant redeemedAt,
            String relationship,
            String activationState,
            String activationReason,
            Instant activateBefore,
            Instant completedAt)
            implements AdminHistoryPage.Positioned {
        @Override
        public Instant positionTime() {
            return redeemedAt;
        }

        @Override
        public UUID positionId() {
            return principalId;
        }

        public InvitationHistory.Redemption view() {
            return new InvitationHistory.Redemption(
                    visiblePrincipalId,
                    handle,
                    redeemedAt,
                    relationship,
                    activationState,
                    activationReason,
                    activateBefore,
                    completedAt);
        }
    }

    List<InvitationHistory.Invitation> list(
            @Param("issuer") String issuer,
            @Param("now") Instant now,
            @Param("filter") InvitationHistory.Filter filter,
            @Param("position") AdminHistoryPage.Position position,
            @Param("limit") int limit);

    InvitationHistory.Invitation detail(
            @Param("issuer") String issuer, @Param("id") UUID id, @Param("now") Instant now);

    List<RedemptionRow> redemptions(
            @Param("issuer") String issuer,
            @Param("id") UUID id,
            @Param("position") AdminHistoryPage.Position position,
            @Param("limit") int limit);
}
