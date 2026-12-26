package org.las.log.platform.retention.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuditTrailMapper {
    record Row(
            UUID eventId,
            Instant occurredAt,
            String actorKind,
            UUID actorId,
            String action,
            UUID targetId,
            boolean targetMemberSuppressed,
            String outcome,
            String requestId,
            Instant retainUntil) {}

    record Window(
            Instant from,
            Instant until,
            String action,
            Instant afterTime,
            UUID afterId,
            int size) {}

    List<Row> window(Window query);

    Row event(@Param("id") UUID id, @Param("now") Instant now);
}
