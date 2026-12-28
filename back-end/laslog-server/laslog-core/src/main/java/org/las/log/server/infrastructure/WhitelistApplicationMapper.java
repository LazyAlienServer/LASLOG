package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface WhitelistApplicationMapper {
    record Row(
            UUID id,
            UUID principalId,
            UUID serverId,
            UUID acceptanceId,
            UUID rulesId,
            long rulesVersion,
            String statement,
            String source,
            Instant submittedAt,
            String state,
            long revision,
            Instant endedAt,
            String endReason,
            UUID renewalEntitlementId,
            Instant submittedExpiresAt) {
        public Row(
                UUID id,
                UUID principalId,
                UUID serverId,
                UUID acceptanceId,
                UUID rulesId,
                long rulesVersion,
                String statement,
                String source,
                Instant submittedAt,
                String state,
                long revision,
                Instant endedAt,
                String endReason) {
            this(
                    id,
                    principalId,
                    serverId,
                    acceptanceId,
                    rulesId,
                    rulesVersion,
                    statement,
                    source,
                    submittedAt,
                    state,
                    revision,
                    endedAt,
                    endReason,
                    null,
                    null);
        }

        @Override
        public String toString() {
            return "WhitelistApplication[REDACTED]";
        }
    }

    record Receipt(String fingerprint, UUID applicationId, Instant expiresAt) {}

    record RenewalOutcome(
            UUID applicationId,
            UUID principalId,
            UUID serverId,
            UUID originalEntitlementId,
            UUID entitlementId,
            String mode,
            long revision,
            Instant expiresAt) {}

    Row get(@Param("id") UUID id);

    Row lock(@Param("id") UUID id);

    List<Row> own(@Param("principal") UUID principal, @Param("server") UUID server);

    Row pending(@Param("principal") UUID principal, @Param("server") UUID server);

    Row pendingRenewal(@Param("entitlement") UUID entitlement);

    RenewalOutcome renewalOutcome(@Param("application") UUID application);

    int insertRenewalOutcome(RenewalOutcome outcome);

    List<Row> pendingFor(@Param("principal") UUID principal);

    Instant withdrawalCooldown(@Param("principal") UUID principal, @Param("server") UUID server);

    int insert(Row row);

    int end(
            @Param("id") UUID id,
            @Param("state") String state,
            @Param("reason") String reason,
            @Param("time") Instant time);

    boolean lockKey(@Param("key") String key);

    Receipt receipt(
            @Param("principal") UUID principal,
            @Param("server") UUID server,
            @Param("key") String key);

    int receiptInsert(
            @Param("principal") UUID principal,
            @Param("server") UUID server,
            @Param("key") String key,
            @Param("fingerprint") String fingerprint,
            @Param("application") UUID application,
            @Param("time") Instant time,
            @Param("until") Instant until);

    int systemAudit(
            @Param("event") UUID event,
            @Param("issuer") String issuer,
            @Param("application") UUID application,
            @Param("reason") String reason,
            @Param("time") Instant time,
            @Param("until") Instant until);
}
