package org.las.log.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ContentDeletionMapper {
    record Deletion(
            UUID storeId,
            UUID fileId,
            long expectedSize,
            String expectedSha256,
            Instant createdAt,
            int attempts,
            Instant retryAt,
            String lastCode) {}

    List<Deletion> intents(@Param("at") Instant at, @Param("limit") int limit);

    int completed(@Param("store") UUID store, @Param("file") UUID file);

    int deferBusy(@Param("store") UUID store, @Param("file") UUID file, @Param("at") Instant at);

    int failed(@Param("store") UUID store, @Param("file") UUID file, @Param("at") Instant at);
}
