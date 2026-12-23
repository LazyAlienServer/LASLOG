package org.las.log.gateway;

import java.util.*;
import java.util.function.Supplier;
import org.las.log.api.*;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.platform.PlatformGate;
import org.las.log.server.ServerScopes;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Authentication is only a snapshot; every owning operation locks/revalidates current authority.
 */
public final class GatewayServiceIdentity {
    public record Proof(UUID gatewayId, long generation, long revision) {}

    public record View(
            UUID gatewayId, String credentialGeneration, String revision, List<UUID> serverIds) {}

    private final GatewayMapper mapper;
    private final GatewayCredentials credentials;
    private final PlatformGate entry;
    private final ServerScopes servers;
    private final TransactionTemplate transaction;

    public GatewayServiceIdentity(
            GatewayMapper mapper,
            GatewayCredentials credentials,
            PlatformGate entry,
            ServerScopes servers,
            PlatformTransactionManager transactions) {
        this.mapper = mapper;
        this.credentials = credentials;
        this.entry = entry;
        this.servers = servers;
        transaction = new TransactionTemplate(transactions);
    }

    public Proof authenticate(String token) {
        UUID id = credentials.reference(token);
        var row = mapper.get(id);
        if (row == null
                || !row.state().equals("ACTIVE")
                || !credentials.matches(token, row.keyId(), row.digest())) unauthorized();
        return new Proof(row.id(), row.generation(), row.revision());
    }

    public View self(Proof proof) {
        return withCurrent(
                proof,
                null,
                () -> {
                    var ids = mapper.scopes(proof.gatewayId());
                    // Lock archived rows too, in the same UUID order as scope changes.
                    List<UUID> allowed =
                            ids.isEmpty()
                                    ? List.of()
                                    : servers.shareScopes(ids).stream()
                                            .filter(server -> server.state().equals("ACTIVE"))
                                            .map(ServerScopes.Scope::id)
                                            .toList();
                    return new View(
                            proof.gatewayId(),
                            Long.toString(proof.generation()),
                            Long.toString(proof.revision()),
                            allowed);
                });
    }

    /**
     * Work must remain local/transactional. Future endpoints also validate their recorded gateway
     * owner.
     */
    public <T> T withCurrent(Proof proof, UUID target, Supplier<T> work) {
        if (proof == null) unauthorized();
        try {
            return transaction.execute(
                    status -> {
                        if (!entry.shareGate()) unavailable();
                        validate(proof, mapper.share(proof.gatewayId()));
                        if (target != null) scope(proof.gatewayId(), target);
                        T result = work.get();
                        validate(proof, mapper.get(proof.gatewayId()));
                        if (target != null) scope(proof.gatewayId(), target);
                        return result;
                    });
        } catch (ApiException denied) {
            throw denied;
        } catch (RuntimeException unavailable) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    public <T> T withExclusive(Proof proof, Supplier<T> work) {
        if (proof == null) unauthorized();
        try {
            return transaction.execute(
                    status -> {
                        if (!entry.exclusiveGate()) unavailable();
                        validate(proof, mapper.lock(proof.gatewayId()));
                        T result = work.get();
                        validate(proof, mapper.get(proof.gatewayId()));
                        return result;
                    });
        } catch (ApiException denied) {
            throw denied;
        } catch (RuntimeException failure) {
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        }
    }

    private void scope(UUID gateway, UUID target) {
        var row = servers.shareScope(target);
        if (row == null
                || !row.state().equals("ACTIVE")
                || !mapper.scopes(gateway).contains(target))
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private static void validate(Proof proof, GatewayMapper.Row row) {
        if (proof == null
                || row == null
                || !row.id().equals(proof.gatewayId())
                || !row.state().equals("ACTIVE")
                || row.generation() != proof.generation()) unauthorized();
        if (row.revision() != proof.revision()) throw new ApiException(ApiErrorCode.ACCESS_DENIED);
    }

    private static void unauthorized() {
        throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
