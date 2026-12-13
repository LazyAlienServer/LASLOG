package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface BanMapper
        extends org.las.log.platform.retention.infrastructure.BusinessTextReader,
                org.las.log.gateway.execution.infrastructure.GameExecutionStatusMapper {
    record Ban(
            UUID banId,
            UUID principalId,
            UUID serverId,
            UUID creatorId,
            String reason,
            Instant createdAt,
            Instant expiresAt,
            String state,
            long revision,
            Instant endedAt,
            UUID endingActorId,
            String endingReason,
            String emailStatus) {
        @Override
        public String toString() {
            return "Ban[REDACTED]";
        }
    }

    record Appeal(
            UUID appealId,
            UUID banId,
            UUID principalId,
            UUID serverId,
            String statement,
            Instant submittedAt,
            String state,
            long revision,
            Instant endedAt,
            UUID reviewerId,
            String note) {
        @Override
        public String toString() {
            return "Appeal[REDACTED]";
        }
    }

    record Receipt(String fingerprint, UUID id, Instant expiresAt) {}

    Ban ban(@Param("id") UUID id);

    Ban lockBan(@Param("id") UUID id);

    List<Ban> history(@Param("principal") UUID principal, @Param("server") UUID server);

    Ban storedActive(@Param("principal") UUID principal, @Param("server") UUID server);

    List<Ban> due(@Param("time") Instant time, @Param("limit") int limit);

    int insertBan(Ban row);

    int endBan(
            @Param("id") UUID id,
            @Param("state") String state,
            @Param("time") Instant time,
            @Param("actor") UUID actor,
            @Param("reason") String reason);

    Appeal appeal(@Param("id") UUID id);

    Appeal lockAppeal(@Param("id") UUID id);

    Appeal pending(@Param("ban") UUID ban);

    List<Appeal> appeals(@Param("ban") UUID ban);

    List<Appeal> queue(@Param("server") UUID server);

    Instant appealCooldown(@Param("ban") UUID ban);

    int insertAppeal(Appeal row);

    int endAppeal(
            @Param("id") UUID id,
            @Param("state") String state,
            @Param("time") Instant time,
            @Param("reviewer") UUID reviewer,
            @Param("note") String note);

    Receipt banReceipt(
            @Param("actor") UUID actor, @Param("server") UUID server, @Param("key") String key);

    int insertBanReceipt(
            @Param("actor") UUID actor,
            @Param("server") UUID server,
            @Param("key") String key,
            @Param("fingerprint") String fingerprint,
            @Param("id") UUID id,
            @Param("time") Instant time,
            @Param("until") Instant until);

    Receipt appealReceipt(
            @Param("principal") UUID principal, @Param("ban") UUID ban, @Param("key") String key);

    int insertAppealReceipt(
            @Param("principal") UUID principal,
            @Param("ban") UUID ban,
            @Param("key") String key,
            @Param("fingerprint") String fingerprint,
            @Param("id") UUID id,
            @Param("server") UUID server,
            @Param("time") Instant time,
            @Param("until") Instant until);

    int advanceGate();

    int audit(
            @Param("event") UUID event,
            @Param("issuer") String issuer,
            @Param("subject") UUID subject,
            @Param("action") String action,
            @Param("target") UUID target,
            @Param("code") String code,
            @Param("time") Instant time,
            @Param("until") Instant until);
}
