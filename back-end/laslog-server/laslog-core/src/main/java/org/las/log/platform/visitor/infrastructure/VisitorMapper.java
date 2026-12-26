package org.las.log.platform.visitor.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface VisitorMapper {
    record Row(
            UUID id,
            UUID principalId,
            String capability,
            String scopeType,
            UUID scopeId,
            Instant createdAt,
            Instant expiresAt,
            String state,
            long revision,
            Instant endedAt) {}

    record Change(
            UUID id,
            UUID assignmentId,
            UUID principalId,
            String issuer,
            UUID subject,
            String action,
            Instant beforeExpiresAt,
            Instant afterExpiresAt,
            String reason,
            long revision,
            Instant time,
            Instant retainUntil) {}

    List<String> domains();

    List<Row> list(@Param("principal") UUID principal);

    Row find(@Param("id") UUID id);

    Row lock(@Param("id") UUID id);

    int insert(Row row);

    int expiry(@Param("id") UUID id, @Param("expires") Instant expires);

    int end(@Param("id") UUID id, @Param("state") String state, @Param("time") Instant time);

    List<Row> due(@Param("time") Instant time, @Param("limit") int limit);

    List<Row> scope(
            @Param("principal") UUID principal,
            @Param("capability") String capability,
            @Param("scope") UUID scope);

    record ScopeKey(String capability, UUID scopeId) {}

    List<Row> scopes(@Param("principal") UUID principal, @Param("keys") Set<ScopeKey> keys);

    int change(Change change);

    int systemAudit(Change change);
}
