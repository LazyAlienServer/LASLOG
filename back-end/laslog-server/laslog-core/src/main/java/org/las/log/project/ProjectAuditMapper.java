package org.las.log.project;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectAuditMapper {
    record Row(
            UUID eventId,
            UUID projectId,
            UUID actorId,
            String action,
            UUID targetId,
            String outcome,
            String reason,
            Instant occurredAt,
            Instant reasonUntil,
            boolean reasonErased,
            String previousVisibility,
            String resultingVisibility,
            UUID proposerId,
            UUID candidateId,
            String response,
            Instant respondedAt,
            String consentOwnerSetVersion) {
        @Override
        public String toString() {
            return "ProjectBusinessHistory[REDACTED]";
        }
    }

    boolean retired(@Param("project") UUID project);

    boolean resource(
            @Param("project") UUID project,
            @Param("type") String type,
            @Param("resource") UUID resource,
            @Param("principal") UUID principal,
            @Param("privileged") boolean privileged,
            @Param("at") Instant at);

    List<Row> events(
            @Param("project") UUID project,
            @Param("type") String type,
            @Param("resource") UUID resource,
            @Param("daily") boolean daily,
            @Param("at") Instant at,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);
}
