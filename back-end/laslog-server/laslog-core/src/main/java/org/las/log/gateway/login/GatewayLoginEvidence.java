package org.las.log.gateway.login;

import static org.las.log.gateway.login.LoginProtocol.*;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Observation;

/** Validates protocol fields and compares registration with the accepted native result. */
final class GatewayLoginEvidence {
    private static final long MAX_SEQUENCE = 9007199254740991L;
    private static final Set<String> FAILURES =
            Set.of(
                    "CLIENT_PROTOCOL_OR_CRYPTO_REJECTED",
                    "LOCAL_POLICY_DENIED",
                    "SESSION_TRANSPORT_ERROR",
                    "SESSION_RESPONSE_INVALID",
                    "SESSION_JOIN_NOT_CONFIRMED",
                    "SESSION_SERVICE_RATE_LIMITED",
                    "SESSION_SERVICE_UNAVAILABLE");

    private GatewayLoginEvidence() {}

    static void hello(AttemptRequest request) {
        if (request == null
                || request.operationId() == null
                || request.gatewayConnectionId() == null
                || request.hello() == null) invalid();
        Hello hello = request.hello();
        if (hello.exactName() == null
                || !hello.exactName().matches("[A-Za-z0-9_]{1,16}")
                || hello.clientProtocol() < 1
                || hello.effectiveProtocol() < 1) invalid();
        if (hello.uuidSource() == null || !Set.of("CLIENT", "ABSENT").contains(hello.uuidSource()))
            throw new ApiException(ApiErrorCode.UUID_SOURCE_UNSUPPORTED);
        if ((hello.clientProtocol() < 760 && hello.uuidSource().equals("CLIENT"))
                || (hello.clientProtocol() >= 764 && hello.uuidSource().equals("ABSENT")))
            throw new ApiException(ApiErrorCode.UUID_SOURCE_UNSUPPORTED);
        if (hello.uuidSource().equals("CLIENT") != (hello.declaredUuid() != null)) invalid();
    }

    static void identity(Identity identity) {
        if (identity.nativeHandle() == null
                || identity.uuid() == null
                || identity.exactName() == null
                || !identity.exactName().matches("[A-Za-z0-9_]{1,16}")
                || identity.mode() == null
                || !Set.of("PREMIUM", "OFFLINE").contains(identity.mode())
                || identity.sequence() != 1) invalid();
    }

    static void nativeEvent(NativeEndRequest request) {
        if (request.sequence() == null) {
            if (request.kind() != null || request.outcome() != null || request.closeCause() != null)
                invalid();
            return;
        }
        if (request.sequence() < 1
                || request.sequence() > MAX_SEQUENCE
                || request.kind() == null
                || request.outcome() == null) invalid();
        if (request.kind().equals("RESULT")) {
            if (request.sequence() != 1
                    || !FAILURES.contains(request.outcome())
                    || request.closeCause() != null) invalid();
        } else if (request.kind().equals("CLOSED")) {
            if (request.sequence() != (request.outcome().equals("PENDING") ? 1 : 2)
                    || !(FAILURES.contains(request.outcome())
                            || Set.of("PENDING", "SESSION_VERIFIED", "OFFLINE_ESTABLISHED")
                                    .contains(request.outcome()))
                    || request.closeCause() == null) invalid();
            reason(request.closeCause());
        } else invalid();
    }

    static void reason(String reason) {
        if (reason == null || !reason.matches("[A-Z0-9_]{1,64}")) invalid();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    static void verifyOriginal(Observation original, UUID handle, RegistrationRequest request) {
        if (original == null
                || !same(original, request.original())
                || !handle.equals(request.original().nativeHandle())
                || !Objects.equals(original.uuid(), request.effective().uuid())
                || !Objects.equals(original.name(), request.effective().exactName())
                || !Objects.equals(original.mode(), request.effective().mode())) mismatch();
    }

    static boolean same(Observation original, Identity identity) {
        return original.kind().equals("RESULT")
                && original.sequence() == identity.sequence()
                && Objects.equals(original.mode(), identity.mode())
                && Objects.equals(original.uuid(), identity.uuid())
                && Objects.equals(original.name(), identity.exactName());
    }

    private static void mismatch() {
        throw new ApiException(ApiErrorCode.IDENTITY_EVIDENCE_MISMATCH);
    }
}
