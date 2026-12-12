package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WhitelistReviewMapper {
    record Review(UUID applicationId,UUID principalId,UUID serverId,String decision,UUID reviewer,Instant reviewedAt,String note,boolean selfReview,UUID entitlementId,String actorKind,UUID banId) {
        public Review(UUID applicationId,UUID principalId,UUID serverId,String decision,UUID reviewer,Instant reviewedAt,String note,boolean selfReview,UUID entitlementId){this(applicationId,principalId,serverId,decision,reviewer,reviewedAt,note,selfReview,entitlementId,"HUMAN",null);}
        @Override public String toString(){return "WhitelistReview[REDACTED]";}
    }
    record Entitlement(UUID id,UUID principalId,UUID serverId,UUID applicationId,String source,String eligibility,Instant createdAt,Instant expiresAt,String state,long revision,Instant endedAt) { }
    record Change(UUID id,UUID entitlementId,UUID principalId,UUID serverId,String actorKind,String issuer,UUID subject,String action,Instant time,Instant until) { }
    List<WhitelistApplicationMapper.Row> pending(@Param("server") UUID server);
    Review review(@Param("application") UUID application);
    int insertReview(Review review);
    int insertSystemRejection(@Param("application") UUID application,@Param("principal") UUID principal,@Param("server") UUID server,@Param("ban") UUID ban,@Param("time") Instant time);
    int decide(@Param("application") UUID application,@Param("state") String state,@Param("reason") String reason,@Param("time") Instant time);
    Entitlement entitlement(@Param("id") UUID id);
    Entitlement lockEntitlement(@Param("id") UUID id);
    Entitlement active(@Param("principal") UUID principal,@Param("server") UUID server,@Param("time") Instant time);
    List<Entitlement> own(@Param("principal") UUID principal,@Param("server") UUID server);
    List<Entitlement> activeFor(@Param("principal") UUID principal);
    List<Entitlement> storedActive(@Param("principal") UUID principal,@Param("server") UUID server);
    List<Entitlement> due(@Param("time") Instant time,@Param("limit") int limit);
    int insertEntitlement(Entitlement row);
    int end(@Param("id") UUID id,@Param("state") String state,@Param("time") Instant time);
    Instant rejectionCooldown(@Param("principal") UUID principal,@Param("server") UUID server);
    Instant removalCooldown(@Param("principal") UUID principal,@Param("server") UUID server);
    int history(Change change);
    int systemAudit(Change change);
    int advanceGate();
}
