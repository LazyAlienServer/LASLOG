package org.las.log.project;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectOwnerMapper {
    record Owner(UUID principalId, Instant establishedAt, String source) {}

    record Proposal(
            UUID proposalId,
            UUID projectId,
            UUID proposerId,
            UUID candidatePrincipalId,
            long ownerSetVersion,
            String state,
            long revision,
            Instant createdAt,
            Instant endedAt) {}

    record Response(UUID principalId, String response, Instant respondedAt, long ownerSetVersion) {}

    List<Owner> owners(
            @Param("project") UUID project, @Param("after") UUID after, @Param("limit") int limit);

    List<Proposal> proposals(
            @Param("project") UUID project,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    Proposal proposal(@Param("id") UUID id);

    List<Response> responses(@Param("proposal") UUID proposal);

    int propose(Proposal row);

    int respond(
            @Param("proposal") UUID proposal,
            @Param("principal") UUID principal,
            @Param("response") String response,
            @Param("ownerSetVersion") long ownerSetVersion,
            @Param("at") Instant at);

    int finish(
            @Param("proposal") UUID proposal,
            @Param("state") String state,
            @Param("at") Instant at);

    int touch(@Param("proposal") UUID proposal);

    boolean unanimous(
            @Param("proposal") UUID proposal,
            @Param("project") UUID project,
            @Param("ownerSetVersion") long ownerSetVersion);

    boolean pendingCandidate(@Param("project") UUID project, @Param("candidate") UUID candidate);

    boolean currentMember(@Param("project") UUID project, @Param("principal") UUID principal);

    int add(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("source") String source,
            @Param("at") Instant at);

    int remove(@Param("project") UUID project, @Param("principal") UUID principal);

    int advance(@Param("project") UUID project, @Param("at") Instant at);

    String archiveReason(@Param("project") UUID project);

    boolean deletionExecuting(@Param("project") UUID project);

    List<org.las.log.platform.action.ActionItem> pendingActions(
            @Param("principal") UUID principal,
            @Param("at") Instant at,
            @Param("after") UUID after,
            @Param("limit") int limit);
}
