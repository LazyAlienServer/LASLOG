package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WhitelistReminderMapper {
    record Scope(UUID principalId,UUID serverId) { }
    record Delivery(UUID eventId,UUID principalId,UUID serverId,Instant effectiveUntil,int stageDays,Instant createdAt) { }
    List<Scope> scopes(@Param("limit") int limit);
    boolean eligible(@Param("principal") UUID principal,@Param("server") UUID server);
    UUID delivered(@Param("principal") UUID principal,@Param("server") UUID server,@Param("until") Instant until,@Param("stage") int stage);
    int record(Delivery delivery);
    int audit(Delivery delivery);
    int advance(@Param("principal") UUID principal,@Param("server") UUID server);
}
