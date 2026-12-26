package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;
import org.las.log.api.text.SearchTerms;
import org.las.log.server.ServerLink;
import org.las.log.server.ServerPerson;

@Mapper
public interface ServerMapper extends org.las.log.server.ServerScopes {
    record ReferenceGrant(UUID id, Instant until) {}

    List<ReferenceGrant> referenceGrants(
            @Param("principal") UUID principal,
            @Param("ids") java.util.Set<UUID> ids,
            @Param("at") Instant at);

    record Row(
            UUID id,
            String name,
            String summary,
            String state,
            String intake,
            long revision,
            UUID rulesId,
            long rulesVersion,
            Instant createdAt,
            Instant updatedAt) {}

    record ManagedServer(
            UUID id, String name, long revision, Instant assignmentStart, Instant assignmentEnd) {}

    record ManagedPresence(long rowCount, Instant latestStart, Instant earliestEnd) {}

    record Presentation(String connectionAddressOverride, String displayFields) {}

    record Rules(
            UUID id,
            UUID serverId,
            long version,
            String body,
            UUID publisher,
            Instant publishedAt) {}

    record Assignment(
            UUID id,
            UUID serverId,
            UUID principalId,
            Instant createdAt,
            Instant expiresAt,
            String state,
            Instant endedAt) {}

    record Receipt(String fingerprint, UUID serverId, Instant expiresAt) {}

    record Change(
            UUID id,
            UUID assignmentId,
            UUID serverId,
            UUID principalId,
            String actorKind,
            String issuer,
            UUID subject,
            String action,
            String reason,
            Instant time,
            Instant until) {}

    Row get(@Param("id") UUID id);

    Row lock(@Param("id") UUID id);

    Row share(@Param("id") UUID id);

    @Override
    Scope shareScope(@Param("id") UUID id);

    @Override
    List<Scope> shareScopes(@Param("ids") List<UUID> ids);

    @Override
    ActiveAssignment activeAssignment(
            @Param("server") UUID server,
            @Param("principal") UUID principal,
            @Param("time") Instant time);

    @Override
    List<UUID> shareActiveIds(@Param("ids") List<UUID> ids);

    List<Row> shareActiveRows(@Param("ids") List<UUID> ids);

    List<Row> shareOrderedRows(@Param("ids") List<UUID> ids);

    record SearchRow(UUID serverId, String name, String summary, int rank, Instant supportUntil) {}

    List<SearchRow> searchParticipants(
            @Param("principal") UUID principal,
            @Param("member") boolean member,
            @Param("at") Instant at,
            @Param("search") SearchTerms search,
            @Param("limit") int limit);

    List<ManagedServer> managed(
            @Param("principal") UUID principal,
            @Param("platform") boolean platform,
            @Param("time") Instant time);

    ManagedPresence managedPresence(
            @Param("principal") UUID principal,
            @Param("platform") boolean platform,
            @Param("time") Instant time);

    boolean atServerLimit(@Param("limit") int limit);

    boolean atAssignmentLimit(@Param("server") UUID server, @Param("limit") int limit);

    int insert(Row row);

    int profile(
            @Param("id") UUID id,
            @Param("name") String name,
            @Param("summary") String summary,
            @Param("time") Instant time);

    int advance(@Param("id") UUID id, @Param("time") Instant time);

    Presentation presentation(@Param("id") UUID id);

    int updatePresentation(
            @Param("id") UUID id,
            @Param("address") String address,
            @Param("fields") String fields,
            @Param("time") Instant time);

    int intake(@Param("id") UUID id, @Param("intake") String intake, @Param("time") Instant time);

    Rules rules(@Param("id") UUID id);

    int insertRules(Rules rules);

    int currentRules(
            @Param("id") UUID id,
            @Param("rules") UUID rules,
            @Param("version") long version,
            @Param("time") Instant time);

    List<ServerLink> links(@Param("id") UUID id);

    int clearLinks(@Param("id") UUID id);

    int insertLinks(@Param("id") UUID id, @Param("links") List<ServerLink> links);

    List<Assignment> assignments(@Param("server") UUID server);

    List<ServerPerson> people(@Param("ids") List<UUID> ids);

    Assignment assignment(@Param("id") UUID id);

    Assignment lockAssignment(@Param("id") UUID id);

    Assignment effective(
            @Param("server") UUID server,
            @Param("principal") UUID principal,
            @Param("time") Instant time);

    int insertAssignment(Assignment assignment);

    int end(@Param("id") UUID id, @Param("state") String state, @Param("time") Instant time);

    List<Assignment> activeFor(@Param("principal") UUID principal);

    List<Assignment> due(@Param("time") Instant time, @Param("limit") int limit);

    int history(Change change);

    int systemAudit(Change change);

    boolean lockKey(@Param("key") String key);

    Receipt receipt(@Param("actor") UUID actor, @Param("key") String key);

    int receiptInsert(
            @Param("actor") UUID actor,
            @Param("key") String key,
            @Param("fingerprint") String fingerprint,
            @Param("server") UUID server,
            @Param("time") Instant time,
            @Param("until") Instant until);
}
