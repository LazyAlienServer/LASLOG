package org.las.log.platform.retention.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface RetentionMapper {
    record Shared(int anchored,int inbox,int outbox,int audits,int reasons,int host,int exports) { public int deleted(){return inbox+outbox+audits+reasons+host+exports;} public int work(){return anchored+deleted();} }
    record Security(int refresh,int receipts,int sessions) { public int deleted(){return refresh+receipts+sessions;} }
    record Aggregate(Instant sharedAt,Instant securityAt,Instant failedAt,long legacy,long dueInbox,long dueAudit,long pinnedAudit,long dueSessions,long pinnedSessions) { }
    record Business(Instant completedAt,long dueFields,long protectedFields) { }
    record Event(UUID eventId,Instant occurredAt,String actorKind,String actorIssuer,UUID actorSubject,String action,UUID targetId,String outcome,Instant retainUntil) { }
    record Export(UUID id,String issuer,UUID subject,Instant fromAt,Instant untilAt,String action,String reason,int rows,String sha256,Instant createdAt,Instant retainUntil) { @Override public String toString(){return "AuditExport[reason REDACTED]";} }
    Shared shared(@Param("time")Instant time,@Param("limit")int limit);
    Security security(@Param("time")Instant time,@Param("limit")int limit);
    int business(@Param("time")Instant time,@Param("limit")int limit);
    Business businessStatus(@Param("time")Instant time);
    int progress(@Param("lane")String lane,@Param("time")Instant time,@Param("deleted")int deleted,@Param("anchored")int anchored);
    int failed(@Param("lane")String lane,@Param("time")Instant time);
    Aggregate status(@Param("time")Instant time);
    List<Event> events(@Param("from")Instant from,@Param("until")Instant until,@Param("action")String action,@Param("time")Instant time);
    int export(Export row);
}
