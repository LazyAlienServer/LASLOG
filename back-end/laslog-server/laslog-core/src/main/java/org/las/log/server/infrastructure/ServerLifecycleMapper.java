package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ServerLifecycleMapper
        extends org.las.log.gateway.execution.infrastructure.GameExecutionStatusMapper {
    boolean pendingDeletion(@org.apache.ibatis.annotations.Param("server") java.util.UUID server);

    record Change(
            UUID eventId,
            UUID serverId,
            String action,
            UUID actorPrincipalId,
            String reason,
            long revision,
            int closedApplications,
            String emailStatus,
            Instant occurredAt,
            Instant retainUntil) {
        @Override
        public String toString() {
            return "ServerLifecycleChange[REDACTED]";
        }
    }

    int transition(
            @Param("server") UUID server,
            @Param("state") String state,
            @Param("time") Instant time);

    List<WhitelistApplicationMapper.Row> pending(@Param("server") UUID server);

    List<UUID> recipients(@Param("server") UUID server, @Param("time") Instant time);

    int insert(Change change);

    int advanceGate();

    List<Change> history(@Param("server") UUID server);
}
