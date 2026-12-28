package org.las.log.project;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectMembershipMapper {
    record Invitation(
            UUID invitationId,
            UUID projectId,
            UUID principalId,
            UUID issuerId,
            Instant issuedAt,
            Instant expiresAt,
            String state,
            long revision,
            Instant endedAt) {}

    record Operation(
            UUID operationId,
            UUID actorId,
            UUID projectId,
            UUID targetId,
            String action,
            String outcome,
            long managementVersion,
            long ownerSetVersion,
            Instant acceptedAt,
            Instant retainUntil) {}

    record Key(UUID operationId, String fingerprint, Instant expiresAt) {}

    record Target(
            UUID principalId, String displayName, String handle, boolean hasAvatar, String kind) {}

    ProjectMapper.Row lock(@Param("id") UUID id);

    ProjectMapper.Row share(@Param("id") UUID id);

    record ContentParent(
            long managementVersion,
            boolean visitorAdmission,
            boolean active,
            boolean deleting,
            boolean suspensionImposed,
            Instant suspensionUntil) {}

    ContentParent contentParent(@Param("id") UUID id);

    boolean keyLock(@Param("actor") UUID actor, @Param("key") String key);

    Key key(@Param("actor") UUID actor, @Param("key") String key);

    Operation operation(@Param("id") UUID id, @Param("actor") UUID actor);

    boolean operationNotificationRecorded(UUID id);

    int recordOperationNotification(@Param("id") UUID id, @Param("recorded") boolean recorded);

    int operationInsert(Operation row);

    int keyInsert(
            @Param("actor") UUID actor,
            @Param("key") String key,
            @Param("operation") UUID operation,
            @Param("fingerprint") String fingerprint,
            @Param("at") Instant at);

    Invitation invitation(@Param("id") UUID id);

    List<Invitation> invitations(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    int invite(Invitation row);

    int invitationState(
            @Param("id") UUID id, @Param("state") String state, @Param("at") Instant at);

    int join(
            @Param("membership") UUID membership,
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    int endMember(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("reason") String reason,
            @Param("at") Instant at);

    int endAdministrators(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    int endRoles(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    int advance(@Param("project") UUID project, @Param("at") Instant at);

    int change(
            @Param("event") UUID event,
            @Param("project") UUID project,
            @Param("actor") UUID actor,
            @Param("action") String action,
            @Param("target") UUID target,
            @Param("reason") String reason,
            @Param("at") Instant at,
            @Param("until") Instant until);

    List<UUID> owners(@Param("project") UUID project);

    record Membership(UUID principalId, UUID membershipId, Instant joinedAt) {}

    List<Target> invitationTargets(
            @Param("issuer") String issuer,
            @Param("project") UUID project,
            @Param("at") Instant at,
            @Param("search") org.las.log.authorization.CandidateSearch search,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<Target> qualifiedInvitationTargets(
            @Param("issuer") String issuer,
            @Param("project") UUID project,
            @Param("at") Instant at,
            @Param("principals") List<UUID> principals);

    boolean invited(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    Membership member(@Param("project") UUID project, @Param("principal") UUID principal);

    boolean executing(@Param("project") UUID project);

    List<org.las.log.platform.action.ActionItem> pendingActions(
            @Param("principal") UUID principal,
            @Param("at") Instant at,
            @Param("after") UUID after,
            @Param("limit") int limit);
}
