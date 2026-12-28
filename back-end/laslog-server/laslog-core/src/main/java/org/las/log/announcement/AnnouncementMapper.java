package org.las.log.announcement;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;
import org.las.log.api.text.SearchTerms;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.bulletin.BulletinQuery;

@Mapper
public interface AnnouncementMapper {
    List<Row> publishedPreview(
            @Param("scope") String scope,
            @Param("scopeId") UUID scopeId,
            @Param("member") boolean member,
            @Param("at") Instant at,
            @Param("limit") int limit);

    record PublishedCandidate(
            UUID announcementId,
            String scopeKind,
            UUID serverId,
            UUID projectId,
            boolean visitorAdmission,
            Instant expiresAt,
            String priority,
            Instant updatedAt,
            long version)
            implements Audience {}

    List<PublishedCandidate> publishedCardCandidates(
            @Param("scope") String scope,
            @Param("scopeId") UUID scopeId,
            @Param("member") boolean member,
            @Param("at") Instant at,
            @Param("limit") int limit);

    record PublishedTitle(UUID announcementId, String title) {}

    List<PublishedTitle> publishedCardTitles(@Param("rows") List<PublishedCandidate> rows);

    record Row(
            UUID announcementId,
            String scopeKind,
            UUID serverId,
            UUID projectId,
            String state,
            boolean everPublished,
            UUID currentRevision,
            String priority,
            boolean requiresAck,
            boolean visitorAdmission,
            Instant expiresAt,
            Integer pinPosition,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant withdrawnAt,
            String withdrawalExplanation,
            UUID withdrawalAuditId)
            implements Audience {}

    record PageText(UUID announcementId, String title, String body, boolean referenceContent) {}

    List<PageText> pageTexts(@Param("rows") List<Row> rows);

    record Revision(
            UUID revisionId,
            UUID announcementId,
            long ordinal,
            String title,
            String body,
            Instant publishedAt,
            Instant endedAt,
            Instant retainUntil) {}

    record Ack(UUID principalId, Instant acknowledgedAt) {}

    record Operation(
            UUID operationId,
            UUID actorId,
            UUID announcementId,
            String action,
            UUID targetId,
            String outcome,
            Long version,
            Instant acceptedAt,
            Instant retainUntil) {}

    record Key(UUID operationId, String fingerprint, Instant replayUntil) {}

    Row find(@Param("id") UUID id);

    Row lock(@Param("id") UUID id);

    int insert(Row row);

    int update(Row row);

    AnnouncementDraft draft(@Param("id") UUID id);

    int draftPut(AnnouncementDraft text);

    int draftDelete(@Param("id") UUID id);

    Revision revision(@Param("id") UUID id);

    int revisionInsert(@Param("revision") Revision revision, @Param("summary") String summary);

    List<AnnouncementCenter.SearchRow> searchPublished(
            @Param("caller") Facts caller,
            @Param("search") SearchTerms search,
            @Param("at") Instant at,
            @Param("limit") int limit,
            @Param("offset") long offset);

    long countPublishedSearch(
            @Param("caller") Facts caller,
            @Param("search") SearchTerms search,
            @Param("at") Instant at);

    int endRevision(@Param("id") UUID id, @Param("at") Instant at, @Param("until") Instant until);

    List<Row> list(
            @Param("scope") String scope,
            @Param("scopeId") UUID scopeId,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<AnnouncementCenter.Row> center(
            @Param("caller") Facts caller,
            @Param("query") BulletinQuery query,
            @Param("offset") long offset,
            @Param("manageable") boolean manageable,
            @Param("at") Instant at);

    List<UUID> pinCenterPage(@Param("ids") List<UUID> ids);

    boolean scopeLock(@Param("scope") String scope, @Param("id") UUID id);

    List<Row> pins(@Param("scope") String scope, @Param("id") UUID id);

    int clearExpiredPins(
            @Param("scope") String scope, @Param("id") UUID id, @Param("at") Instant at);

    List<UUID> due(@Param("at") Instant at, @Param("limit") int limit);

    int ack(
            @Param("announcement") UUID announcement,
            @Param("revision") UUID revision,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    int endAcks(@Param("id") UUID id, @Param("until") Instant until);

    List<Ack> acks(
            @Param("revision") UUID revision,
            @Param("after") UUID after,
            @Param("limit") int limit);

    @Update(
            "UPDATE laslog.announcements SET pin_position=#{position},version=version+1,updated_at=#{at} WHERE announcement_id=#{id}")
    int pin(@Param("id") UUID id, @Param("position") Integer position, @Param("at") Instant at);

    @Select("SELECT laslog.delete_announcement_draft(#{id})")
    int deleteDraft(@Param("id") UUID id);

    @Select(
            "SELECT acknowledged_at FROM laslog.announcement_acknowledgements WHERE revision_id=#{revision} AND principal_id=#{principal}")
    Instant ownAck(@Param("revision") UUID revision, @Param("principal") UUID principal);

    AnnouncementCenter.ConfirmationProjection confirmation(
            @Param("id") UUID id, @Param("revision") UUID revision, @Param("at") Instant at);

    List<AnnouncementCenter.AudiencePerson> currentAckPage(
            @Param("id") UUID id,
            @Param("revision") UUID revision,
            @Param("after") UUID after,
            @Param("limit") int limit,
            @Param("at") Instant at);

    @Select("SELECT laslog.anchor_withdrawn_announcement(#{id})")
    int anchorWithdrawal(@Param("id") UUID id);

    boolean keyLock(@Param("actor") UUID actor, @Param("key") String key);

    Key key(@Param("actor") UUID actor, @Param("key") String key);

    int operation(Operation operation);

    Operation operationGet(@Param("id") UUID id, @Param("actor") UUID actor);

    int keyInsert(
            @Param("actor") UUID actor,
            @Param("key") String key,
            @Param("operation") UUID operation,
            @Param("fingerprint") String fingerprint,
            @Param("at") Instant at);

    int audit(
            @Param("event") UUID event,
            @Param("id") UUID id,
            @Param("actor") UUID actor,
            @Param("action") String action,
            @Param("target") UUID target,
            @Param("reason") String reason,
            @Param("at") Instant at,
            @Param("until") Instant until);

    interface Audience {
        UUID announcementId();

        String scopeKind();

        UUID serverId();

        UUID projectId();

        boolean visitorAdmission();
    }

    record PendingAction(
            UUID announcementId,
            String scopeKind,
            UUID serverId,
            UUID projectId,
            boolean visitorAdmission,
            UUID currentRevision,
            String title,
            Instant updatedAt,
            Instant expiresAt,
            long version)
            implements Audience {}

    List<PendingAction> pendingActions(
            @Param("principal") UUID principal,
            @Param("at") Instant at,
            @Param("after") UUID after,
            @Param("limit") int limit);
}
