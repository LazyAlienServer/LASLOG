package org.las.log.gateway.binding;

import static org.las.log.gateway.binding.BindingProtocol.*;

import java.net.URI;
import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.*;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper.*;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.GatewayLoginService;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Connection;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.platform.entry.InvitationSecrets;

/**
 * Machine challenge issuance and shared current physical/branch/link checks; never a browser
 * principal from game input.
 */
public final class MinecraftBindingService {
    private final MinecraftBindingMapper mapper;
    private final GatewayLoginMapper login;
    private final GatewayMapper gateways;
    private final GatewayServiceIdentity identities;
    private final GatewayLoginService lifecycle;
    private final MinecraftBindingProperties policy;
    private final InvitationSecrets secrets;
    private final String confirmationLinkPrefix;

    public MinecraftBindingService(
            MinecraftBindingMapper mapper,
            GatewayLoginMapper login,
            GatewayMapper gateways,
            GatewayServiceIdentity identities,
            GatewayLoginService lifecycle,
            MinecraftBindingProperties policy,
            URI publicOrigin) {
        policy.validate();
        this.mapper = mapper;
        this.login = login;
        this.gateways = gateways;
        this.identities = identities;
        this.lifecycle = lifecycle;
        this.policy = policy;
        if (publicOrigin == null
                || !"https".equals(publicOrigin.getScheme())
                || publicOrigin.getHost() == null
                || publicOrigin.getRawUserInfo() != null
                || publicOrigin.getRawQuery() != null
                || publicOrigin.getRawFragment() != null
                || !"".equals(publicOrigin.getRawPath()))
            throw new IllegalArgumentException(
                    "laslog.bff.public-origin must be an HTTPS origin without a path");
        confirmationLinkPrefix = publicOrigin + "/minecraft-confirm#token=";
        secrets =
                new InvitationSecrets(
                        new SecurityStateProperties(
                                true, policy.activeDigestKeyId(), policy.digestKeys()),
                        "LASLOG Minecraft binding challenge v1");
    }

    public Offer issue(GatewayServiceIdentity.Proof proof, UUID id, IssueRequest request) {
        if (request == null || request.operationId() == null) invalid();
        return identities.withCurrent(
                proof,
                null,
                () -> {
                    lock(
                            "minecraft-challenge-operation:"
                                    + proof.gatewayId()
                                    + ":"
                                    + request.operationId());
                    lifecycle.currentTimeProofs();
                    Connection connection = connection(id, proof.gatewayId());
                    branch(connection, false);
                    if (connection.mode().equals("PREMIUM")) identity(connection);
                    if (!connection.state().equals("AWAITING_CONFIRMATION"))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    var repeated = mapper.byOperation(proof.gatewayId(), request.operationId());
                    if (repeated != null) {
                        if (!repeated.connection().equals(id)
                                || !Objects.equals(
                                        repeated.replaces(), request.replaceChallengeId()))
                            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                        lifecycle.currentChallenge(repeated.id());
                        return offer(repeated, null);
                    }
                    if (mapper.operationChallenge(proof.gatewayId(), request.operationId()) != null)
                        throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
                    var pending = mapper.pending(id);
                    if (request.replaceChallengeId() == null) {
                        if (pending != null) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    } else {
                        if (pending == null || !pending.id().equals(request.replaceChallengeId()))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        if (now().isBefore(
                                        pending.createdAt()
                                                .plus(policy.minimumReplacementInterval())))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        require(mapper.replace(pending.id()));
                    }
                    if (mapper.challengeCount(id) >= policy.maximumChallengesPerConnection())
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    Instant time = now();
                    UUID challengeId = BusinessIds.at(time);
                    var secret = secrets.issue(challengeId);
                    Instant until = min(time.plusSeconds(300), connection.expiresAt());
                    var challenge =
                            new Challenge(
                                    challengeId,
                                    connection.gateway(),
                                    connection.handle(),
                                    id,
                                    request.operationId(),
                                    request.replaceChallengeId(),
                                    connection.requirement(),
                                    connection.mode(),
                                    connection.name(),
                                    time,
                                    until,
                                    secret.keyId(),
                                    secret.digest(),
                                    "PENDING",
                                    null,
                                    null,
                                    null,
                                    null);
                    require(mapper.insertChallenge(challenge));
                    require(
                            mapper.saveOperation(
                                    proof.gatewayId(), request.operationId(), id, challengeId));
                    live(challenge, connection);
                    return offer(challenge, confirmationLinkPrefix + secret.token());
                });
    }

    public UUID reference(String token) {
        try {
            return secrets.reference(token);
        } catch (ApiException invalid) {
            throw new ApiException(ApiErrorCode.CHALLENGE_UNAVAILABLE);
        }
    }

