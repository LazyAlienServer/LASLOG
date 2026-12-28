package org.las.log.identity.session.infrastructure.persistence;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface OwnSecurityMapper {
    record Browser(
            UUID loginId,
            UUID sessionRef,
            long revision,
            Instant createdAt,
            Instant idleExpiresAt,
            Instant absoluteExpiresAt,
            String state,
            Instant endedAt,
            boolean persistent) {}

    record Receipt(UUID id, String payload, Instant expiresAt) {}

    @Select(
            "SELECT login_id FROM laslog.local_login_sessions WHERE session_ref=#{reference} AND issuer=#{issuer} AND subject=#{subject} AND process_generation=#{generation}")
    UUID target(
            @Param("reference") UUID reference,
            @Param("issuer") String issuer,
            @Param("subject") UUID subject,
            @Param("generation") UUID generation);

    Browser browser(@Param("login") UUID login);

    List<Browser> browsers(
            @Param("issuer") String issuer,
            @Param("subject") UUID subject,
            @Param("generation") UUID generation,
            @Param("current") UUID current,
            @Param("time") Instant time,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    @Select("SELECT true FROM (SELECT pg_advisory_xact_lock(hashtextextended(#{key},0))) locked")
    boolean lock(@Param("key") String key);

    @Select(
            "SELECT receipt_id AS id,payload,expires_at FROM laslog.browser_session_end_receipts WHERE actor_principal_id=#{actor} AND idempotency_key=#{key}")
    Receipt receipt(@Param("actor") UUID actor, @Param("key") String key);

    @Insert(
            "INSERT INTO laslog.browser_session_end_receipts(receipt_id,actor_principal_id,idempotency_key,payload,created_at,expires_at) VALUES(#{id},#{actor},#{key},#{payload},#{time},#{until})")
    int receiptInsert(
            @Param("id") UUID id,
            @Param("actor") UUID actor,
            @Param("key") String key,
            @Param("payload") String payload,
            @Param("time") Instant time,
            @Param("until") Instant until);
}
