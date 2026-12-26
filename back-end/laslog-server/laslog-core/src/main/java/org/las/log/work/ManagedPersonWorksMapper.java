package org.las.log.work;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.AdminHistoryPage;

@Mapper
public interface ManagedPersonWorksMapper {
    record Row(
            UUID workId,
            UUID projectId,
            String title,
            Instant evidenceUntil,
            boolean author,
            boolean contributor,
            Instant createdAt)
            implements AdminHistoryPage.Positioned {
        @Override
        public Instant positionTime() {
            return createdAt;
        }

        @Override
        public UUID positionId() {
            return workId;
        }
    }

    List<Row> list(
            @Param("id") UUID id,
            @Param("now") Instant at,
            @Param("after") AdminHistoryPage.Position after,
            @Param("limit") int limit);
}
