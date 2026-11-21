package org.las.log.gateway.binding;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface PremiumReleaseMapper {
    record Link(UUID id,UUID identity,UUID principal,Instant createdAt,String state,long revision) { }
    record Native(UUID gateway,UUID handle,UUID connection,UUID attempt) { }
    record Operation(UUID id,String payload,int expectedCommands,Instant retainUntil) { }
    record Receipt(String payload,Instant expiresAt) { }
    record Command(UUID id,String state,String outcome,Instant physicalClosedAt) { }
    @Select("SELECT link_id id,identity_uuid identity,principal_id principal,created_at,state,management_revision revision FROM laslog.minecraft_identity_links WHERE mode='PREMIUM' AND identity_uuid=#{identity} AND state='ACTIVE'") Link active(UUID identity);
    @Select("SELECT link_id id,identity_uuid identity,principal_id principal,created_at,state,management_revision revision FROM laslog.minecraft_identity_links WHERE mode='PREMIUM' AND link_id=#{id}") Link link(UUID id);
    @Select("SELECT gateway_id gateway,native_handle handle,connection_id connection,attempt_id attempt FROM laslog.gateway_game_connections WHERE mode='PREMIUM' AND link_id=#{link} AND principal_id=#{principal} AND state='IDENTITY_CONFIRMED' ORDER BY gateway_id,native_handle,connection_id") List<Native> affected(@Param("link")UUID link,@Param("principal")UUID principal);
    @Select("SELECT true FROM (SELECT pg_advisory_xact_lock(hashtextextended(#{key},0))) locked") boolean lock(String key);
    @Update("UPDATE laslog.minecraft_identity_links SET state='RELEASED',ended_at=#{at} WHERE link_id=#{id} AND mode='PREMIUM' AND state='ACTIVE' AND principal_id=#{principal} AND management_revision=#{revision}") int release(@Param("id")UUID id,@Param("principal")UUID principal,@Param("revision")long revision,@Param("at")Instant at);
    @Update("UPDATE laslog.gateway_game_connections SET state='ENDED',state_version=state_version+1,ended_at=#{at} WHERE connection_id=#{id} AND mode='PREMIUM' AND link_id=#{link} AND state='IDENTITY_CONFIRMED'") int end(@Param("id")UUID id,@Param("link")UUID link,@Param("at")Instant at);
    @Update("UPDATE laslog.minecraft_binding_challenges SET state='ENDED',digest_key_id=NULL,secret_digest=NULL WHERE mode='PREMIUM' AND connection_id=#{id} AND state IN('PENDING','CONSUMED')") int endChallenges(UUID id);
    @Select("SELECT NOT EXISTS(SELECT 1 FROM laslog.minecraft_binding_challenges WHERE connection_id=#{id} AND mode='PREMIUM' AND (state IN('PENDING','CONSUMED') OR digest_key_id IS NOT NULL OR secret_digest IS NOT NULL))") boolean challengesEnded(UUID id);
    @Insert("INSERT INTO laslog.premium_unlink_operations(operation_id,actor_principal_id,payload,expected_commands,created_at,retain_until) VALUES(#{id},#{actor},#{payload},#{expected},#{at},#{until})") int insert(@Param("id")UUID id,@Param("actor")UUID actor,@Param("payload")String payload,@Param("expected")int expected,@Param("at")Instant at,@Param("until")Instant until);
    @Insert("INSERT INTO laslog.premium_unlink_operation_commands(operation_id,command_id) SELECT #{operation},command_id FROM laslog.gateway_execution_commands WHERE event_transaction=txid_current() AND source_type='LINK' AND source_id=#{link} AND action='END_CONNECTION' AND target_id IS NULL") int capture(@Param("operation")UUID operation,@Param("link")UUID link);
    @Select("SELECT c.command_id id,c.state,c.outcome,p.accepted_at physical_closed_at FROM laslog.premium_unlink_operation_commands m JOIN laslog.gateway_execution_commands c USING(command_id) LEFT JOIN laslog.gateway_physical_closures p ON p.gateway_id=c.gateway_id AND p.native_handle=c.native_handle WHERE m.operation_id=#{id} AND c.action='END_CONNECTION' AND c.target_id IS NULL ORDER BY c.command_id FOR SHARE OF c") List<Command> commands(UUID id);
    @Select("SELECT operation_id id,payload,expected_commands,retain_until FROM laslog.premium_unlink_operations WHERE operation_id=#{id} AND actor_principal_id=#{actor}") Operation operation(@Param("id")UUID id,@Param("actor")UUID actor);
    @Select("SELECT payload,expires_at FROM laslog.premium_unlink_receipts WHERE actor_principal_id=#{actor} AND idempotency_key=#{key}") Receipt receipt(@Param("actor")UUID actor,@Param("key")String key);
    @Insert("INSERT INTO laslog.premium_unlink_receipts(receipt_id,actor_principal_id,idempotency_key,payload,created_at,expires_at) VALUES(#{id},#{actor},#{key},#{payload},#{at},#{until})") int receiptInsert(@Param("id")UUID id,@Param("actor")UUID actor,@Param("key")String key,@Param("payload")String payload,@Param("at")Instant at,@Param("until")Instant until);
}
