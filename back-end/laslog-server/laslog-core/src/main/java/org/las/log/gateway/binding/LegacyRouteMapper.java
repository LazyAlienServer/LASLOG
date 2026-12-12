package org.las.log.gateway.binding;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface LegacyRouteMapper {
    record Route(long revision,String mode) { }
    record Receipt(String payload,Instant expiresAt) { }
    record Operation(UUID id,String payload,Instant retainUntil) { }
    @Select("SELECT coalesce(h.revision,0) revision,r.selected_mode mode FROM (SELECT #{name}::text name_key) k LEFT JOIN laslog.minecraft_route_heads h USING(name_key) LEFT JOIN laslog.minecraft_name_routes r USING(name_key)") Route route(String name);
    @Select("SELECT true FROM (SELECT pg_advisory_xact_lock(hashtextextended('minecraft-route:'||#{name},0))) x") boolean lock(String name);
    @Insert("INSERT INTO laslog.minecraft_route_heads VALUES(#{name},0) ON CONFLICT DO NOTHING") int ensure(String name);
    @Update("UPDATE laslog.minecraft_route_heads SET revision=revision+1 WHERE name_key=#{name} AND revision=#{expected} AND revision<9223372036854775807") int advance(@Param("name")String name,@Param("expected")long expected);
    @Delete("DELETE FROM laslog.minecraft_name_routes WHERE name_key=#{name}") int clear(String name);
    @Delete("DELETE FROM laslog.minecraft_retry_windows WHERE name_key=#{name}") int clearWindow(String name);
    @Select("SELECT EXISTS(SELECT 1 FROM laslog.minecraft_retry_windows WHERE name_key=#{name})") boolean window(String name);
    @Insert("INSERT INTO laslog.minecraft_name_routes VALUES(#{name},#{mode},#{revision})") int insert(@Param("name")String name,@Param("mode")String mode,@Param("revision")long revision);
    @Select("SELECT laslog.legacy_owner_conflict(#{name},#{premium,jdbcType=OTHER})") boolean conflict(@Param("name")String name,@Param("premium")UUID premium);
    @Insert("INSERT INTO laslog.minecraft_preserved_route_connections(connection_id,route_generation) SELECT c.connection_id,c.confirmed_route_generation FROM laslog.gateway_game_connections c JOIN laslog.gateway_login_attempts a USING(attempt_id) JOIN laslog.minecraft_name_routes r ON r.name_key=a.name_key WHERE a.name_key=#{name} AND a.routing_method='LEGACY_NAME' AND c.state='IDENTITY_CONFIRMED' AND c.confirmed_route_generation=r.generation AND c.mode=r.selected_mode ON CONFLICT DO NOTHING") int preserve(String name);
    @Select("SELECT true FROM (SELECT pg_advisory_xact_lock(hashtextextended(#{key},0))) x") boolean keyLock(String key);
    @Select("SELECT payload,expires_at FROM laslog.legacy_route_receipts WHERE actor_principal_id=#{actor} AND idempotency_key=#{key}") Receipt receipt(@Param("actor")UUID actor,@Param("key")String key);
    @Insert("INSERT INTO laslog.legacy_route_receipts(receipt_id,actor_principal_id,idempotency_key,payload,created_at,expires_at) VALUES(#{id},#{actor},#{key},#{payload},#{at},#{until})") int receiptInsert(@Param("id")UUID id,@Param("actor")UUID actor,@Param("key")String key,@Param("payload")String payload,@Param("at")Instant at,@Param("until")Instant until);
    @Insert("INSERT INTO laslog.legacy_route_operations(operation_id,actor_principal_id,payload,created_at,retain_until) VALUES(#{id},#{actor},#{payload},#{at},#{until})") int operationInsert(@Param("id")UUID id,@Param("actor")UUID actor,@Param("payload")String payload,@Param("at")Instant at,@Param("until")Instant until);
    @Select("SELECT operation_id id,payload,retain_until FROM laslog.legacy_route_operations WHERE operation_id=#{id} AND actor_principal_id=#{actor}") Operation operation(@Param("id")UUID id,@Param("actor")UUID actor);
}
