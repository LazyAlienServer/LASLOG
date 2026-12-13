package org.las.log.gateway;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.binding.PremiumIdentityReleaseService;
import org.las.log.gateway.execution.GameExecutionResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class PremiumIdentityReleaseController {
    private final PremiumIdentityReleaseService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public PremiumIdentityReleaseController(
            PremiumIdentityReleaseService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/me/minecraft/premium-identities/{identity}")
    ResponseEntity<?> detail(
            @PathVariable String identity, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request, service.detail(browserSession.actor(request, auth), uuid(identity)));
    }

    @PostMapping("/api/v1/me/minecraft/premium-identities/{link}/release")
    ResponseEntity<?> release(
            @PathVariable String link,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        if (body == null
                || !body.isObject()
                || body.size() != 2
                || !body.has("confirmed")
                || !body.has("expectedRevision")
                || !body.get("confirmed").isBoolean()
                || !body.get("expectedRevision").isString()) invalid();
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
                service.release(
                        browserSession.actor(request, auth),
                        uuid(link),
                        expected,
                        body.get("confirmed").booleanValue(),
                        key(request),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/me/minecraft/premium-unlink-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(request, service.byKey(browserSession.actor(request, auth), key(request)));
    }

    @GetMapping("/api/v1/me/minecraft/premium-unlink-operations/{operation}")
    ResponseEntity<?> status(
            @PathVariable String operation, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request, service.status(browserSession.actor(request, auth), uuid(operation)));
    }

    private static String key(HttpServletRequest request) {
        var keys = Collections.list(request.getHeaders("Idempotency-Key"));
        if (keys.size() != 1) invalid();
        return keys.getFirst();
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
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
