package org.las.log.gateway.human;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PlatformConnectionMapper {
    record Operation(UUID id,String payload,Instant retainUntil) { }
    record Receipt(String payload,Instant expiresAt) { }
    record Execution(String state,Instant physicalClosedAt) { }
    List<HumanConnectionMapper.Row> list(@Param("gateway")UUID gateway,@Param("now")Instant now,@Param("lastTime")Instant lastTime,@Param("lastId")UUID lastId,@Param("limit")int limit);
    HumanConnectionMapper.Row detail(@Param("gateway")UUID gateway,@Param("connection")UUID connection,@Param("now")Instant now);
    @Select("SELECT true FROM (SELECT pg_advisory_xact_lock(hashtextextended(#{key},0))) x") boolean lock(String key);
    @Update("UPDATE laslog.gateway_game_connections SET state='ENDED',state_version=state_version+1,ended_at=#{at} WHERE connection_id=#{id} AND gateway_id=#{gateway} AND state='IDENTITY_CONFIRMED' AND confirmed_at IS NOT NULL AND principal_id IS NOT NULL AND state_version=#{expected}") int end(@Param("id")UUID id,@Param("gateway")UUID gateway,@Param("expected")long expected,@Param("at")Instant at);
    @Update("UPDATE laslog.minecraft_binding_challenges SET state='ENDED',digest_key_id=NULL,secret_digest=NULL WHERE connection_id=#{id} AND state IN('PENDING','CONSUMED')") int endChallenges(UUID id);
    @Select("SELECT NOT EXISTS(SELECT 1 FROM laslog.minecraft_binding_challenges WHERE connection_id=#{id} AND (state IN('PENDING','CONSUMED') OR digest_key_id IS NOT NULL OR secret_digest IS NOT NULL))") boolean challengesEnded(UUID id);
    @Insert("INSERT INTO laslog.platform_connection_end_operations(operation_id,actor_principal_id,payload,created_at,retain_until) VALUES(#{id},#{actor},#{payload},#{at},#{until})") int insert(@Param("id")UUID id,@Param("actor")UUID actor,@Param("payload")String payload,@Param("at")Instant at,@Param("until")Instant until);
    @Insert("INSERT INTO laslog.platform_connection_end_commands(operation_id,command_id) SELECT #{operation},command_id FROM laslog.gateway_execution_commands WHERE gateway_id=#{gateway} AND connection_id=#{connection} AND source_type='CONNECTION' AND source_id=#{connection} AND action='END_CONNECTION' AND target_id IS NULL AND event_transaction=txid_current()") int capture(@Param("operation")UUID operation,@Param("gateway")UUID gateway,@Param("connection")UUID connection);
    @Select("SELECT operation_id id,payload,retain_until FROM laslog.platform_connection_end_operations WHERE operation_id=#{id} AND actor_principal_id=#{actor}") Operation operation(@Param("id")UUID id,@Param("actor")UUID actor);
    @Select("SELECT c.state,p.accepted_at physical_closed_at FROM laslog.platform_connection_end_commands m JOIN laslog.gateway_execution_commands c USING(command_id) LEFT JOIN laslog.gateway_physical_closures p ON p.gateway_id=c.gateway_id AND p.native_handle=c.native_handle WHERE m.operation_id=#{id} AND c.action='END_CONNECTION' AND c.target_id IS NULL FOR SHARE OF c") Execution execution(UUID id);
    @Select("SELECT payload,expires_at FROM laslog.platform_connection_end_receipts WHERE actor_principal_id=#{actor} AND idempotency_key=#{key}") Receipt receipt(@Param("actor")UUID actor,@Param("key")String key);
    @Insert("INSERT INTO laslog.platform_connection_end_receipts(receipt_id,actor_principal_id,idempotency_key,payload,created_at,expires_at) VALUES(#{id},#{actor},#{key},#{payload},#{at},#{until})") int receiptInsert(@Param("id")UUID id,@Param("actor")UUID actor,@Param("key")String key,@Param("payload")String payload,@Param("at")Instant at,@Param("until")Instant until);
}
