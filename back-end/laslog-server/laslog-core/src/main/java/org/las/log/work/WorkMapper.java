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
            boolean dailyManager,
            boolean coeditor,
            boolean frozen,
            Instant supportUntil,
            boolean deleting,
            boolean parentFrozen,
            boolean visitorRead,
            boolean referenceContent) {
        boolean canEdit() {
            return dailyManager || coeditor;
        }
    }

    Row find(@Param("id") UUID id);

    boolean ownerEligible(@Param("owner") UUID owner);

    Row lock(@Param("id") UUID id);

    List<UUID> lockReadParents(@Param("ids") List<UUID> ids);

    List<UUID> lockReadWorks(@Param("ids") List<UUID> ids);

    int create(Row row);

    int generatedSummary(@Param("id") UUID id, @Param("summary") String summary);

    List<String> tags(@Param("id") UUID id);

    int lockTags(@Param("id") UUID id, @Param("tags") List<WorkTags.Tag> tags);

    int removeTags(@Param("id") UUID id, @Param("tags") List<WorkTags.Tag> tags);

    int writeTags(@Param("id") UUID id, @Param("tags") List<WorkTags.Tag> tags);

    record CatalogueRow(
            UUID id,
            UUID projectId,
            String projectName,
            String title,
            String summary,
            String ownerType,
            String state,
            Instant publishedAt,
            Instant updatedAt,
            Instant sortTime,
            int rank,
            Instant supportUntil,
            boolean frozen,
            boolean deleting) {}

    record ContentTotals(
            long personal, long participating, long works, long likes, Instant supportUntil) {}

    List<UUID> contentParents(
            @Param("principal") UUID viewer,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("issuer") String issuer,
            @Param("person") UUID person,
            @Param("workspace") boolean workspace,
            @Param("at") Instant at,
            @Param("lock") boolean lock);

    ContentTotals contentTotals(
            @Param("principal") UUID viewer,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("issuer") String issuer,
            @Param("person") UUID person,
            @Param("workspace") boolean workspace,
            @Param("at") Instant at);

    List<CatalogueRow> catalogue(
            @Param("principal") UUID principal,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("issuer") String issuer,
            @Param("query") WorkCatalogue.Selection query,
            @Param("point") WorkCatalogue.Point point,
            @Param("limit") int limit,
            @Param("at") Instant at);

    record PlatformWork(
            UUID id,
            UUID projectId,
            String projectName,
            String title,
            String ownerType,
            String state,
            String visibility,
            boolean communityVisible,
            boolean deleting,
            Instant updatedAt) {}

    List<PlatformWork> platformList(
            @Param("principal") UUID principal,
            @Param("issuer") String issuer,
            @Param("filter") WorkCatalogue.GovernanceFilter filter,
            @Param("after") Instant after,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit,
            @Param("at") Instant at);

    record CatalogueAuthor(UUID workId, String handle, String displayName, long count) {}

    List<CatalogueAuthor> catalogueAuthors(@Param("ids") List<UUID> ids);

    List<Cover> catalogueCovers(@Param("ids") List<UUID> ids);

    record SearchPresentation(int position, String authorLabel, UUID coverFileId) {}

    List<SearchPresentation> searchPresentation(@Param("ids") List<UUID> ids);

    record CatalogueTag(UUID workId, String key, String label) {}

    List<CatalogueTag> catalogueTags(@Param("ids") List<UUID> ids);

    List<WorkCatalogue.TagSuggestion> tagSuggestions(
            @Param("principal") UUID principal,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("issuer") String issuer,
            @Param("query") WorkCatalogue.Selection query,
            @Param("tagPrefix") String tagPrefix,
            @Param("at") Instant at);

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

    record RosterCreditCount(UUID principalId, long count) {}

    List<RosterCreditCount> rosterCredits(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("issuer") String issuer,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("participants") List<UUID> participants,
            @Param("at") Instant at);

    List<Access> referenceTargets(
            @Param("ids") Collection<UUID> ids,
            @Param("principal") UUID principal,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("at") Instant at);

    List<Access> referenceSources(
            @Param("target") org.las.log.reference.ReferenceKey target,
            @Param("after") UUID after,
            @Param("limit") int limit,
            @Param("principal") UUID principal,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
            @Param("at") Instant at);

    List<UUID> mentionReaders(
            @Param("id") UUID id,
            @Param("ids") Set<UUID> ids,
            @Param("issuer") String issuer,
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

    record WorkspaceRow(
            UUID workId,
            UUID projectId,
            String title,
            String state,
            Instant createdAt,
            Instant updatedAt,
            long version,
            long filesVersion,
            boolean readable,
            boolean manager,
            boolean owner,
            boolean dailyManager,
            boolean coeditor,
            boolean frozen,
            Instant supportUntil,
            boolean deleting,
            boolean parentFrozen,
            boolean visitorRead) {}

    List<WorkspaceRow> workspacePreview(
            @Param("principal") UUID principal,
            @Param("member") boolean member,
            @Param("platform") boolean platform,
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
