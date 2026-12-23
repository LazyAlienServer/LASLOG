package org.las.log.gateway.admission;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.*;
import org.las.log.gateway.admission.infrastructure.GatewayAdmissionMapper;
import org.las.log.gateway.admission.infrastructure.GatewayAdmissionMapper.*;
import org.las.log.gateway.binding.MinecraftBindingService;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.GatewayLoginService;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Connection;
import org.las.log.identity.access.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerRestrictions;
import org.las.log.server.ServerScopes;
import org.las.log.server.WhitelistSupport;
import org.las.log.server.infrastructure.*;

/**
 * Current per-target decision, never a physical arrival/commit acknowledgement or reusable bearer
 * permit.
 */
public final class GatewayAdmissionService {
    public record Request(
            UUID transferId,
            long transferSequence,
            UUID targetServerId,
            String targetServerName,
            Long endpointRevision) {
        public Request(UUID transferId, long sequence, UUID target) {
            this(transferId, sequence, target, null, null);
        }
    }

    public record Decision(
            UUID connectionId,
            UUID transferId,
            long transferSequence,
            UUID targetServerId,
            UUID decisionId,
            String decision,
            String reasonCode,
            String authorizationRevision,
            Instant issuedAt,
            Instant expiresAt,
            String executionVersion,
            String targetServerName,
            String endpointRevision) {}

    private record Authority(String reason, String revision, Instant until) {}

    private final GatewayAdmissionMapper mapper;
    private final GatewayServiceIdentity identities;
    private final GatewayMapper gateways;
    private final GatewayLoginMapper login;
    private final GatewayLoginService lifecycle;
    private final MinecraftBindingService binding;
    private final MinecraftBindingMapper links;
    private final EntryMapper entry;
    private final ServerScopes servers;
    private final WhitelistSupport support;
    private final ServerRestrictions bans;
    private final SsoAccessObservationService access;
    private final GatewayAdmissionProperties policy;
    private final org.las.log.gateway.execution.infrastructure.GatewayExecutionMapper execution;
    private final org.las.log.gateway.infrastructure.GatewayEndpointMapper endpoints;

    public GatewayAdmissionService(
            GatewayAdmissionMapper mapper,
            GatewayServiceIdentity identities,
            GatewayMapper gateways,
            GatewayLoginMapper login,
            GatewayLoginService lifecycle,
            MinecraftBindingService binding,
            MinecraftBindingMapper links,
            EntryMapper entry,
            ServerScopes servers,
            WhitelistSupport support,
            ServerRestrictions bans,
            SsoAccessObservationService access,
            GatewayAdmissionProperties policy,
            org.las.log.gateway.execution.infrastructure.GatewayExecutionMapper execution,
            org.las.log.gateway.infrastructure.GatewayEndpointMapper endpoints) {
        policy.validate();
        this.mapper = mapper;
        this.identities = identities;
        this.gateways = gateways;
        this.login = login;
        this.lifecycle = lifecycle;
        this.binding = binding;
        this.links = links;
        this.entry = entry;
        this.servers = servers;
        this.support = support;
        this.bans = bans;
        this.access = access;
        this.policy = policy;
        this.execution = execution;
        this.endpoints = endpoints;
    }

    public Decision evaluate(GatewayServiceIdentity.Proof proof, UUID id, Request request) {
        if (proof == null) throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        if (id == null
                || request == null
                || request.transferId() == null
                || (request.targetServerId() == null
                        && (!GatewayEndpointService.validName(request.targetServerName())
                                || request.endpointRevision() == null
                                || request.endpointRevision() < 0))
                || request.transferSequence() < 1
                || request.transferSequence() > 9007199254740991L)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        Connection initial = login.connection(id);
        if (initial == null || !initial.gateway().equals(proof.gatewayId()))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        SsoAccessObservation observation = null;
        if (initial.state().equals("IDENTITY_CONFIRMED")) {
            var confirmed = links.connectionBinding(id);
            var principal =
                    confirmed == null || confirmed.principal() == null
                            ? null
                            : links.accountSubject(confirmed.principal());
            if (principal == null) unavailable();
            observation = access.current(principal.subject());
            if (!observation.issuer().equals(principal.issuer())) unavailable();
        }
        final var observed = observation;
        java.util.function.Supplier<Decision> command =
                () ->
                        identities.withCurrent(
                                proof, null, () -> execute(proof, id, request, observed));
        return observed == null ? command.get() : access.withCurrent(observed, command);
    }

