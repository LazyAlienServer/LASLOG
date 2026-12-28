package org.las.log.poll;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PollFileMapper {
    @Select(
            """
            SELECT NOT EXISTS (SELECT 1 FROM laslog.content_files c WHERE c.owner_kind='POLL'
                        AND NOT EXISTS (SELECT 1 FROM laslog.poll_files f
                            WHERE f.file_id=c.file_id AND f.poll_id=c.owner_id))
                    AND NOT EXISTS (SELECT 1 FROM laslog.poll_files f WHERE NOT EXISTS
                        (SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id))
            """)
    boolean fileCatalogConsistent();

    record File(
            UUID fileId,
            UUID pollId,
            String displayName,
            String mediaType,
            long size,
            String sha256,
            UUID storeId) {}

    @Select(
            "SELECT f.file_id,f.poll_id,f.display_name,f.media_type,c.size,c.sha256,c.store_id FROM laslog.poll_files f JOIN laslog.content_files c USING(file_id) WHERE f.poll_id=#{id} AND c.state='ACTIVE' ORDER BY file_id")
    @ConstructorArgs({
        @Arg(column = "file_id", javaType = UUID.class),
        @Arg(column = "poll_id", javaType = UUID.class),
        @Arg(column = "display_name", javaType = String.class),
        @Arg(column = "media_type", javaType = String.class),
        @Arg(column = "size", javaType = long.class),
        @Arg(column = "sha256", javaType = String.class),
        @Arg(column = "store_id", javaType = UUID.class)
    })
    List<File> list(@Param("id") UUID id);

    @Insert(
            "INSERT INTO laslog.content_files VALUES(#{file.fileId},'POLL',#{file.pollId},#{file.storeId},#{file.size},#{file.sha256},'ACTIVE',#{at})")
    int blob(@Param("file") File file, @Param("at") Instant at);

    @Insert("INSERT INTO laslog.poll_files VALUES(#{fileId},#{pollId},#{displayName},#{mediaType})")
    int insert(File file);

    @Delete("DELETE FROM laslog.poll_files WHERE poll_id=#{poll} AND file_id=#{file}")
    int delete(@Param("poll") UUID poll, @Param("file") UUID file);

    @Insert(
            "INSERT INTO laslog.content_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at) VALUES(#{file.storeId},#{file.fileId},#{file.size},#{file.sha256},#{at},#{at})")
    int intent(@Param("file") File file, @Param("at") Instant at);

    @Delete("DELETE FROM laslog.content_files WHERE file_id=#{file}")
    int erase(@Param("file") UUID file);
}
