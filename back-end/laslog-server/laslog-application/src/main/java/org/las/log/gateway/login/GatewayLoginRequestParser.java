package org.las.log.gateway.login;

import static org.las.log.gateway.login.LoginProtocol.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import tools.jackson.databind.JsonNode;

/** Parses gateway login request bodies and validates their JSON protocol shape. */
final class GatewayLoginRequestParser {
    private GatewayLoginRequestParser() {}

    static AttemptRequest attempt(HttpServletRequest request) {
        var body = body(request, "operationId", "gatewayConnectionId", "hello");
        var hello = body.get("hello");
        shape(
                hello,
                "exactName",
                "clientProtocol",
                "effectiveProtocol",
                "uuidSource",
                "declaredUuid");
        return new AttemptRequest(
                operation(body, request),
                uuid(body, "gatewayConnectionId"),
                new Hello(
                        text(hello, "exactName"),
                        integer(hello, "clientProtocol"),
                        integer(hello, "effectiveProtocol"),
                        text(hello, "uuidSource"),
                        nullableUuid(hello, "declaredUuid")));
    }

    static OutcomeRequest outcome(JsonNode body, HttpServletRequest request) {
        UUID operationId = operation(body, request);
        Identity identity = identity(body.get("identity"));
        return new OutcomeRequest(operationId, identity);
    }

    static RegistrationRequest registration(HttpServletRequest request) {
        var body = body(request, "operationId", "attemptId", "original", "effective");
        var effective = body.get("effective");
        shape(effective, "uuid", "exactName", "mode");
        UUID operationId = operation(body, request);
        UUID attemptId = uuid(body, "attemptId");
        Identity original = identity(body.get("original"));
        UUID effectiveUuid = uuid(effective, "uuid");
        String effectiveName = text(effective, "exactName");
        String effectiveMode = text(effective, "mode");
        return new RegistrationRequest(
                operationId,
                attemptId,
                original,
                new Effective(effectiveUuid, effectiveName, effectiveMode));
    }

    static EndRequest end(JsonNode body, HttpServletRequest request) {
        UUID operationId = operation(body, request);
        UUID nativeHandle = uuid(body, "nativeHandle");
        String reason = text(body, "reason");
        return new EndRequest(operationId, nativeHandle, reason);
    }

    static Long nativeSequence(JsonNode body) {
        return body.get("sequence").isNull() ? null : sequence(body, "sequence");
    }

    static NativeEndRequest nativeEnd(JsonNode body, HttpServletRequest request, Long sequence) {
        UUID operationId = operation(body, request);
        String reason = text(body, "reason");
        String kind = nullableText(body, "kind");
        String outcome = nullableText(body, "outcome");
        String closeCause = nullableText(body, "closeCause");
        return new NativeEndRequest(operationId, reason, sequence, kind, outcome, closeCause);
    }

    static JsonNode body(HttpServletRequest request, String... fields) {
        var body = org.las.log.gateway.GatewayJson.read(request);
        shape(body, fields);
        return body;
    }

    private static void shape(JsonNode body, String... fields) {
        if (body == null || !body.isObject() || body.size() != fields.length) invalid();
        for (String field : fields) if (!body.has(field)) invalid();
    }

    private static String text(JsonNode body, String field) {
        if (!body.get(field).isString()) invalid();
        return body.get(field).stringValue();
    }

    private static String nullableText(JsonNode body, String field) {
        return body.get(field).isNull() ? null : text(body, field);
    }

    private static UUID nullableUuid(JsonNode body, String field) {
        return body.get(field).isNull() ? null : uuid(body, field);
    }

    private static UUID uuid(JsonNode body, String field) {
        return uuid(text(body, field));
    }

    static UUID uuid(String value) {
        if (value == null
                || !value.matches(
                        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            invalid();
        return UUID.fromString(value);
    }

    private static long sequence(JsonNode body, String field) {
        var value = body.get(field);
        if (!value.isIntegralNumber()
                || !value.canConvertToLong()
                || value.longValue() < 1
                || value.longValue() > 9007199254740991L) invalid();
        return value.longValue();
    }

    private static int integer(JsonNode body, String field) {
        long value = sequence(body, field);
        if (value > Integer.MAX_VALUE) invalid();
        return (int) value;
    }

    private static Identity identity(JsonNode body) {
        shape(body, "nativeHandle", "sequence", "mode", "uuid", "exactName");
        UUID nativeHandle = uuid(body, "nativeHandle");
        long sequence = sequence(body, "sequence");
        String mode = text(body, "mode");
        UUID uuid = uuid(body, "uuid");
        String exactName = text(body, "exactName");
        return new Identity(nativeHandle, sequence, mode, uuid, exactName);
    }

    private static UUID operation(JsonNode body, HttpServletRequest request) {
        UUID operation = uuid(body, "operationId");
        var headers = request.getHeaders("Idempotency-Key");
        if (!headers.hasMoreElements()
                || !operation.toString().equals(headers.nextElement())
                || headers.hasMoreElements()) invalid();
        return operation;
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
