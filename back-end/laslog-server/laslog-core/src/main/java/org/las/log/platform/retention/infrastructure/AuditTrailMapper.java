package org.las.log.platform.retention.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.cursor.Cursor;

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

    record RecentRow(
            UUID id, Instant occurredAt, String action, String outcome, Instant retainUntil) {}

    Cursor<RecentRow> recent(
            @Param("from") Instant from, @Param("until") Instant until, @Param("size") int size);

    Row event(@Param("id") UUID id, @Param("now") Instant now);
}
