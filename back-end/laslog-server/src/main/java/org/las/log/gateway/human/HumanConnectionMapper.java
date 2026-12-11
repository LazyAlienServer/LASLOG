package org.las.log.gateway.human;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface HumanConnectionMapper {
    record Row(UUID connectionId,String mode,UUID minecraftUuid,String exactName,String state,long stateVersion,Instant createdAt,Instant confirmedAt,Instant expiresAt,Instant endedAt,Instant physicalClosedAt,Instant lastAllowedAt,Instant privateUntil) { }
    record Principal(UUID principalId,String displayName,String handle,boolean hasAvatar,String kind) { }
    List<Row> list(@Param("principal") UUID principal,@Param("server") UUID server,@Param("now") Instant now,@Param("lastTime") Instant lastTime,@Param("lastId") UUID lastId,@Param("limit") int limit);
    Row detail(@Param("principal") UUID principal,@Param("server") UUID server,@Param("connection") UUID connection,@Param("now") Instant now);
    List<Principal> principals(@Param("issuer") String issuer,@Param("server") UUID server,@Param("now") Instant now,@Param("visitorOwnerAvailable") boolean visitorOwnerAvailable,@Param("search") org.las.log.authorization.CandidateSearch search,@Param("lastId") UUID lastId,@Param("limit") int limit);
}
