package org.las.log.gateway.binding.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface MinecraftBindingMapper {
    record Link(
            UUID id,
            String mode,
            UUID uuid,
            UUID principal,
            Instant createdAt,
            Instant endedAt,
            String state) {}

    record Challenge(
            UUID id,
            UUID gateway,
            UUID handle,
            UUID connection,
            UUID operation,
            UUID replaces,
            String purpose,
            String mode,
            String name,
            Instant createdAt,
            Instant expiresAt,
            String keyId,
            String digest,
            String state,
            UUID consumedBy,
            UUID link,
            String result,
            Instant consumedAt) {
        @Override
        public String toString() {
            return "MinecraftChallenge[secret=REDACTED]";
        }
    }

    record Confirmation(UUID principal, UUID login, UUID generation) {}

    record ConnectionBinding(UUID link, UUID principal, Long routeGeneration, String epoch) {}

    Link active(@Param("mode") String mode, @Param("uuid") UUID uuid);

    Link link(@Param("id") UUID id);

    @Select(
            "SELECT EXISTS(SELECT 1 FROM laslog.gateway_login_attempts a WHERE a.attempt_id=#{attempt} AND NOT EXISTS(SELECT 1 FROM laslog.minecraft_identity_links l WHERE l.mode='PREMIUM' AND l.identity_uuid=#{uuid} AND l.state='RELEASED' AND coalesce(l.release_order,0)>=coalesce(a.evidence_order,0)))")
    boolean premiumAttemptCurrent(@Param("uuid") UUID uuid, @Param("attempt") UUID attempt);

    @Select("SELECT coalesce(laslog.legacy_attempt_current(#{id}),false)")
    boolean legacyAttemptCurrent(UUID id);

    @Select(
            "SELECT EXISTS(SELECT 1 FROM laslog.minecraft_preserved_route_connections p JOIN laslog.gateway_game_connections c USING(connection_id) WHERE c.connection_id=#{id} AND c.state='IDENTITY_CONFIRMED' AND p.route_generation=c.confirmed_route_generation)")
    boolean preservedRoute(UUID id);

    @Select("SELECT laslog.establish_legacy_route(#{key},#{mode})")
    Long establishLegacyRoute(@Param("key") String key, @Param("mode") String mode);

    int insertLink(Link link);

    Challenge challenge(@Param("id") UUID id);

    Challenge byOperation(@Param("gateway") UUID gateway, @Param("operation") UUID operation);

    Challenge pending(@Param("connection") UUID connection);

    int challengeCount(@Param("connection") UUID connection);

    int insertChallenge(Challenge challenge);

    UUID operationChallenge(@Param("gateway") UUID gateway, @Param("operation") UUID operation);

    int saveOperation(
            @Param("gateway") UUID gateway,
            @Param("operation") UUID operation,
            @Param("connection") UUID connection,
            @Param("challenge") UUID challenge);

    boolean currentConfirmed(@Param("id") UUID id, @Param("time") Instant time);

    boolean confirmedRouteCurrent(@Param("id") UUID id);

    record AccountSubject(String issuer, UUID subject) {
        @Override
        public String toString() {
            return "AccountSubject[REDACTED]";
        }
    }

    AccountSubject accountSubject(@Param("id") UUID id);

    boolean eligiblePrincipal(
            @Param("id") UUID id, @Param("issuer") String issuer, @Param("subject") UUID subject);

    int replace(@Param("id") UUID id);

    int consume(
            @Param("id") UUID id,
            @Param("principal") UUID principal,
            @Param("link") UUID link,
            @Param("result") String result,
            @Param("time") Instant time);

    int confirmation(
            @Param("id") UUID id,
            @Param("principal") UUID principal,
            @Param("login") UUID login,
            @Param("generation") UUID generation,
            @Param("time") Instant time);

    Confirmation confirmedBy(@Param("id") UUID id);

    ConnectionBinding connectionBinding(@Param("id") UUID id);

    int confirmConnection(
            @Param("id") UUID id,
            @Param("link") UUID link,
            @Param("principal") UUID principal,
            @Param("route") Long route,
            @Param("epoch") String epoch,
            @Param("time") Instant time);

    int clearWindow(@Param("key") String key);

    int expiredChallenges(@Param("time") Instant time, @Param("limit") int limit);
}
