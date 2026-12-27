package org.las.log.work;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WorkFileMapper {
    @Select(
            """
            SELECT NOT EXISTS (SELECT 1 FROM laslog.content_files c WHERE c.owner_kind='WORK'
                        AND NOT EXISTS (SELECT 1 FROM laslog.work_files f WHERE f.file_id=c.file_id
                            AND f.work_id=c.owner_id AND f.store_id=c.store_id AND f.size=c.size
                            AND f.sha256=c.sha256 AND f.state=c.state))
                    AND NOT EXISTS (SELECT 1 FROM laslog.work_files f WHERE NOT EXISTS
                        (SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id))
            """)
    boolean fileCatalogConsistent();

    record File(
            UUID fileId,
            UUID workId,
            UUID uploaderPrincipalId,
            UUID storeId,
            String displayName,
            long size,
            String sha256,
            String state,
            Instant createdAt,
            String imageMediaType,
            Integer imageWidth,
            Integer imageHeight,
            String purposes) {
        public List<String> uses() {
            return purposes == null || purposes.isEmpty()
                    ? List.of()
                    : List.of(purposes.split(","));
        }
    }

    record Summary(long total, long used, long unused) {}

    File find(@Param("work") UUID work, @Param("id") UUID id);

    List<File> lock(@Param("work") UUID work, @Param("ids") List<UUID> ids);

    List<File> list(
            @Param("work") UUID work,
            @Param("downloads") boolean downloads,
            @Param("purpose") String purpose,
            @Param("usage") String usage,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    Summary summary(@Param("work") UUID work);

    int insert(File file);

    int image(
            @Param("id") UUID id,
            @Param("media") String media,
            @Param("width") int width,
            @Param("height") int height);

    List<UUID> purpose(@Param("work") UUID work, @Param("purpose") String purpose);

    int addUse(
            @Param("work") UUID work, @Param("file") UUID file, @Param("purpose") String purpose);

    int removeUse(
            @Param("work") UUID work, @Param("file") UUID file, @Param("purpose") String purpose);

    int deleting(@Param("work") UUID work, @Param("id") UUID id);

    int intent(@Param("file") File file, @Param("at") Instant at);
}
