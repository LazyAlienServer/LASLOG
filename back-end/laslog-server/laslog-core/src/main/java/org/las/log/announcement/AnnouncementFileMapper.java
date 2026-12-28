package org.las.log.announcement;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AnnouncementFileMapper {
    @Select(
            """
            SELECT NOT EXISTS (SELECT 1 FROM laslog.content_files c WHERE c.owner_kind='ANNOUNCEMENT'
                        AND NOT EXISTS (SELECT 1 FROM laslog.announcement_files f
                            WHERE f.file_id=c.file_id AND f.announcement_id=c.owner_id))
                    AND NOT EXISTS (SELECT 1 FROM laslog.announcement_files f WHERE NOT EXISTS
                        (SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id))
            """)
    boolean fileCatalogConsistent();

    record File(
            UUID fileId,
            UUID announcementId,
            String displayName,
            String mediaType,
            long size,
            String sha256,
            UUID storeId) {}

    @Select(
            "SELECT f.file_id,f.announcement_id,f.display_name,f.media_type,c.size,c.sha256,c.store_id FROM laslog.announcement_files f JOIN laslog.content_files c USING(file_id) WHERE f.announcement_id=#{id} AND c.state='ACTIVE' ORDER BY f.file_id")
    @ConstructorArgs({
        @Arg(column = "file_id", javaType = UUID.class),
        @Arg(column = "announcement_id", javaType = UUID.class),
        @Arg(column = "display_name", javaType = String.class),
        @Arg(column = "media_type", javaType = String.class),
        @Arg(column = "size", javaType = long.class),
        @Arg(column = "sha256", javaType = String.class),
        @Arg(column = "store_id", javaType = UUID.class)
    })
    List<File> all(@Param("id") UUID id);

    @Select(
            "SELECT file_id FROM laslog.announcement_draft_files WHERE announcement_id=#{id} ORDER BY file_id")
    List<UUID> draft(@Param("id") UUID id);

    @Select(
            "SELECT file_id FROM laslog.announcement_revision_files WHERE revision_id=#{revision} ORDER BY file_id")
    List<UUID> revision(@Param("revision") UUID revision);

    @Insert(
            "INSERT INTO laslog.content_files VALUES(#{file.fileId},'ANNOUNCEMENT',#{file.announcementId},#{file.storeId},#{file.size},#{file.sha256},'ACTIVE',#{at})")
    int blob(@Param("file") File file, @Param("at") Instant at);

    @Insert(
            "INSERT INTO laslog.announcement_files VALUES(#{file.fileId},#{file.announcementId},#{actor},#{file.displayName},#{file.mediaType})")
    int insert(@Param("file") File file, @Param("actor") UUID actor);

    @Insert("INSERT INTO laslog.announcement_draft_files VALUES(#{id},#{file})")
    int attach(@Param("id") UUID id, @Param("file") UUID file);

    @Delete("DELETE FROM laslog.announcement_draft_files WHERE announcement_id=#{id}")
    int clearDraft(@Param("id") UUID id);

    @Insert(
            "INSERT INTO laslog.announcement_revision_files SELECT announcement_id,#{revision},file_id FROM laslog.announcement_draft_files WHERE announcement_id=#{id}")
    int freeze(@Param("id") UUID id, @Param("revision") UUID revision);

    @Insert(
            "INSERT INTO laslog.announcement_draft_files SELECT announcement_id,file_id FROM laslog.announcement_revision_files WHERE revision_id=#{revision}")
    int copyReferences(@Param("revision") UUID revision);

    @Select("SELECT laslog.discard_announcement_unreferenced(#{id},#{at})")
    int discard(@Param("id") UUID id, @Param("at") Instant at);
}
