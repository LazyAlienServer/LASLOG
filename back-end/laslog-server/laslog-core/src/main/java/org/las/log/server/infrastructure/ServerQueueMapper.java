package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.server.ServerQueueService.View;

@Mapper
public interface ServerQueueMapper {
    record Summary(
            UUID serverId,
            String name,
            String state,
            String intake,
            long applications,
            long appeals,
            long administrators,
            Instant recheckAt) {}

    record Row(
            UUID id,
            UUID serverId,
            UUID principalId,
            String state,
            String kind,
            Instant at,
            Instant expiresAt,
            Instant recheckAt,
            UUID relatedId) {}

    record LedgerRow(
            UUID serverId,
            UUID principalId,
            long sourceCount,
            Instant effectiveUntil,
            Instant recheckAt) {}

    record Window(
            List<UUID> scope,
            String issuer,
            Instant time,
            UUID principal,
            String search,
            String state,
            String kind,
            Instant from,
            Instant to,
            UUID afterServer,
            Instant afterTime,
            UUID afterId,
            int size) {}

    List<Summary> summary(@Param("w") Window window);

    record Pending(long applications, long appeals, Instant expiresAt) {}

    record PendingScope(List<UUID> scope, String issuer, Instant time) {}

    Pending pending(@Param("w") PendingScope scope);

    List<Row> records(@Param("view") View view, @Param("w") Window window);

    List<LedgerRow> ledger(@Param("w") Window window);
}
