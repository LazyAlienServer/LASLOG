package org.las.log.gateway.execution.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface GatewayExecutionMapper {
    record Command(
            UUID id,
            UUID gateway,
            UUID connection,
            UUID handle,
            UUID target,
            long version,
            String action,
            String reason,
            Instant createdAt,
            String state,
            String outcome,
            Instant appliedAt,
            UUID ackTarget,
            Long ackVersion) {}

    record Counts(long pending, long applied) {}

    int ensureHead(@Param("connection") UUID connection);

    Long version(@Param("connection") UUID connection);

    List<Command> pending(@Param("gateway") UUID gateway, @Param("limit") int limit);

    int boundedPendingCount(@Param("limit") int limit);

    Command command(@Param("gateway") UUID gateway, @Param("id") UUID id);

    boolean physicalClosed(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    boolean complete(
            @Param("gateway") UUID gateway,
            @Param("id") UUID id,
            @Param("outcome") String outcome,
            @Param("active") UUID active,
            @Param("activeVersion") Long activeVersion);

    int reconcileClosed(@Param("gateway") UUID gateway, @Param("limit") int limit);

    Counts counts(@Param("sourceType") String sourceType, @Param("source") UUID source);
}
