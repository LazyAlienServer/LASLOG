package org.las.log.gateway.source;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.*;
import org.las.log.gateway.login.GatewayLoginController;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnBean(NetworkSourceService.class)
public final class NetworkSourceController {
    private final NetworkSourceService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public NetworkSourceController(
            NetworkSourceService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @PostMapping("/api/v1/gateway/login-attempts/{attempt}/source")
    ResponseEntity<?> report(@PathVariable String attempt, HttpServletRequest r, Authentication a) {
        queries(r);
        var b = GatewayLoginController.readBody(r);
        fields(b, "nativeHandle", "provenance", "authorityId", "socketPeer", "playerAddress");
        if (!(a instanceof GatewayAuthentication machine))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return response(
                r,
                service.report(
                        machine.getPrincipal(),
                        id(attempt),
                        new NetworkSourceService.Report(
                                id(text(b, "nativeHandle")),
                                text(b, "provenance"),
                                text(b, "authorityId"),
                                text(b, "socketPeer"),
                                text(b, "playerAddress"))));
    }

    @GetMapping("/api/v1/servers/{server}/connections/{connection}/source")
    ResponseEntity<?> scoped(
            @PathVariable String server,
            @PathVariable String connection,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        return response(r, service.server(browserSession.actor(r, a), id(server), id(connection)));
    }

    @PostMapping("/api/v1/platform/minecraft/connections/{connection}/source-investigations")
    ResponseEntity<?> full(
            @PathVariable String connection, HttpServletRequest r, Authentication a) {
        queries(r);
        var b = GatewayLoginController.readBody(r);
        fields(b, "reason", "confirmed");
        if (!b.get("confirmed").isBoolean()) invalid();
        return response(
                r,
                service.investigate(
                        browserSession.actor(r, a),
                        id(connection),
                        text(b, "reason"),
                        b.get("confirmed").booleanValue(),
                        RequestIdFilter.requestId(r)));
    }

    private static void fields(JsonNode b, String... f) {
        if (b == null
                || !b.isObject()
                || b.size() != f.length
                || Arrays.stream(f).anyMatch(x -> !b.has(x))) invalid();
    }

    private static String text(JsonNode b, String f) {
        if (!b.get(f).isString()) invalid();
        return b.get(f).stringValue();
    }

    private static UUID id(String v) {
        try {
            if (v == null
                    || !v.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
                invalid();
            return UUID.fromString(v);
        } catch (IllegalArgumentException x) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void queries(HttpServletRequest r) {
        if (!r.getParameterMap().isEmpty()) invalid();
    }

    private static ResponseEntity<?> response(HttpServletRequest r, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(r, value));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    void persistence(HttpServletRequest r, HttpServletResponse s) throws java.io.IOException {
        errors.write(r, s, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class)
    void session(HttpServletRequest r, HttpServletResponse s) throws java.io.IOException {
        errors.write(r, s, BrowserSessionAccess.sessionError(r));
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    void upstream(HttpServletRequest r, HttpServletResponse s) throws java.io.IOException {
        errors.write(r, s, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
}
