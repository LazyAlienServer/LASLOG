package org.las.log.gateway.human.scoped;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ScopedEndMapper {
    record Arrival(UUID transferId, long sequence, long executionVersion) {}

    record Row(
            UUID id,
            UUID actor,
            String issuer,
            UUID subject,
            UUID login,
            UUID loginGeneration,
            long actorRevision,
            String epoch,
            UUID assignment,
            boolean platformSource,
            long serverRevision,
            UUID server,
            UUID connection,
            UUID gateway,
            UUID handle,
            UUID transfer,
            long sequence,
            long executionVersion,
            long connectionVersion,
            Instant createdAt,
            Instant authorizeUntil,
            Instant claimUntil,
            String state,
            String outcome,
            String payload,
            Instant retainUntil) {}

    record Receipt(String payload, Instant expiresAt) {}

    @Select(
            "SELECT k.transfer_id, k.transfer_sequence sequence,d.execution_version FROM laslog.gateway_admission_operation_keys k JOIN laslog.gateway_admission_decisions d USING(gateway_id,transfer_id) WHERE k.connection_id=#{connection} AND k.target_id=#{server} AND d.decision='ALLOW' AND k.transfer_sequence=(SELECT max(transfer_sequence) FROM laslog.gateway_admission_operation_keys WHERE connection_id=#{connection})")
    Arrival arrival(@Param("connection") UUID connection, @Param("server") UUID server);

    @Select("SELECT true FROM (SELECT pg_advisory_xact_lock(hashtextextended(#{key},0))) x")
    boolean keyLock(String key);

    @Select(
            "SELECT payload,expires_at FROM laslog.scoped_connection_end_receipts WHERE actor_principal_id=#{actor} AND idempotency_key=#{key}")
    Receipt receipt(@Param("actor") UUID actor, @Param("key") String key);

    @Insert(
            "INSERT INTO laslog.scoped_connection_end_receipts(receipt_id,actor_principal_id,idempotency_key,payload,created_at,expires_at) VALUES(#{id},#{actor},#{key},#{payload},#{at},#{until})")
    int receiptInsert(
            @Param("id") UUID id,
            @Param("actor") UUID actor,
            @Param("key") String key,
            @Param("payload") String payload,
            @Param("at") Instant at,
            @Param("until") Instant until);

    @Insert(
            "INSERT INTO laslog.scoped_connection_end_operations(operation_id,actor_principal_id,actor_issuer,actor_subject,login_id,login_generation,actor_revision,sso_epoch,assignment_id,platform_source,server_revision,server_id,connection_id,gateway_id,native_handle,transfer_id,transfer_sequence,execution_version,connection_version,created_at,authorize_until,state,payload,retain_until) VALUES(#{id},#{actor},#{issuer},#{subject},#{login},#{loginGeneration},#{actorRevision},#{epoch},#{assignment},#{platformSource},#{serverRevision},#{server},#{connection},#{gateway},#{handle},#{transfer},#{sequence},#{executionVersion},#{connectionVersion},#{createdAt},#{authorizeUntil},#{state},#{payload},#{retainUntil})")
    int insert(Row row);

    @Select(
            "SELECT operation_id id,actor_principal_id actor,actor_issuer issuer,actor_subject subject,login_id login,login_generation,actor_revision,sso_epoch epoch,assignment_id assignment,platform_source,server_revision,server_id server,connection_id connection,gateway_id gateway,native_handle handle,transfer_id transfer,transfer_sequence sequence,execution_version,connection_version,created_at,authorize_until,claim_until,state,outcome,payload,retain_until FROM laslog.scoped_connection_end_operations WHERE operation_id=#{id}")
    Row row(UUID id);

    @Select(
            "SELECT operation_id FROM laslog.scoped_connection_end_operations WHERE gateway_id=#{gateway} AND state='PENDING' ORDER BY created_at,operation_id LIMIT #{limit}")
    List<UUID> pending(@Param("gateway") UUID gateway, @Param("limit") int limit);

    @Select("SELECT laslog.transition_scoped_end(#{id},#{state},#{outcome},#{deadline})")
    int transition(
            @Param("id") UUID id,
            @Param("state") String state,
            @Param("outcome") String outcome,
            @Param("deadline") Instant deadline);

    @Select(
            "SELECT EXISTS(SELECT 1 FROM laslog.gateway_physical_closures WHERE gateway_id=#{gateway} AND native_handle=#{handle})")
    boolean closed(@Param("gateway") UUID gateway, @Param("handle") UUID handle);

    @Select(
            "SELECT operation_id FROM laslog.scoped_connection_end_operations WHERE operation_id=#{id} FOR UPDATE")
    UUID lock(UUID id);
}
