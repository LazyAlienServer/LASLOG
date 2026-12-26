package org.las.log.gateway.login;

import static org.las.log.gateway.login.GatewayLoginRequests.*;
import static org.las.log.gateway.login.LoginProtocol.*;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.gateway.binding.infrastructure.MinecraftBindingMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.*;
import org.las.log.time.GatewayTimeProofs;

/** Owns machine END and physical closure; business termination is not physical evidence. */
public final class GatewayNativeTermination {
    private static final org.slf4j.Logger LOG =
            org.slf4j.LoggerFactory.getLogger(GatewayNativeTermination.class);

    private final GatewayLoginMapper mapper;
    private final GatewayServiceIdentity gateways;
    private final Clock clock;
    private final MinecraftBindingMapper bindings;
    private final GatewayTimeProofs timeProofs;

    public GatewayNativeTermination(
            GatewayLoginMapper mapper,
            GatewayServiceIdentity gateways,
            Clock clock,
            MinecraftBindingMapper bindings,
            GatewayTimeProofs timeProofs) {
        this.mapper = mapper;
        this.gateways = gateways;
        this.clock = clock;
        this.bindings = bindings;
        this.timeProofs = timeProofs;
    }

    public EndReceipt endConnection(
            GatewayServiceIdentity.Proof proof, UUID connectionId, EndRequest request) {
        if (request == null || request.operationId() == null || request.nativeHandle() == null)
            invalid();
        GatewayLoginEvidence.reason(request.reason());
        String fingerprint = hash(request.toString());
        Instant captured = now();
        Connection found = ownedConnection(mapper, proof, connectionId);
        if (!found.handle().equals(request.nativeHandle())) mismatch();
        return gateways.withCurrent(
                proof,
                null,
                () -> {
                    lockOperation(mapper, proof, "CONNECTION_END", request.operationId());
                    mapper.lockNative(proof.gatewayId(), found.handle());
                    var previous =
                            checkedReceipt(
                                    mapper.receipt(
                                            proof.gatewayId(),
                                            "CONNECTION_END",
                                            request.operationId()),
                                    fingerprint,
                                    found.handle(),
                                    captured);
                    if (previous == null) {
                        NativeTermination.end(
                                mapper,
                                proof.gatewayId(),
                                found.handle(),
                                request.reason().equals("NATIVE_CHANNEL_CLOSED")
                                        ? "CONNECTION_END_REPORTED"
                                        : request.reason(),
                                captured);
                        saveReceipt(
                                mapper,
                                proof,
                                "CONNECTION_END",
                                request.operationId(),
                                found.handle(),
                                found.id(),
                                null,
                                fingerprint,
                                captured);
                    }
                    return new EndReceipt(
                            request.operationId(), found.handle(), found.id(), "ENDED");
                });
    }

    public record PhysicalClosure(UUID nativeHandle, String state, Instant acceptedAt) {}

    public PhysicalClosure physicalClosure(GatewayServiceIdentity.Proof proof, UUID handle) {
        if (handle == null) invalid();
        return gateways.withCurrent(
                proof,
                null,
                () -> {
                    var time = mapper.physicalClosure(proof.gatewayId(), handle);
                    return new PhysicalClosure(
                            handle, time == null ? "UNKNOWN" : "PHYSICAL_CLOSED", time);
                });
    }

    private record RetryTicket(Attempt attempt, Instant received, UUID process) {}

    private record NativeEndResult(EndReceipt receipt, RetryTicket retry) {}

    private RetryTicket retryTicket(
            UUID gateway, UUID handle, NativeEndRequest request, Instant captured) {
        if (!request.kind().equals("RESULT")
                || !request.outcome().equals("SESSION_JOIN_NOT_CONFIRMED")) return null;
        var attempt = mapper.byNative(gateway, handle);
        if (attempt == null
                || !attempt.state().equals("DECIDED")
                || !attempt.method().equals("LEGACY_NAME")
                || !"PREMIUM".equals(attempt.mode())
                || attempt.routeGeneration() != null
                || attempt.window() != null) return null;
        return new RetryTicket(attempt, captured, timeProofs.generation());
    }

    /** The terminal handle tombstone also fences attempts that have not yet been created. */
    public EndReceipt endNative(
            GatewayServiceIdentity.Proof proof, UUID handle, NativeEndRequest request) {
        if (handle == null || request == null || request.operationId() == null) invalid();
        GatewayLoginEvidence.reason(request.reason());
        GatewayLoginEvidence.nativeEvent(request);
        String fingerprint = hash(request.toString());
        Instant captured = now();
        var accepted =
                gateways.withCurrent(
                        proof,
                        null,
                        () -> endNativeLocked(proof, handle, request, fingerprint, captured));
        if (accepted.retry() != null) openRetry(proof, accepted.retry());
        return accepted.receipt();
    }