    private Decision execute(
            GatewayServiceIdentity.Proof proof,
            UUID id,
            Request request,
            SsoAccessObservation observation) {
        lifecycle.currentTimeProofs();
        org.las.log.gateway.infrastructure.GatewayEndpointMapper.Endpoint endpoint = null;
        if (request.targetServerName() != null) {
            endpoint = endpoints.lock(proof.gatewayId(), request.targetServerName());
            if (endpoint == null || !endpoint.present() || endpoint.server() == null)
                throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            if (endpoint.revision() != request.endpointRevision())
                throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
            request =
                    new Request(
                            request.transferId(),
                            request.transferSequence(),
                            endpoint.server(),
                            request.targetServerName(),
                            request.endpointRevision());
        } else if (endpoints.inventory(proof.gatewayId()) != null)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        if (!gateways.scopes(proof.gatewayId()).contains(request.targetServerId()))
            throw new ApiException(ApiErrorCode.ACCESS_DENIED);
        var server = servers.shareScope(request.targetServerId());
        if (!login.lockKey("gateway-admission:" + proof.gatewayId() + ":" + request.transferId()))
            unavailable();
        Connection connection = binding.connection(id, proof.gatewayId());
        binding.branch(connection, false);
        binding.identity(connection);
        execution.ensureHead(id);
        Long floor = execution.version(id);
        if (floor == null) unavailable();
        var original = mapper.operation(proof.gatewayId(), request.transferId());
        if (original != null
                && (!original.connection().equals(id)
                        || original.sequence() != request.transferSequence()
                        || !original.target().equals(request.targetServerId())))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        if (original != null) {
            var key = endpoints.admission(proof.gatewayId(), request.transferId());
            if (endpoint != null
                    && (key == null
                            || !key.endpoint().equals(endpoint.id())
                            || key.revision() != endpoint.revision()
                            || !key.name().equals(endpoint.name())))
                throw new ApiException(ApiErrorCode.ADMISSION_NO_LONGER_VALID);
        }
        long latest = mapper.latest(id);
        if (request.transferSequence() < latest
                || (original == null && request.transferSequence() == latest))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        Authority authority =
                authority(proof, connection, server, request.targetServerId(), observation);
        if (original != null) {
            var receipt = mapper.receipt(proof.gatewayId(), request.transferId());
            if (receipt == null
                    || !now().isBefore(receipt.expiresAt())
                    || (receipt.outcome().equals("ALLOW")
                            && (receipt.executionVersion() != floor
                                    || authority.reason() != null
                                    || !receipt.revision().equals(authority.revision()))))
                throw new ApiException(ApiErrorCode.ADMISSION_NO_LONGER_VALID);
            if (receipt.outcome().equals("ALLOW")) lifecycle.currentAdmission(receipt.decision());
            lifecycle.proofBefore(receipt.expiresAt());
            return decision(receipt, endpoint);
        }
        if (mapper.count(id) >= policy.maximumOperationsPerConnection()) unavailable();
        Instant time = now(), until = min(time.plus(policy.decisionValidity()), authority.until());
        if (!time.isBefore(until)) unavailable();
        UUID decision = BusinessIds.at(time);
        require(
                mapper.insertOperation(
                        new Operation(
                                proof.gatewayId(),
                                request.transferId(),
                                id,
                                request.transferSequence(),
                                request.targetServerId(),
                                decision)));
        if (endpoint != null)
            require(
                    endpoints.insertAdmission(
                            new org.las.log.gateway.infrastructure.GatewayEndpointMapper.Admission(
                                    proof.gatewayId(),
                                    request.transferId(),
                                    endpoint.id(),
                                    endpoint.revision(),
                                    endpoint.name())));
        var receipt =
                new Receipt(
                        proof.gatewayId(),
                        request.transferId(),
                        id,
                        request.transferSequence(),
                        request.targetServerId(),
                        decision,
                        authority.reason() == null ? "ALLOW" : "DENY",
                        authority.reason(),
                        authority.revision(),
                        time,
                        until,
                        floor);
        require(mapper.insertReceipt(receipt));
        var current = binding.connection(id, proof.gatewayId());
        binding.branch(current, false);
        var finalAuthority =
                authority(
                        proof,
                        current,
                        servers.shareScope(request.targetServerId()),
                        request.targetServerId(),
                        observation);
        if (endpoint != null && !endpoint.equals(endpoints.get(proof.gatewayId(), endpoint.name())))
            unavailable();
        if (!Objects.equals(authority.reason(), finalAuthority.reason())
                || !authority.revision().equals(finalAuthority.revision())
                || !floor.equals(execution.version(id))
                || !now().isBefore(until)) unavailable();
        lifecycle.proofBefore(until);
        return decision(receipt, endpoint);
    }

