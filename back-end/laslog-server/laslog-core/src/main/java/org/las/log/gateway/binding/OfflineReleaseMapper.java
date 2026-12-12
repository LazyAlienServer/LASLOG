package org.las.log.gateway.binding;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface OfflineReleaseMapper {
    record Link(UUID id,UUID identity,UUID principal,Instant createdAt,Instant endedAt,String state,long revision) { }
    record Native(UUID gateway,UUID handle,UUID connection,UUID attempt,String name) { }
    record Operation(UUID id,UUID actor,String payload,Instant createdAt,Instant retainUntil) { }
    record Receipt(String payload,Instant expiresAt) { }
    record Counts(long pending,long applied,long requiredClose,long closed,long missing) { }
    Link active(@Param("identity") UUID identity);
    List<Native> affected(@Param("identity") UUID identity,@Param("link") UUID link);
    Link link(@Param("id") UUID id);
    @Select("SELECT true FROM (SELECT pg_advisory_xact_lock(hashtextextended(#{key},0))) locked") boolean lock(@Param("key") String key);
    @Select("SELECT generation FROM laslog.minecraft_name_routes WHERE name_key=#{name} FOR SHARE") Long route(@Param("name") String name);
    @Update("UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=#{time} WHERE link_id=#{id} AND mode='OFFLINE' AND state='ACTIVE' AND management_revision=#{revision}") int release(@Param("id") UUID id,@Param("revision") long revision,@Param("time") Instant time);
    @Update("UPDATE laslog.gateway_game_connections SET state='ENDED',state_version=state_version+1,ended_at=#{time} WHERE connection_id=#{id} AND state<>'ENDED'") int endConnection(@Param("id") UUID id,@Param("time") Instant time);
    @Update("UPDATE laslog.gateway_login_attempts SET state='ENDED' WHERE attempt_id=#{id} AND state<>'ENDED'") int endAttempt(@Param("id") UUID id);
    @Update("UPDATE laslog.minecraft_binding_challenges SET state='ENDED',digest_key_id=NULL,secret_digest=NULL WHERE mode='OFFLINE' AND connection_id=#{connection} AND state IN('PENDING','CONSUMED')") int endChallenges(@Param("connection") UUID connection);
    @Select("SELECT laslog.queue_offline_unlink_connection(#{connection},#{link})") Long queue(@Param("connection") UUID connection,@Param("link") UUID link);
    @Insert("INSERT INTO laslog.offline_unlink_operations(operation_id,actor_principal_id,payload,created_at,retain_until) VALUES(#{id},#{actor},#{payload},#{time},#{until})") int operation(@Param("id") UUID id,@Param("actor") UUID actor,@Param("payload") String payload,@Param("time") Instant time,@Param("until") Instant until);
    @Select("SELECT operation_id AS id,actor_principal_id AS actor,payload,created_at,retain_until FROM laslog.offline_unlink_operations WHERE operation_id=#{id} AND actor_principal_id=#{actor}") Operation operationRead(@Param("id") UUID id,@Param("actor") UUID actor);
    @Select("SELECT payload,expires_at FROM laslog.offline_unlink_receipts WHERE actor_principal_id=#{actor} AND idempotency_key=#{key}") Receipt receipt(@Param("actor") UUID actor,@Param("key") String key);
    @Insert("INSERT INTO laslog.offline_unlink_receipts(receipt_id,actor_principal_id,idempotency_key,payload,created_at,expires_at) VALUES(#{id},#{actor},#{key},#{payload},#{time},#{until})") int receiptInsert(@Param("id") UUID id,@Param("actor") UUID actor,@Param("key") String key,@Param("payload") String payload,@Param("time") Instant time,@Param("until") Instant until);
    int captureCommands(@Param("operation") UUID operation,@Param("link") UUID link);
    Counts counts(@Param("operation") UUID operation);
    @Select("SELECT NOT EXISTS(SELECT 1 FROM laslog.minecraft_binding_challenges WHERE connection_id=#{connection} AND (state IN('PENDING','CONSUMED') OR digest_key_id IS NOT NULL OR secret_digest IS NOT NULL))") boolean challengesEnded(@Param("connection") UUID connection);
    boolean exactCommandSet(@Param("operation") UUID operation,@Param("link") UUID link,@Param("connections") List<UUID> connections);
}
