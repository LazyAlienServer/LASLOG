package org.las.log.gateway;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.binding.LegacyRouteService;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.gateway.login.enabled", "laslog.onboarding.enabled"},
        havingValue = "true")
public final class LegacyRouteController {
    private final LegacyRouteService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public LegacyRouteController(
            LegacyRouteService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/platform/minecraft/legacy-routes/{name}")
    ResponseEntity<?> detail(
            @PathVariable String name, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(request, service.detail(browserSession.actor(request, auth), name));
    }

    @PostMapping("/api/v1/platform/minecraft/legacy-routes/{name}/commands")
    ResponseEntity<?> change(
            @PathVariable String name,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        if (body == null
                || !body.isObject()
                || body.size() != 7
                || !body.has("action")
                || !body.has("mode")
                || !body.has("expectedRevision")
                || !body.has("confirmed")
                || !body.has("reason")
                || !body.has("impactAcknowledged")
                || !body.has("impact")
                || !body.get("action").isString()
                || !(body.get("mode").isNull() || body.get("mode").isString())
                || !body.get("expectedRevision").isString()
                || !body.get("confirmed").isBoolean()
                || !body.get("reason").isString()
                || !body.get("impactAcknowledged").isBoolean()
                || !body.get("impact").isString()
                || !body.get("impact")
                        .stringValue()
                        .equals("ALL_CASE_VARIANTS_FUTURE_LEGACY_LOGINS")) invalid();
        long expected;
        try {
            String raw = body.get("expectedRevision").stringValue();
            if (!raw.matches("0|[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
            expected = Long.parseLong(raw);
        } catch (IllegalArgumentException failure) {
            invalid();
            return null;
        }
        return response(
                request,
                service.change(
                        browserSession.actor(request, auth),
                        name,
                        body.get("action").stringValue(),
                        body.get("mode").isNull() ? null : body.get("mode").stringValue(),
                        expected,
                        body.get("confirmed").booleanValue(),
                        body.get("impactAcknowledged").booleanValue(),
                        body.get("reason").stringValue(),
                        key(request),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/me/minecraft/legacy-route-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(request, service.byKey(browserSession.actor(request, auth), key(request)));
    }

    @GetMapping("/api/v1/me/minecraft/legacy-route-operations/{id}")
    ResponseEntity<?> operation(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        UUID ref;
        try {
            ref = UUID.fromString(id);
        } catch (IllegalArgumentException failure) {
            invalid();
            return null;
        }
        return response(request, service.operation(browserSession.actor(request, auth), ref));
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
