package org.las.log.work;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WorkMapper {
    record Row(
            UUID workId,
            String ownerType,
            UUID ownerPrincipalId,
            UUID projectId,
            UUID createdByPrincipalId,
            String title,
            String summary,
            String body,
            String state,
            boolean everPublished,
            String visibility,
            boolean visitorAdmission,
            long version,
            long filesVersion,
            long fileBytes,
            Instant createdAt,
            Instant updatedAt) {
        public UUID ownerId() {
            return ownerType.equals("PERSONAL") ? ownerPrincipalId : projectId;
        }
    }

    record Access(
            UUID workId,
            Row work,
            boolean readable,
            boolean manager,
            boolean owner,
            boolean creatorRead,
            boolean frozen,
            Instant supportUntil,
            boolean deleting,
            boolean parentFrozen,
            boolean visitorRead) {}

    Row find(@Param("id") UUID id);

    boolean ownerEligible(@Param("owner") UUID owner);

    Row lock(@Param("id") UUID id);

    List<UUID> lockReadParents(@Param("ids") List<UUID> ids);

    List<UUID> lockReadWorks(@Param("ids") List<UUID> ids);

    int create(Row row);

    int content(
            @Param("id") UUID id,
            @Param("title") String title,
            @Param("summary") String summary,
            @Param("body") String body,
            @Param("filesChanged") boolean filesChanged,
            @Param("at") Instant at);

    int state(@Param("id") UUID id, @Param("state") String state, @Param("at") Instant at);

    int visibility(
            @Param("id") UUID id, @Param("visibility") String visibility, @Param("at") Instant at);

    int admission(@Param("id") UUID id, @Param("enabled") boolean enabled, @Param("at") Instant at);

    int advance(@Param("id") UUID id, @Param("files") boolean files, @Param("at") Instant at);

    int inventory(@Param("id") UUID id, @Param("delta") long delta);

    Access access(
            @Param("id") UUID id,
            @Param("principal") UUID principal,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("at") Instant at);

    List<Access> list(
            @Param("principal") UUID principal,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("relationship") String relationship,
            @Param("ownerType") String ownerType,
            @Param("ownerId") UUID ownerId,
            @Param("state") String state,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit,
            @Param("at") Instant at);

    UUID cover(@Param("id") UUID id);

    record Cover(UUID workId, UUID fileId) {}

    List<Cover> covers(@Param("rows") List<Access> rows);

    List<UUID> recipients(@Param("id") UUID id);

    record Integrity(UUID workId, String body, boolean valid, String inlineIds) {}

    List<Integrity> integrityPage(
            @Param("after") UUID after, @Param("limit") int limit, @Param("store") UUID store);
}
