package org.las.log.work;
import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;
@Mapper
public interface WorkAuditMapper {
 record Change(UUID eventId,UUID workId,String ownerType,UUID ownerId,UUID actorId,String action,UUID targetId,String outcome,String reason,String stateBefore,String stateAfter,Long workVersion,Long filesVersion,Instant occurredAt,Instant retainUntil) { }
 int insert(Change row);
 boolean retained(@Param("work") UUID work,@Param("at") Instant at);
 List<Change> list(@Param("work") UUID work,@Param("lastTime") Instant lastTime,@Param("lastId") UUID lastId,@Param("limit") int limit,@Param("at") Instant at);
}
