package org.las.log.gateway.binding;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(prefix = "laslog.gateway.binding", name = "enabled", havingValue = "true")
public final class MinecraftChallengeController {
    private final MinecraftBindingService service;

    public MinecraftChallengeController(MinecraftBindingService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/gateway/connections/{id}/challenges")
    public ResponseEntity<?> issue(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        JsonNode body = org.las.log.gateway.GatewayJson.read(request);
        if (!(auth instanceof GatewayAuthentication gateway))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        if (body == null
                || !body.isObject()
                || body.size() != 2
                || !body.has("operationId")
                || !body.has("replaceChallengeId")) invalid();
        UUID operation = uuid(body.get("operationId"));
        if (!operation.toString().equals(request.getHeader("Idempotency-Key"))
                || Collections.list(request.getHeaders("Idempotency-Key")).size() != 1) invalid();
        var command =
                new BindingProtocol.IssueRequest(
                        operation,
                        body.get("replaceChallengeId").isNull()
                                ? null
                                : uuid(body.get("replaceChallengeId")));
        return ResponseEntity.status(201)
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.of(
                                request, service.issue(gateway.getPrincipal(), uuid(id), command)));
    }

    private static UUID uuid(JsonNode node) {
        if (!node.isString()) invalid();
        return uuid(node.stringValue());
    }

    private static UUID uuid(String value) {
        if (value == null
                || !value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
            invalid();
        return UUID.fromString(value);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
