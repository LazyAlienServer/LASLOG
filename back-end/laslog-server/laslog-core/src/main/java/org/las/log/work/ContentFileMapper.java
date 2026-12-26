package org.las.log.work;

import java.util.*;
import org.apache.ibatis.annotations.*;

/** The complete physical inventory; domain authorization never comes from this catalog. */
@Mapper
public interface ContentFileMapper {
    record Blob(UUID fileId, UUID storeId, long size, String sha256) {}

    record Usage(String ownerKind, String contentKind, long files, long bytes) {}

    record Pending(long files, long bytes) {}

    @Select("SELECT store_id FROM laslog.content_file_store WHERE singleton")
    UUID storeId();

    @Insert("INSERT INTO laslog.content_file_store VALUES(true,#{id})")
    int register(@Param("id") UUID id);

    @Select(
            "SELECT NOT EXISTS(SELECT 1 FROM laslog.content_files c WHERE (c.owner_kind='WORK' AND NOT EXISTS(SELECT 1 FROM laslog.work_files f WHERE f.file_id=c.file_id AND f.work_id=c.owner_id AND f.store_id=c.store_id AND f.size=c.size AND f.sha256=c.sha256 AND f.state=c.state)) OR(c.owner_kind='ANNOUNCEMENT' AND NOT EXISTS(SELECT 1 FROM laslog.announcement_files f WHERE f.file_id=c.file_id AND f.announcement_id=c.owner_id)) OR(c.owner_kind='POLL' AND NOT EXISTS(SELECT 1 FROM laslog.poll_files f WHERE f.file_id=c.file_id AND f.poll_id=c.owner_id))) AND NOT EXISTS(SELECT 1 FROM laslog.work_files f WHERE NOT EXISTS(SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id)) AND NOT EXISTS(SELECT 1 FROM laslog.announcement_files f WHERE NOT EXISTS(SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id AND c.owner_kind='ANNOUNCEMENT' AND c.owner_id=f.announcement_id AND c.state='ACTIVE')) AND NOT EXISTS(SELECT 1 FROM laslog.poll_files f WHERE NOT EXISTS(SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id AND c.owner_kind='POLL' AND c.owner_id=f.poll_id AND c.state='ACTIVE')) AND NOT EXISTS(SELECT 1 FROM laslog.announcement_revision_files r JOIN laslog.announcement_files f USING(file_id) WHERE r.announcement_id<>f.announcement_id) AND NOT EXISTS(SELECT 1 FROM laslog.announcement_draft_files d JOIN laslog.announcement_files f USING(file_id) WHERE d.announcement_id<>f.announcement_id) AND NOT EXISTS(SELECT 1 FROM (SELECT r.revision_id,count(*) AS total,sum(c.size) AS bytes,max(c.size) AS largest FROM laslog.announcement_revision_files r JOIN laslog.content_files c USING(file_id) GROUP BY r.revision_id UNION ALL SELECT d.announcement_id,count(*),sum(c.size),max(c.size) FROM laslog.announcement_draft_files d JOIN laslog.content_files c USING(file_id) GROUP BY d.announcement_id UNION ALL SELECT f.poll_id,count(*),sum(c.size),max(c.size) FROM laslog.poll_files f JOIN laslog.content_files c USING(file_id) GROUP BY f.poll_id) refs WHERE total>10 OR bytes>50000000 OR largest>20000000) AND NOT EXISTS(SELECT 1 FROM laslog.poll_ballot_choices c JOIN laslog.poll_ballots b USING(ballot_id) WHERE c.poll_id<>b.poll_id) AND NOT EXISTS(SELECT 1 FROM laslog.poll_deidentified_choices c JOIN laslog.poll_deidentified_ballots b USING(ballot_id) WHERE c.poll_id<>b.poll_id)")
    boolean consistent();

    @Select(
            """
        SELECT NOT EXISTS (
          SELECT 1 FROM laslog.project_media_images i JOIN laslog.content_files c ON c.file_id=i.image_id
          WHERE c.owner_kind<>'PROJECT_MEDIA' OR c.owner_id<>i.project_id OR c.state<>'ACTIVE'
             OR c.size<=0
        ) AND NOT EXISTS (
          SELECT 1 FROM laslog.content_files c WHERE c.owner_kind='PROJECT_MEDIA'
          AND NOT EXISTS (SELECT 1 FROM laslog.project_media_images i WHERE i.image_id=c.file_id)
        )
        """)
    boolean projectMediaConsistent();

    @Select(
            "SELECT EXISTS(SELECT 1 FROM laslog.content_files WHERE file_id=#{id} AND state='ACTIVE')")
    boolean known(@Param("id") UUID id);

    @Select(
            "<script>SELECT file_id,store_id,size,sha256 FROM laslog.content_files WHERE state='ACTIVE' <if test='after != null'>AND file_id &gt; #{after}</if> ORDER BY file_id LIMIT #{limit}</script>")
    @ConstructorArgs({
        @Arg(column = "file_id", javaType = UUID.class, id = true),
        @Arg(column = "store_id", javaType = UUID.class),
        @Arg(column = "size", javaType = long.class),
        @Arg(column = "sha256", javaType = String.class)
    })
    List<Blob> active(@Param("after") UUID after, @Param("limit") int limit);

    @Select("""
            <script>
            WITH candidates(file_id) AS (
              VALUES <foreach collection="ids" item="id" separator=",">(CAST(#{id} AS uuid))</foreach>
            )
            SELECT file_id FROM candidates c
            WHERE EXISTS(SELECT 1 FROM laslog.content_files f WHERE f.file_id=c.file_id AND f.state='ACTIVE')
               OR EXISTS(SELECT 1 FROM laslog.content_file_deletions d WHERE d.file_id=c.file_id)
            </script>
            """)
    Set<UUID> trackedIds(@Param("ids") List<UUID> ids);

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
    List<Usage> usage();

    @Select(
            "SELECT count(*) AS files, COALESCE(sum(expected_size),0)::bigint AS bytes FROM laslog.content_file_deletions")
    @ConstructorArgs({
        @Arg(column = "files", javaType = long.class),
        @Arg(column = "bytes", javaType = long.class)
    })
    Pending pending();
}
