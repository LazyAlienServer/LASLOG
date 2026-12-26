package org.las.log.work;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.*;
import org.las.log.storage.ContentStorageOperations;

/** Aggregates authorized inventory metadata, never file paths or retained evidence. */
@Mapper
public interface StorageResourceMapper {
    @Select(
            """
            SELECT c.owner_kind, CASE WHEN COALESCE(w.image_media_type, a.media_type, p.media_type, i.media_type)
                IN ('image/jpeg', 'image/png', 'image/webp', 'image/gif') THEN 'IMAGE'
                ELSE 'OTHER_OR_UNCLASSIFIED' END AS content_kind,
                count(*) AS files, sum(c.size)::bigint AS bytes
            FROM laslog.content_files c
            LEFT JOIN laslog.work_files w ON c.owner_kind='WORK' AND w.file_id=c.file_id
            LEFT JOIN laslog.announcement_files a ON c.owner_kind='ANNOUNCEMENT' AND a.file_id=c.file_id
            LEFT JOIN laslog.poll_files p ON c.owner_kind='POLL' AND p.file_id=c.file_id
            LEFT JOIN laslog.project_media_images i ON c.owner_kind='PROJECT_MEDIA' AND i.image_id=c.file_id
            WHERE c.state='ACTIVE'
            GROUP BY 1, 2 ORDER BY 1, 2
            """)
    @ConstructorArgs({
        @Arg(column = "owner_kind", javaType = String.class),
        @Arg(column = "content_kind", javaType = String.class),
        @Arg(column = "files", javaType = long.class),
        @Arg(column = "bytes", javaType = long.class)
    })
    List<ContentStorageOperations.OriginalUsage> usage();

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
