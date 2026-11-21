package org.las.log.work;
import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;
@Mapper
public interface WorkAttributionMapper {
 record Request(UUID requestId,UUID workId,UUID principalId,String type,Instant createdAt,Instant expiresAt,String state,long revision,UUID initiatorId,Instant endedAt) { }
 record Relation(UUID attributionId,UUID workId,UUID principalId,String type,long position,long revision,Instant acceptedAt,UUID acceptedRequestId) { }
 record Person(UUID principalId,String kind,String displayName) { }
 Request request(@Param("work") UUID work,@Param("id") UUID id);
 Request pending(@Param("work") UUID work,@Param("principal") UUID principal,@Param("type") String type);
 List<Request> requests(@Param("work") UUID work,@Param("principal") UUID principal,@Param("state") String state,@Param("at") Instant at,@Param("lastTime") Instant lastTime,@Param("lastId") UUID lastId,@Param("limit") int limit);
 List<Request> due(@Param("at") Instant at,@Param("limit") int limit);
 List<Request> workDue(@Param("work") UUID work,@Param("at") Instant at);
 int insertRequest(Request request);
 int transition(@Param("id") UUID id,@Param("state") String state,@Param("at") Instant at);
 Relation relation(@Param("work") UUID work,@Param("id") UUID id);
 List<Relation> relations(@Param("work") UUID work,@Param("principal") UUID principal,@Param("type") String type,@Param("lastTime") Instant lastTime,@Param("lastId") UUID lastId,@Param("limit") int limit);
 int accept(@Param("id") UUID id,@Param("request") Request request,@Param("at") Instant at);
 int remove(@Param("id") UUID id);
 boolean self(@Param("work") UUID work,@Param("principal") UUID principal,@Param("request") boolean request,@Param("at") Instant at);
 Instant selfDeadline(@Param("work") UUID work,@Param("principal") UUID principal,@Param("at") Instant at);
 List<Person> people(@Param("ids") List<UUID> ids);
 int expiredAudit(@Param("event") UUID event,@Param("issuer") String issuer,@Param("work") UUID work,@Param("at") Instant at,@Param("until") Instant until);
}
