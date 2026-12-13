package org.las.log.gateway.infrastructure;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface GatewayMapper
        extends org.las.log.gateway.execution.infrastructure.GameExecutionStatusMapper {
    boolean hasEndpointInventory(@Param("id") UUID id);

    int removeScope(@Param("gateway") UUID gateway, @Param("server") UUID server);

    record Row(
            UUID id,
            String name,
            String state,
            long revision,
            long generation,
            String keyId,
            String digest,
            Instant createdAt,
            Instant updatedAt,
            Instant revokedAt) {
        @Override
        public String toString() {
            return "GatewayRow[id=" + id + ", credential=REDACTED]";
        }
    }

    record Receipt(
            String fingerprint,
            UUID gatewayId,
            long revision,
            long generation,
            Instant expiresAt) {}

    record Summary(UUID id, String name, String state, long revision, long generation) {}

    record Scope(UUID gatewayId, UUID serverId) {}

    List<Summary> list();

    List<Scope> listScopes(@Param("ids") List<UUID> ids);

    boolean atLimit(@Param("limit") int limit);

    Row get(@Param("id") UUID id);

    Row share(@Param("id") UUID id);

    Row lock(@Param("id") UUID id);

    int insert(Row row);

    int rotate(
            @Param("id") UUID id,
            @Param("keyId") String keyId,
            @Param("digest") String digest,
            @Param("time") Instant time);

    int revoke(@Param("id") UUID id, @Param("time") Instant time);

    int advance(@Param("id") UUID id, @Param("time") Instant time);

    List<UUID> scopes(@Param("id") UUID id);

    int addScope(@Param("id") UUID id, @Param("server") UUID server);

    int addScopes(@Param("id") UUID id, @Param("servers") Collection<UUID> servers);

    int clearScopes(@Param("id") UUID id);

    boolean lockKey(@Param("key") String key);

    Receipt receipt(
            @Param("actor") UUID actor,
            @Param("operation") String operation,
            @Param("resource") UUID resource,
            @Param("key") String key);

    int receiptInsert(
            @Param("receiptId") UUID receiptId,
            @Param("actor") UUID actor,
            @Param("operation") String operation,
            @Param("resource") UUID resource,
            @Param("key") String key,
            @Param("fingerprint") String fingerprint,
            @Param("id") UUID id,
            @Param("revision") long revision,
            @Param("generation") long generation,
            @Param("time") Instant time,
            @Param("until") Instant until);
}
