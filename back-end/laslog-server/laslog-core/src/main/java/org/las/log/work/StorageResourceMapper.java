package org.las.log.work;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;

/** Aggregates authorized inventory metadata, never file paths or retained evidence. */
@Mapper
public interface StorageResourceMapper {
    record Row(
            String kind,
            UUID id,
            String title,
            UUID projectId,
            long files,
            long bytes,
            long imageFiles,
            long imageBytes,
            Instant authorityUntil) {}

    record Query(
            String kind,
            UUID projectId,
            String search,
            boolean byFiles,
            Long after,
            String afterKind,
            UUID afterId,
            UUID exact,
            int limit,
            UUID principal,
            Instant at) {}

    boolean visibleProject(UUID projectId);

    List<Row> page(Query query);
}
