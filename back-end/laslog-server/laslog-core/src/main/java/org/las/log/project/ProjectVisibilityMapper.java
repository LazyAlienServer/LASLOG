package org.las.log.project;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectVisibilityMapper {
    record Restriction(UUID principalId,boolean imposed,Instant until,long revision,String reason) { }
    int visibility(@Param("project") UUID project,@Param("value") String value);
    int admission(@Param("project") UUID project,@Param("value") boolean value);
    int lifecycle(@Param("project") UUID project,@Param("value") String value);
    int suspension(@Param("project") UUID project,@Param("imposed") boolean imposed,@Param("until") Instant until);
    Restriction restriction(@Param("principal") UUID principal);
    int restrictionWrite(@Param("principal") UUID principal,@Param("imposed") boolean imposed,@Param("until") Instant until,@Param("reason") String reason,@Param("revision") long revision,@Param("at") Instant at);
    int restrictionEvent(@Param("event") UUID event,@Param("principal") UUID principal,@Param("actor") UUID actor,@Param("imposed") boolean imposed,@Param("until") Instant until,@Param("reason") String reason,@Param("at") Instant at,@Param("retain") Instant retain);
    int visibilityEvent(@Param("event") UUID event,@Param("project") UUID project,@Param("actorIssuer") String actorIssuer,@Param("actorSubject") UUID actorSubject,@Param("previous") String previous,@Param("result") String result,@Param("outcome") String outcome,@Param("reason") String reason,@Param("request") String request,@Param("at") Instant at,@Param("retain") Instant retain);
}
