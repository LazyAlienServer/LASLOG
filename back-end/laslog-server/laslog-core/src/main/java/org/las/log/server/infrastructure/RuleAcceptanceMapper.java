package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface RuleAcceptanceMapper {
    record Row(
            UUID id,
            UUID principalId,
            UUID serverId,
            UUID rulesId,
            long rulesVersion,
            Instant acceptedAt,
            String source) {}

    List<ServerMapper.Row> activeServers();

    record AccessFacts(
            UUID serverId,
            Long acceptedRulesVersion,
            int sourceCount,
            Instant supportedUntil,
            UUID pendingId,
            boolean renewal,
            Instant cooldownUntil,
            boolean banned,
            Instant banUntil,
            boolean futureBan,
            String supportSet,
            Long supportRevision,
            Instant nextExpiry) {}

    List<AccessFacts> accessFacts(
            @Param("principal") UUID principal,
            @Param("ids") List<UUID> ids,
            @Param("time") Instant time);

    Row find(
            @Param("principal") UUID principal,
            @Param("server") UUID server,
            @Param("rules") UUID rules);

    int insert(Row row);
}
