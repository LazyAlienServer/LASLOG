package org.las.log.storage;

import java.util.*;
import org.apache.ibatis.annotations.*;

/** The complete physical inventory; domain authorization never comes from this catalog. */
@Mapper
public interface ContentFileMapper {
    record Blob(UUID fileId, UUID storeId, long size, String sha256) {}

    @Select("SELECT store_id FROM laslog.content_file_store WHERE singleton")
    UUID storeId();

    @Insert("INSERT INTO laslog.content_file_store VALUES(true,#{id})")
    int register(@Param("id") UUID id);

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

    @Select(
            """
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
            "SELECT count(*) AS files, COALESCE(sum(expected_size),0)::bigint AS bytes FROM laslog.content_file_deletions")
    @ConstructorArgs({
        @Arg(column = "files", javaType = long.class),
        @Arg(column = "bytes", javaType = long.class)
    })
    ContentStorageOperations.Inventory pending();
}
