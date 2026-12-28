package org.las.log.gateway.login;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.gateway.GatewayServiceIdentity.Proof;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Connection;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper.Receipt;

/** Persisted login request keys and replay rules used by both login and termination. */
final class GatewayLoginRequests {
    private GatewayLoginRequests() {}

    static Connection ownedConnection(GatewayLoginMapper mapper, Proof proof, UUID id) {
        var row = mapper.connection(id);
        if (row == null || !row.gateway().equals(proof.gatewayId()))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return row;
    }

    static void lockOperation(GatewayLoginMapper mapper, Proof proof, String operation, UUID id) {
        if (!mapper.lockKey("gateway-login:" + proof.gatewayId() + ":" + operation + ":" + id))
            unavailable();
    }

    static void lockName(GatewayLoginMapper mapper, String name) {
        if (!mapper.lockKey("minecraft-route:" + name)) unavailable();
    }

    static Receipt checkedReceipt(Receipt row, String fingerprint, UUID handle, Instant time) {
        if (row != null
                && (!time.isBefore(row.expiresAt())
                        || !Objects.equals(row.fingerprint(), fingerprint)
                        || !row.handle().equals(handle)))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        return row;
    }

    static void saveReceipt(
            GatewayLoginMapper mapper,
            Proof proof,
            String operation,
            UUID id,
            UUID handle,
            UUID resource,
            Long sequence,
            String fingerprint,
            Instant time) {
        require(
                mapper.receiptInsert(
                        BusinessIds.at(time),
                        proof.gatewayId(),
                        operation,
                        id,
                        handle,
                        resource,
                        sequence,
                        fingerprint,
                        time,
                        time.plusSeconds(86400)));
    }

    static String hash(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static void require(int rows) {
        if (rows != 1) unavailable();
    }

    static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