    private NativeEndResult endNativeLocked(
            GatewayServiceIdentity.Proof proof,
            UUID handle,
            NativeEndRequest request,
            String fingerprint,
            Instant captured) {
        lockOperation(mapper, proof, "NATIVE_END", request.operationId());
        mapper.ensureNative(proof.gatewayId(), handle, captured);
        Native physical = mapper.lockNative(proof.gatewayId(), handle);
        var previous =
                checkedReceipt(
                        mapper.receipt(proof.gatewayId(), "NATIVE_END", request.operationId()),
                        fingerprint,
                        handle,
                        captured);
        if (previous != null)
            return new NativeEndResult(
                    new EndReceipt(request.operationId(), handle, previous.resource(), "ENDED"),
                    null);
        if ((request.reason().equals("NATIVE_CHANNEL_CLOSED") && request.sequence() == null)
                || "CLOSED".equals(request.kind())) {
            mapper.recordPhysicalClosure(proof.gatewayId(), handle, captured);
            if (mapper.physicalClosure(proof.gatewayId(), handle) == null) unavailable();
        }
        RetryTicket retry =
                recordNativeEvent(proof.gatewayId(), handle, physical, request, captured);
        NativeTermination.end(mapper, proof.gatewayId(), handle, request.reason(), captured);
        Connection connection = mapper.connectionByNative(proof.gatewayId(), handle);
        UUID id = connection == null ? null : connection.id();
        saveReceipt(
                mapper,
                proof,
                "NATIVE_END",
                request.operationId(),
                handle,
                id,
                request.sequence(),
                fingerprint,
                captured);
        return new NativeEndResult(
                new EndReceipt(request.operationId(), handle, id, "ENDED"), retry);
    }

    private RetryTicket recordNativeEvent(
            UUID gateway,
            UUID handle,
            Native physical,
            NativeEndRequest request,
            Instant captured) {
        if (request.sequence() == null
                || (physical.endedAt() != null
                        && !captured.isBefore(physical.endedAt().plusSeconds(90L * 86400))))
            return null;
        var sameKind = mapper.byKind(gateway, handle, request.kind());
        if (sameKind != null && sameKind.sequence() != request.sequence()) mismatch();
        var result = mapper.result(gateway, handle);
        if (request.kind().equals("CLOSED")
                && result != null
                && !result.outcome().equals(request.outcome())) mismatch();
        var observation = mapper.observation(gateway, handle, request.sequence());
        if (observation != null) {
            if (!observation.kind().equals(request.kind())
                    || !observation.outcome().equals(request.outcome())
                    || !Objects.equals(observation.cause(), request.closeCause())) mismatch();
            return null;
        }
        require(
                mapper.insertObservation(
                        new Observation(
                                BusinessIds.at(captured),
                                gateway,
                                handle,
                                request.sequence(),
                                request.kind(),
                                request.outcome(),
                                null,
                                null,
                                null,
                                request.closeCause(),
                                captured)));
        return retryTicket(gateway, handle, request, captured);
    }

    /**
     * Enabling proof is deliberately a separate transaction after terminal safety capture
     * committed.
     */
    private void openRetry(GatewayServiceIdentity.Proof proof, RetryTicket ticket) {
        try {
            gateways.withCurrent(
                    proof,
                    null,
                    () -> {
                        Attempt original = ticket.attempt();
                        if (!timeProofs.generation().equals(ticket.process())) return null;
                        if (mapper.lockNative(original.gateway(), original.handle()) == null)
                            return null;
                        var current = mapper.byNative(original.gateway(), original.handle());
                        var fact = mapper.result(original.gateway(), original.handle());
                        if (current == null
                                || !current.id().equals(original.id())
                                || !current.state().equals("ENDED")
                                || fact == null
                                || !fact.kind().equals("RESULT")
                                || !fact.outcome().equals("SESSION_JOIN_NOT_CONFIRMED")
                                || fact.sequence() != 1
                                || !fact.time().equals(ticket.received())) return null;
                        timeProofs.attempt(original.id());
                        Instant until = ticket.received().plusSeconds(300);
                        lockName(mapper, original.nameKey());
                        Instant at = now();
                        if (!at.isBefore(original.expiresAt())
                                || !at.isBefore(until)
                                || mapper.route(original.nameKey()) != null
                                || !bindings.legacyAttemptCurrent(original.id())) return null;
                        var window = mapper.window(original.nameKey());
                        if (window != null && at.isBefore(window.expiresAt())) return null;
                        if (!mapper.retryEligible(original.id(), ticket.received())) return null;
                        timeProofs.before(original.expiresAt());
                        timeProofs.before(until);
                        UUID id = BusinessIds.at(ticket.received());
                        require(mapper.retryHistoryInsert(original.nameKey(), until));
                        require(
                                mapper.retryWindowInsert(
                                        original.nameKey(), id, ticket.received(), until));
                        return null;
                    });
        } catch (ApiException ineligible) {
            if (ineligible.code() != ApiErrorCode.ATTEMPT_EXPIRED
                    && ineligible.code() != ApiErrorCode.STATE_CONFLICT)
                LOG.warn("Gateway retry-window enabling is unavailable");
        } catch (RuntimeException unavailable) {
            LOG.warn("Gateway retry-window enabling is unavailable");
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static void mismatch() {
        throw new ApiException(ApiErrorCode.IDENTITY_EVIDENCE_MISMATCH);
    }
}
