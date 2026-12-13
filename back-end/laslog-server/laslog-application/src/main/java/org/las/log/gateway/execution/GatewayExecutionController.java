package org.las.log.gateway.execution;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.las.log.api.*;
import org.las.log.gateway.GatewayAuthentication;
import org.las.log.gateway.login.GatewayLoginController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(prefix = "laslog.gateway.execution", name = "enabled", havingValue = "true")
public final class GatewayExecutionController {
    private final GatewayExecutionService service;

    public GatewayExecutionController(GatewayExecutionService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/gateway/execution-commands")
    public DeferredResult<ResponseEntity<?>> poll(HttpServletRequest request, Authentication auth) {
        var proof = gateway(auth);
        if (!request.getParameterMap().keySet().equals(Set.of("waitMillis", "limit"))) invalid();
        long wait = number(request, "waitMillis"), limit = number(request, "limit");
        if (limit > 100) invalid();
        var stopped = new AtomicBoolean();
        var result = new DeferredResult<ResponseEntity<?>>(22000L);
        result.onCompletion(() -> stopped.set(true));
        service.submit(
                () -> {
                    try {
                        result.setResult(
                                response(request, service.poll(proof, wait, (int) limit, stopped)));
                    } catch (RuntimeException failure) {
                        result.setErrorResult(failure);
                    }
                });
        return result;
    }

    @GetMapping("/api/v1/gateway/execution-commands/{id}")
    public ResponseEntity<?> read(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        return response(request, service.read(gateway(auth), uuid(id)));
    }

    @PostMapping("/api/v1/gateway/execution-commands/{id}/ack")
    public ResponseEntity<?> ack(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        JsonNode body = GatewayLoginController.readBody(request);
        String[] fields = {
            "connectionId",
            "nativeHandle",
            "executionVersion",
            "outcome",
            "activeTargetServerId",
            "activeExecutionVersion",
            "oldTransfersSettled"
        };
        if (body == null
                || !body.isObject()
                || body.size() != fields.length
                || Arrays.stream(fields).anyMatch(field -> !body.has(field))
                || !body.get("oldTransfersSettled").isBoolean()) invalid();
        var ack =
                new GatewayExecutionService.Ack(
                        uuid(text(body, "connectionId")),
                        uuid(text(body, "nativeHandle")),
                        text(body, "executionVersion"),
                        text(body, "outcome"),
                        body.get("activeTargetServerId").isNull()
                                ? null
                                : uuid(text(body, "activeTargetServerId")),
                        body.get("activeExecutionVersion").isNull()
                                ? null
                                : text(body, "activeExecutionVersion"),
                        body.get("oldTransfersSettled").booleanValue());
        return response(request, service.acknowledge(gateway(auth), uuid(id), ack));
    }

    private static org.las.log.gateway.GatewayServiceIdentity.Proof gateway(Authentication auth) {
        if (!(auth instanceof GatewayAuthentication gateway))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return gateway.getPrincipal();
    }

    private static long number(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        if (values == null || values.length != 1 || !values[0].matches("0|[1-9][0-9]{0,8}"))
            invalid();
        return Long.parseLong(values[0]);
    }

    private static String text(JsonNode body, String field) {
        if (!body.get(field).isString()) invalid();
        return body.get(field).stringValue();
    }

    private static UUID uuid(String value) {
        if (value == null
                || !value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
            invalid();
        return UUID.fromString(value);
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