    public Challenge verified(String token) {
        var row = mapper.challenge(reference(token));
        if (row == null
                || row.keyId() == null
                || row.digest() == null
                || !secrets.matches(token, row.keyId(), row.digest()))
            throw new ApiException(ApiErrorCode.CHALLENGE_UNAVAILABLE);
        return row;
    }

    public Connection connection(UUID id, UUID expectedGateway) {
        var initial = login.connection(id);
        if (initial == null
                || (expectedGateway != null && !initial.gateway().equals(expectedGateway)))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        var gateway = gateways.share(initial.gateway());
        if (gateway == null || !gateway.state().equals("ACTIVE"))
            throw new ApiException(ApiErrorCode.CONNECTION_ENDED);
        var physical = login.lockNative(initial.gateway(), initial.handle());
        var current = login.connection(id);
        if (physical == null
                || physical.endedAt() != null
                || current == null
                || current.state().equals("ENDED")
                || current.pendingConfirmationExpired(now()))
            throw new ApiException(ApiErrorCode.CONNECTION_ENDED);
        if (current.state().equals("AWAITING_CONFIRMATION"))
            lifecycle.currentAttempt(current.attempt());
        return current;
    }

    /**
     * Lock ordering: physical -> name(for legacy) -> identity. Caller owns platform/gateway gates.
     */
    public Long branch(Connection connection, boolean establish) {
        var attempt = login.attempt(connection.attempt());
        if (attempt == null) throw new ApiException(ApiErrorCode.CONNECTION_ENDED);
        if (attempt.method().equals("UUID_HINT")) return null;
        var stored = mapper.connectionBinding(connection.id());
        if (connection.state().equals("IDENTITY_CONFIRMED")
                && mapper.preservedRoute(connection.id())) return stored.routeGeneration();
        lock("minecraft-route:" + attempt.nameKey());
        var route = login.route(attempt.nameKey());
        if (!connection.state().equals("IDENTITY_CONFIRMED")
                && !mapper.legacyAttemptCurrent(attempt.id()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        var confirmed = mapper.connectionBinding(connection.id());
        Long expected =
                confirmed != null && confirmed.routeGeneration() != null
                        ? confirmed.routeGeneration()
                        : attempt.routeGeneration();
        if (expected != null) {
            if (route == null
                    || route.generation() != expected
                    || !route.mode().equals(connection.mode()))
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
            return route.generation();
        }
        if (route != null) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        if (attempt.window() != null) {
            var window = login.window(attempt.nameKey());
            if (window == null
                    || !window.id().equals(attempt.window())
                    || !now().isBefore(window.expiresAt()))
                throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        }
        if (establish) {
            Long generation = mapper.establishLegacyRoute(attempt.nameKey(), connection.mode());
            if (generation == null) unavailable();
            mapper.clearWindow(attempt.nameKey());
            if (login.window(attempt.nameKey()) != null) unavailable();
            return generation;
        }
        return null;
    }

    public Link identity(Connection connection) {
        lock("minecraft-identity:" + connection.mode() + ":" + connection.uuid());
        if (connection.mode().equals("PREMIUM")
                && !mapper.premiumAttemptCurrent(connection.uuid(), connection.attempt()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        return mapper.active(connection.mode(), connection.uuid());
    }

    public String routeEffect(Connection connection) {
        var attempt = login.attempt(connection.attempt());
        return attempt.method().equals("UUID_HINT")
                ? "NO_COMPATIBILITY_WRITE"
                : attempt.routeGeneration() == null
                        ? "ESTABLISH_MISSING_ROUTE"
                        : "CHECK_EXISTING_ROUTE";
    }

    public void live(Challenge challenge, Connection connection) {
        lifecycle.currentChallenge(challenge.id());
        if (!now().isBefore(challenge.expiresAt()))
            throw new ApiException(ApiErrorCode.CHALLENGE_EXPIRED);
        lifecycle.proofBefore(challenge.expiresAt());
        if (!challenge.connection().equals(connection.id())
                || !challenge.gateway().equals(connection.gateway())
                || !challenge.handle().equals(connection.handle())
                || !challenge.mode().equals(connection.mode())
                || !challenge.name().equals(connection.name())
                || !challenge.purpose().equals(connection.requirement())) unavailable();
        connection(connection.id(), connection.gateway());
    }

    public Instant now() {
        return lifecycle.now();
    }

    private Offer offer(Challenge row, String url) {
        return new Offer(
                row.operation(),
                row.connection(),
                row.id(),
                row.purpose(),
                row.mode(),
                row.name(),
                row.expiresAt(),
                url,
                url == null ? "ALREADY_DELIVERED" : "FIRST_DELIVERY");
    }

    private void lock(String key) {
        if (!login.lockKey(key)) unavailable();
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void require(int rows) {
        if (rows != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
