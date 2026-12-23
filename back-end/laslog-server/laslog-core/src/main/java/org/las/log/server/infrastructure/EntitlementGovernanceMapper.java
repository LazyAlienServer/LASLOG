package org.las.log.server.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface EntitlementGovernanceMapper
        extends org.las.log.platform.retention.infrastructure.BusinessTextReader {
    record Grant(
            UUID entitlementId,
            UUID principalId,
            UUID serverId,
            UUID grantorPrincipalId,
            String reason,
            boolean selfGrant,
            Instant grantedAt) {
        @Override
        public String toString() {
            return "DirectGrant[REDACTED]";
        }
    }

    record Ending(
            UUID entitlementId,
            UUID principalId,
            UUID serverId,
            UUID actorPrincipalId,
            String action,
            String reason,
            Instant endedAt,
            String emailStatus) {
        @Override
        public String toString() {
            return "EntitlementEnding[REDACTED]";
        }
    }

    record Receipt(String fingerprint, UUID entitlementId, Instant expiresAt) {}

    record Extension(
            UUID extensionId,
            UUID entitlementId,
            UUID principalId,
            UUID serverId,
            UUID actorPrincipalId,
            Instant previousExpiresAt,
            Instant expiresAt,
            long revision,
            String reason,
            Instant extendedAt) {
        @Override
        public String toString() {
            return "EntitlementExtension[REDACTED]";
        }
    }

    record ExtensionView(
            UUID extensionId,
            UUID actorPrincipalId,
            Instant previousExpiresAt,
            Instant expiresAt,
            long revision,
            String reason,
            Instant extendedAt,
            Instant reasonExpiresAt,
            boolean reasonErased) {
        @Override
        public String toString() {
            return "EntitlementExtensionView[REDACTED]";
        }
    }

    record CooldownSource(String kind, UUID sourceId, Instant endedAt, Instant cooldownUntil) {}

    record ExecutionCounts(long pending, long applied) {}

    ExecutionCounts executionCounts(@Param("id") UUID id);

    Grant grant(@Param("id") UUID id);

    Ending ending(@Param("id") UUID id);

    int insertGrant(Grant grant);

    int insertEnding(Ending ending);

    boolean lockKey(@Param("key") String key);

    Receipt receipt(
            @Param("actor") UUID actor, @Param("server") UUID server, @Param("key") String key);

    int insertReceipt(
            @Param("actor") UUID actor,
            @Param("server") UUID server,
            @Param("key") String key,
            @Param("fingerprint") String fingerprint,
            @Param("entitlement") UUID entitlement,
            @Param("time") Instant time,
            @Param("until") Instant until);

    Instant removalCooldown(@Param("principal") UUID principal, @Param("server") UUID server);

    int extend(@Param("id") UUID id, @Param("expires") Instant expires);

    int insertExtension(Extension extension);

    int insertRenewalExtension(
            @Param("extension") Extension extension, @Param("application") UUID application);

    List<ExtensionView> extensions(@Param("id") UUID id);

    List<CooldownSource> cooldownSources(
            @Param("principal") UUID principal,
            @Param("server") UUID server,
            @Param("time") Instant time);

    int insertOverride(
            @Param("id") UUID id,
            @Param("principal") UUID principal,
            @Param("server") UUID server,
            @Param("actor") UUID actor,
            @Param("digest") String digest,
            @Param("reason") String reason,
            @Param("time") Instant time);

    int insertOverrideSource(
            @Param("id") UUID id,
            @Param("principal") UUID principal,
            @Param("server") UUID server,
            @Param("source") CooldownSource source);
}
