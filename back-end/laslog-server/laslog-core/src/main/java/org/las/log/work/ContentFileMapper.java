package org.las.log.work;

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
            "SELECT NOT EXISTS(SELECT 1 FROM laslog.content_files c WHERE (c.owner_kind='WORK' AND NOT EXISTS(SELECT 1 FROM laslog.work_files f WHERE f.file_id=c.file_id AND f.work_id=c.owner_id AND f.store_id=c.store_id AND f.size=c.size AND f.sha256=c.sha256 AND f.state=c.state)) OR(c.owner_kind='ANNOUNCEMENT' AND NOT EXISTS(SELECT 1 FROM laslog.announcement_files f WHERE f.file_id=c.file_id AND f.announcement_id=c.owner_id)) OR(c.owner_kind='POLL' AND NOT EXISTS(SELECT 1 FROM laslog.poll_files f WHERE f.file_id=c.file_id AND f.poll_id=c.owner_id))) AND NOT EXISTS(SELECT 1 FROM laslog.work_files f WHERE NOT EXISTS(SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id)) AND NOT EXISTS(SELECT 1 FROM laslog.announcement_files f WHERE NOT EXISTS(SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id AND c.owner_kind='ANNOUNCEMENT' AND c.owner_id=f.announcement_id AND c.state='ACTIVE')) AND NOT EXISTS(SELECT 1 FROM laslog.poll_files f WHERE NOT EXISTS(SELECT 1 FROM laslog.content_files c WHERE c.file_id=f.file_id AND c.owner_kind='POLL' AND c.owner_id=f.poll_id AND c.state='ACTIVE')) AND NOT EXISTS(SELECT 1 FROM laslog.announcement_revision_files r JOIN laslog.announcement_files f USING(file_id) WHERE r.announcement_id<>f.announcement_id) AND NOT EXISTS(SELECT 1 FROM laslog.announcement_draft_files d JOIN laslog.announcement_files f USING(file_id) WHERE d.announcement_id<>f.announcement_id) AND NOT EXISTS(SELECT 1 FROM (SELECT r.revision_id,count(*) AS total,sum(c.size) AS bytes,max(c.size) AS largest FROM laslog.announcement_revision_files r JOIN laslog.content_files c USING(file_id) GROUP BY r.revision_id UNION ALL SELECT d.announcement_id,count(*),sum(c.size),max(c.size) FROM laslog.announcement_draft_files d JOIN laslog.content_files c USING(file_id) GROUP BY d.announcement_id UNION ALL SELECT f.poll_id,count(*),sum(c.size),max(c.size) FROM laslog.poll_files f JOIN laslog.content_files c USING(file_id) GROUP BY f.poll_id) refs WHERE total>10 OR bytes>50000000 OR largest>20000000) AND NOT EXISTS(SELECT 1 FROM laslog.poll_ballot_choices c JOIN laslog.poll_ballots b USING(ballot_id) WHERE c.poll_id<>b.poll_id) AND NOT EXISTS(SELECT 1 FROM laslog.poll_deidentified_choices c JOIN laslog.poll_deidentified_ballots b USING(ballot_id) WHERE c.poll_id<>b.poll_id)")
    boolean consistent();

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
            "<script>SELECT file_id FROM laslog.content_files WHERE state='ACTIVE' AND file_id IN <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach></script>")
    Set<UUID> activeIds(@Param("ids") List<UUID> ids);
}
