package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;
import org.las.log.platform.deletion.SuppressionLedger;

@Mapper
public interface ServerDeletionMapper {
    record Request(
            UUID requestId,
            UUID serverId,
            UUID actorId,
            Instant requestedAt,
            Instant dueAt,
            String state,
            long revision,
            UUID executionId,
            UUID auditId,
            Instant irreversibleAt) {}

    record Change(
            UUID eventId,
            UUID serverId,
            UUID requestId,
            UUID actorId,
            String action,
            String reason,
            Instant occurredAt,
            Instant retainUntil) {
        @Override
        public String toString() {
            return "ServerDeletionChange[REDACTED]";
        }
    }

    ServerMapper.Row raw(@Param("server") UUID server);

    Request latest(@Param("server") UUID server);

    Instant tombstone(@Param("server") UUID server);

    Request next(@Param("time") Instant time);

    int insert(Request request);

    int state(@Param("id") UUID id, @Param("state") String state);

    int begin(
            @Param("id") UUID id,
            @Param("execution") UUID execution,
            @Param("audit") UUID audit,
            @Param("time") Instant time);

    int attempt(@Param("id") UUID id);

    int history(Change change);

    List<Change> historyFor(@Param("server") UUID server);

    int recipient(@Param("request") UUID request, @Param("principal") UUID principal);

    boolean recipientStored(@Param("request") UUID request, @Param("principal") UUID principal);

    List<UUID> recipients(@Param("request") UUID request);

    int systemAudit(
            @Param("root") SuppressionLedger.Root root,
            @Param("issuer") String issuer,
            @Param("until") Instant until);

    boolean auditMatches(@Param("root") SuppressionLedger.Root root);

    int root(@Param("root") SuppressionLedger.Root root, @Param("ledger") UUID ledger);

    boolean rootMatches(@Param("root") SuppressionLedger.Root root, @Param("ledger") UUID ledger);

    int purge(@Param("server") UUID server);

    int finish(@Param("server") UUID server);
}
