package org.las.log.gateway;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.execution.GameExecutionResponse;
import org.las.log.gateway.human.PlatformConnectionService;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {
            "laslog.onboarding.enabled",
            "laslog.gateway.enabled",
            "laslog.gateway.execution.enabled"
        },
        havingValue = "true")
public final class PlatformConnectionController {
    private final PlatformConnectionService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public PlatformConnectionController(
            PlatformConnectionService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/platform/gateways/{gateway}/minecraft/connections")
    ResponseEntity<?> list(
            @PathVariable String gateway, HttpServletRequest request, Authentication auth) {
        var q = query(request);
        return response(
                request,
                service.list(
                        browserSession.actor(request, auth), uuid(gateway), q.limit(), q.cursor()));
    }

    @GetMapping("/api/v1/platform/gateways/{gateway}/minecraft/connections/{connection}")
    ResponseEntity<?> detail(
            @PathVariable String gateway,
            @PathVariable String connection,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.detail(
                        browserSession.actor(request, auth), uuid(gateway), uuid(connection)));
    }

    @PostMapping("/api/v1/platform/gateways/{gateway}/minecraft/connections/{connection}/end")
    ResponseEntity<?> end(
            @PathVariable String gateway,
            @PathVariable String connection,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        if (body == null
                || !body.isObject()
                || body.size() != 3
                || !body.has("confirmed")
                || !body.has("expectedRevision")
                || !body.has("reason")
                || !body.get("confirmed").isBoolean()
                || !body.get("expectedRevision").isString()
                || !body.get("reason").isString()) invalid();
        long expected;
        try {
            String raw = body.get("expectedRevision").stringValue();
            if (!raw.matches("0|[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
            expected = Long.parseLong(raw);
        } catch (IllegalArgumentException failure) {
            invalid();
            return null;
        }
        return GameExecutionResponse.of(
                request,
                service.end(
                        browserSession.actor(request, auth),
                        uuid(gateway),
                        uuid(connection),
                        expected,
                        body.get("confirmed").booleanValue(),
                        body.get("reason").stringValue(),
                        key(request),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/me/minecraft/platform-connection-end-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(request, service.byKey(browserSession.actor(request, auth), key(request)));
    }

    @GetMapping("/api/v1/me/minecraft/platform-connection-end-operations/{operation}")
    ResponseEntity<?> status(
            @PathVariable String operation, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request, service.status(browserSession.actor(request, auth), uuid(operation)));
    }

    private record Query(Integer limit, String cursor) {}

    private static Query query(HttpServletRequest request) {
        var values = request.getParameterMap();
        if (values.keySet().stream().anyMatch(k -> !Set.of("limit", "cursor").contains(k))
                || values.values().stream().anyMatch(v -> v.length != 1)) invalid();
        Integer limit = null;
        try {
            String raw = request.getParameter("limit");
            if (raw != null) {
                if (!raw.matches("-?[0-9]{1,10}")) throw new IllegalArgumentException();
                limit = Integer.valueOf(raw);
            }
        } catch (IllegalArgumentException failure) {
            invalid();
        }
        String cursor = request.getParameter("cursor");
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]{1,2048}")) invalid();
        return new Query(limit, cursor);
    }

    private static String key(HttpServletRequest request) {
        var keys = Collections.list(request.getHeaders("Idempotency-Key"));
        if (keys.size() != 1) invalid();
        return keys.getFirst();
    }

    private static UUID uuid(String value) {
        try {
            if (!value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
                throw new IllegalArgumentException();
            return UUID.fromString(value);
        } catch (IllegalArgumentException failure) {
            invalid();
            return null;
        }
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }

    private static void noQuery(HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) invalid();
    }

    @ExceptionHandler(SecurityStateException.class)
    void session(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, BrowserSessionAccess.sessionError(request));
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    void sso(HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    void persistence(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