    private Authority authority(
            GatewayServiceIdentity.Proof proof,
            Connection connection,
            ServerScopes.Scope server,
            UUID target,
            SsoAccessObservation observation) {
        Instant time = now();
        String reason = null;
        var facts = new ArrayList<String>();
        facts.add(proof.toString());
        facts.add(Long.toString(mapper.authorityRevision()));
        facts.add(connection.id() + ":" + connection.version());
        if (!connection.state().equals("IDENTITY_CONFIRMED"))
            return new Authority(
                    "IDENTITY_CONFIRMATION_REQUIRED",
                    hash(facts.toString()),
                    connection.expiresAt());
        var confirmed = links.connectionBinding(connection.id());
        if (observation == null
                || confirmed == null
                || observation.state().decision() != SsoAccessState.Decision.ALLOWED)
            throw new ApiException(ApiErrorCode.SSO_STATE_UNAVAILABLE);
        var owner = links.active(connection.mode(), connection.uuid());
        if (owner == null
                || !owner.id().equals(confirmed.link())
                || !owner.principal().equals(confirmed.principal())
                || !links.eligiblePrincipal(
                        owner.principal(), observation.issuer(), observation.subject()))
            throw new ApiException(ApiErrorCode.IDENTITY_UNAVAILABLE);
        if (!links.currentConfirmed(connection.id(), time))
            throw new ApiException(ApiErrorCode.SSO_STATE_UNAVAILABLE);
        if (!links.confirmedRouteCurrent(connection.id()))
            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        var profile = entry.profile(owner.principal());
        if (profile == null || time.isBefore(profile.enteredAt())) unavailable();
        facts.add(owner.id() + ":" + owner.principal() + ":" + confirmed.routeGeneration());
        facts.add(observation.state().stateEpoch() + ":" + observation.state().version());
        facts.add(profile.revision() + ":" + profile.member());
        Instant until = observation.validUntil();
        if (server == null || !server.state().equals("ACTIVE")) reason = "SERVER_INACTIVE";
        else {
            if (time.isBefore(server.createdAt())) unavailable();
            facts.add(server.id() + ":" + server.revision());
        }
        var ban = bans.storedBan(owner.principal(), target);
        if (ban != null) {
            if (time.isBefore(ban.createdAt())) unavailable();
            facts.add(ban.banId() + ":" + ban.revision() + ":" + ban.expiresAt());
            if (ban.expiresAt() == null || time.isBefore(ban.expiresAt()))
                reason = reason == null ? "SERVER_BANNED" : reason;
        }
        if (mapper.futureQualification(owner.principal(), target, time)) unavailable();
        if (!profile.member() && !mapper.visitorQualified(owner.principal(), target, time))
            reason = reason == null ? "VISITOR_ACCESS_ENDED" : reason;
        var rows = support.sources(owner.principal(), target, time);
        if (rows.size() > 100) unavailable();
        facts.add(String.valueOf(support.revision(owner.principal(), target)));
        facts.add(rows.toString());
        if (rows.isEmpty()) reason = reason == null ? "WHITELIST_REQUIRED" : reason;
        for (var source : rows)
            if (source.supportedUntil() != null) until = min(until, source.supportedUntil());
        return new Authority(reason, hash(facts.toString()), until);
    }

    private Instant now() {
        return lifecycle.now();
    }

    private static Decision decision(
            Receipt row,
            org.las.log.gateway.infrastructure.GatewayEndpointMapper.Endpoint endpoint) {
        return new Decision(
                row.connection(),
                row.transfer(),
                row.sequence(),
                row.target(),
                row.decision(),
                row.outcome(),
                row.reason(),
                row.revision(),
                row.issuedAt(),
                row.expiresAt(),
                Long.toString(row.executionVersion()),
                endpoint == null ? null : endpoint.name(),
                endpoint == null ? null : Long.toString(endpoint.revision()));
    }

    private static Instant min(Instant one, Instant two) {
        return one.isBefore(two) ? one : two;
    }

    private static String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void require(int rows) {
        if (rows != 1) unavailable();
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
