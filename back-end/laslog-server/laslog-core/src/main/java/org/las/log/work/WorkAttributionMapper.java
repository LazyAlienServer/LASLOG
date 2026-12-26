package org.las.log.work;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WorkAttributionMapper {
    record Request(
            UUID requestId,
            UUID workId,
            UUID principalId,
            String type,
            Instant createdAt,
            Instant expiresAt,
            String state,
            long revision,
            UUID initiatorId,
            Instant endedAt,
            String authorEditBasis,
            UUID authorEditFor,
            Long authorEditForRevision) {
        boolean authorEditDisclosed() {
            return authorEditBasis != null;
        }
    }

    record Relation(
            UUID attributionId,
            UUID workId,
            UUID principalId,
            String type,
            long position,
            long revision,
            Instant acceptedAt,
            UUID acceptedRequestId,
            UUID authorEditMembershipId) {}

    record Person(
            UUID principalId, String kind, String displayName, String handle, boolean hasAvatar) {}

    record Target(
            UUID principalId,
            String displayName,
            String handle,
            boolean hasAvatar,
            String kind,
            int projectRank) {}

    Request request(@Param("work") UUID work, @Param("id") UUID id);

    Request pending(@Param("work") UUID work, @Param("principal") UUID principal);

    record PersonalCredit(
            UUID workId,
            String ownerType,
            UUID ownerId,
            String type,
            UUID requestId,
            UUID attributionId,
            Instant occurredAt,
            Instant deadline,
            String state) {}

    List<PersonalCredit> ownRequests(
            @Param("principal") UUID principal,
            @Param("state") String state,
            @Param("at") Instant at,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    List<PersonalCredit> ownRelations(
            @Param("principal") UUID principal,
            @Param("work") UUID work,
            @Param("type") String type,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    List<Request> requests(
            @Param("work") UUID work,
            @Param("at") Instant at,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    long pendingCount(@Param("work") UUID work, @Param("at") Instant at);

    List<Request> due(@Param("at") Instant at, @Param("limit") int limit);

    List<Request> workDue(@Param("work") UUID work, @Param("at") Instant at);

    int insertRequest(Request request);

    int insertCreator(@Param("work") UUID work, @Param("id") UUID id);

    int transition(@Param("id") UUID id, @Param("state") String state, @Param("at") Instant at);

    Relation relation(@Param("work") UUID work, @Param("id") UUID id);

    boolean hasCredit(@Param("work") UUID work, @Param("principal") UUID principal);

    UUID avatarPrincipal(
            @Param("work") UUID work,
            @Param("principal") UUID principal,
            @Param("issuer") String issuer);

    List<Relation> relations(
            @Param("work") UUID work,
            @Param("afterPosition") Long afterPosition,
            @Param("limit") int limit);

    record AuthorEditBasis(UUID membership, String proof) {}

    AuthorEditBasis authorEditBasis(
            @Param("work") UUID work,
            @Param("inviter") UUID inviter,
            @Param("recipient") UUID recipient,
            @Param("at") Instant at);

    int accept(
            @Param("id") UUID id,
            @Param("request") Request request,
            @Param("at") Instant at,
            @Param("membership") UUID membership);

    int confirmAuthorEdit(@Param("request") Request request, @Param("membership") UUID membership);

    int remove(@Param("id") UUID id);

    boolean self(
            @Param("work") UUID work,
            @Param("principal") UUID principal,
            @Param("request") boolean request,
            @Param("at") Instant at);

    Instant selfDeadline(
            @Param("work") UUID work, @Param("principal") UUID principal, @Param("at") Instant at);

    List<Person> people(@Param("ids") List<UUID> ids);

    List<Target> targets(
            @Param("work") UUID work,
            @Param("project") UUID project,
            @Param("issuer") String issuer,
            @Param("search") org.las.log.authorization.CandidateSearch search,
            @Param("principal") UUID principal,
            @Param("at") Instant at,
            @Param("afterRank") Integer afterRank,
            @Param("after") UUID after,
            @Param("limit") int limit);

    int expiredAudit(
            @Param("event") UUID event,
            @Param("issuer") String issuer,
            @Param("work") UUID work,
            @Param("at") Instant at,
            @Param("until") Instant until);

    List<org.las.log.platform.action.ActionItem> pendingActions(
            @Param("principal") UUID principal,
            @Param("at") Instant at,
            @Param("after") UUID after,
            @Param("limit") int limit);
}
