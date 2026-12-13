package org.las.log.gateway;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.binding.MinecraftBrowserConfirmation;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(
        name = {"laslog.gateway.binding.enabled", "laslog.onboarding.enabled"},
        havingValue = "true")
public final class MinecraftBrowserController {
    private final MinecraftBrowserConfirmation service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public MinecraftBrowserController(
            MinecraftBrowserConfirmation service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @PostMapping("/api/v1/minecraft/challenges/inspect")
    public ResponseEntity<?> inspect(HttpServletRequest request, Authentication auth) {
        var body = org.las.log.gateway.login.GatewayLoginController.readBody(request);
        shape(body, "token");
        return response(request, service.inspect(browserSession.actor(request, auth), token(body)));
    }

    @PostMapping("/api/v1/minecraft/challenges/confirm")
    public ResponseEntity<?> confirm(HttpServletRequest request, Authentication auth) {
        var body = org.las.log.gateway.login.GatewayLoginController.readBody(request);
        shape(body, "token", "confirmed");
        if (!body.get("confirmed").isBoolean()) invalid();
        return response(
                request,
                service.confirm(
                        browserSession.actor(request, auth),
                        token(body),
                        body.get("confirmed").booleanValue(),
                        RequestIdFilter.requestId(request)));
    }

    private static String token(JsonNode body) {
        if (!body.get("token").isString() || body.get("token").stringValue().length() != 80)
            invalid();
        return body.get("token").stringValue();
    }

    private static void shape(JsonNode body, String... fields) {
        if (body == null
                || !body.isObject()
                || body.size() != fields.length
                || Arrays.stream(fields).anyMatch(field -> !body.has(field))) invalid();
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(ApiException.class)
    public void denied(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication auth,
            ApiException denied)
            throws java.io.IOException {
        if (denied.code() == ApiErrorCode.SSO_ACCESS_DENIED
                || denied.code() == ApiErrorCode.SESSION_EXPIRED) {
            try {
                browserSession.endCurrent(auth, request, response);
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
        errors.write(request, response, denied.code());
    }

    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class)
    public void session(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, BrowserSessionAccess.sessionError(request));
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
}
