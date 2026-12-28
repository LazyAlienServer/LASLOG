package org.las.log.gateway.binding.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.AdminHistoryPage;

@Mapper
public interface ManagedMinecraftHistoryMapper {
    record Row(
            UUID id,
            String mode,
            Instant confirmedAt,
            Instant endedAt,
            Instant retainedUntil,
            Instant createdAt)
            implements AdminHistoryPage.Positioned {
        @Override
        public Instant positionTime() {
            return createdAt;
        }

        @Override
        public UUID positionId() {
            return id;
        }
    }

    List<Row> connections(
            @Param("id") UUID target,
            @Param("cutoff") Instant cutoff,
            @Param("after") AdminHistoryPage.Position after,
            @Param("limit") int limit);
}
