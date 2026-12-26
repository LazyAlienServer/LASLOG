package org.las.log.gateway.login.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface GatewayLoginMapper {
    int recordPhysicalClosure(
            @Param("gateway") UUID gateway,
            @Param("handle") UUID handle,
            @Param("time") Instant time);

    Instant physicalClosure(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    int deleteAdmissionDetails(
            @org.apache.ibatis.annotations.Param("gateway") java.util.UUID gateway,
            @org.apache.ibatis.annotations.Param("handle") java.util.UUID handle);

    record Native(UUID gateway, UUID handle, Instant createdAt, Instant endedAt, String reason) {}

    record Attempt(
            UUID id,
            UUID gateway,
            UUID handle,
            UUID operation,
            String fingerprint,
            String name,
            String nameKey,
            int clientProtocol,
            int effectiveProtocol,
            String source,
            UUID declared,
            String state,
            String method,
            String mode,
            UUID expected,
            String reason,
            Long routeGeneration,
            UUID window,
            UUID profileEvidence,
            UUID profileUuid,
            String profileStatus,
            Instant profileUntil,
            Instant issuedAt,
            Instant expiresAt) {}

    record Observation(
            UUID id,
            UUID gateway,
            UUID handle,
            long sequence,
            String kind,
            String outcome,
            String mode,
            UUID uuid,
            String name,
            String cause,
            Instant time) {}

    record Connection(
            UUID id,
            UUID gateway,
            UUID handle,
            UUID attempt,
            UUID operation,
            String fingerprint,
            String mode,
            UUID uuid,
            String name,
            String requirement,
            String state,
            long version,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt) {
        public boolean pendingConfirmationExpired(Instant time) {
            return state.equals("AWAITING_CONFIRMATION") && !time.isBefore(expiresAt);
        }
    }

    record Receipt(
            String fingerprint, UUID handle, UUID resource, Long sequence, Instant expiresAt) {}

    record Route(String mode, long generation) {}

    record Window(UUID id, Instant expiresAt) {}

    record Operation(UUID handle, UUID resource) {}

    @Select(
            "SELECT EXISTS(SELECT 1 FROM laslog.gateway_login_attempts a WHERE a.attempt_id=#{attempt} AND NOT EXISTS(SELECT 1 FROM laslog.minecraft_retry_history h WHERE h.name_key=a.name_key AND (h.expires_at>=#{received} OR h.evidence_order>=coalesce(a.evidence_order,0))))")
    boolean retryEligible(@Param("attempt") UUID attempt, @Param("received") Instant received);

    @Insert(
            "INSERT INTO laslog.minecraft_retry_history(name_key,expires_at) VALUES(#{name},#{until}) ON CONFLICT(name_key) DO UPDATE SET expires_at=EXCLUDED.expires_at")
    int retryHistoryInsert(@Param("name") String name, @Param("until") Instant until);

    @Insert(
            "INSERT INTO laslog.minecraft_retry_windows(name_key,window_id,opened_at,expires_at) VALUES(#{name},#{id},#{at},#{until}) ON CONFLICT(name_key) DO UPDATE SET window_id=EXCLUDED.window_id,opened_at=EXCLUDED.opened_at,expires_at=EXCLUDED.expires_at")
    int retryWindowInsert(
            @Param("name") String name,
            @Param("id") UUID id,
            @Param("at") Instant at,
            @Param("until") Instant until);

    Operation operation(
            @Param("gateway") UUID gateway, @Param("kind") String kind, @Param("id") UUID id);

    int insertOperation(
            @Param("gateway") UUID gateway,
            @Param("kind") String kind,
            @Param("id") UUID id,
            @Param("handle") UUID handle,
            @Param("resource") UUID resource);

    int ensureNative(
            @Param("gateway") UUID gateway,
            @Param("handle") UUID handle,
            @Param("time") Instant time);

    Native lockNative(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    int endNative(
            @Param("gateway") UUID gateway,
            @Param("handle") UUID handle,
            @Param("reason") String reason,
            @Param("time") Instant time);

    int openCount(@Param("gateway") UUID gateway, @Param("time") Instant time);

    Attempt attempt(@Param("id") UUID id);

    Attempt byNative(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    Attempt byOperation(@Param("gateway") UUID gateway, @Param("operation") UUID operation);

    int insertAttempt(Attempt attempt);

    int decide(Attempt attempt);

    int established(@Param("id") UUID id);

    int registered(@Param("id") UUID id);

    int endAttempts(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    Observation result(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    Observation byKind(
            @Param("gateway") UUID gateway,
            @Param("handle") UUID handle,
            @Param("kind") String kind);

    int observationCount(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    Observation observation(
            @Param("gateway") UUID gateway,
            @Param("handle") UUID handle,
            @Param("sequence") long sequence);

    int insertObservation(Observation observation);

    Connection connection(@Param("id") UUID id);

    boolean scopedEndTargetCurrent(
            @Param("connection") UUID connection,
            @Param("version") long version,
            @Param("at") Instant at);

    Connection connectionByNative(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    Connection connectionByOperation(
            @Param("gateway") UUID gateway, @Param("operation") UUID operation);

    int insertConnection(Connection connection);

    int endConnections(
            @Param("gateway") UUID gateway,
            @Param("handle") UUID handle,
            @Param("time") Instant time);

    boolean lockKey(@Param("key") String key);

    Receipt receipt(
            @Param("gateway") UUID gateway,
            @Param("operation") String operation,
            @Param("id") UUID id);

    int receiptInsert(
            @Param("receipt") UUID receipt,
            @Param("gateway") UUID gateway,
            @Param("operation") String operation,
            @Param("id") UUID id,
            @Param("handle") UUID handle,
            @Param("resource") UUID resource,
            @Param("sequence") Long sequence,
            @Param("fingerprint") String fingerprint,
            @Param("time") Instant time,
            @Param("until") Instant until);

    Route route(@Param("key") String key);

    Window window(@Param("key") String key);

    List<Native> expired(@Param("time") Instant time, @Param("limit") int limit);

    List<Native> privateExpired(@Param("cutoff") Instant cutoff, @Param("limit") int limit);

    int deleteConnection(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    int deleteAttempt(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    int deleteObservations(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    int preparePrivatePurge(
            @Param("gateway") UUID gateway,
            @Param("handle") UUID handle,
            @Param("time") Instant time);

    int finishPrivatePurge(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    int purgeReceiptFingerprints(@Param("time") Instant time, @Param("limit") int limit);
}
