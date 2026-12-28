package org.las.log.gateway;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.human.scoped.ScopedEndService;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.gateway.scoped-end.enabled"},
        havingValue = "true")
public final class ScopedEndController {
    private final ScopedEndService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ScopedEndController(
            ScopedEndService service, BrowserSessionAccess browserSession, ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/servers/{server}/connections/{connection}/end-inspection")
    ResponseEntity<?> inspect(
            @PathVariable String server,
            @PathVariable String connection,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.inspect(browserSession.actor(request, auth), id(server), id(connection)));
    }

    @PostMapping("/api/v1/servers/{server}/connections/{connection}/end")
    ResponseEntity<?> end(
            @PathVariable String server,
            @PathVariable String connection,
            @RequestBody JsonNode b,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        shape(b, "expectedRevision", "inspectionRef", "confirmed", "reason");
        if (!b.get("confirmed").isBoolean()) invalid();
        long version;
        try {
            String raw = text(b, "expectedRevision");
            if (!raw.matches("0|[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
            version = Long.parseLong(raw);
        } catch (IllegalArgumentException e) {
            invalid();
            return null;
        }
        return response(
                request,
                service.end(
                        browserSession.actor(request, auth),
                        id(server),
                        id(connection),
                        version,
                        text(b, "inspectionRef"),
                        b.get("confirmed").booleanValue(),
                        text(b, "reason"),
                        key(request),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/servers/{server}/connection-end-operations/by-key")
    ResponseEntity<?> byKey(
            @PathVariable String server, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.byKey(browserSession.actor(request, auth), id(server), key(request)));
    }

    @GetMapping("/api/v1/servers/{server}/connection-end-operations/{operation}")
    ResponseEntity<?> operation(
            @PathVariable String server,
            @PathVariable String operation,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.status(browserSession.actor(request, auth), id(server), id(operation)));
    }

    static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }

    static void shape(JsonNode b, String... fields) {
        if (b == null
                || !b.isObject()
                || b.size() != fields.length
                || Arrays.stream(fields).anyMatch(f -> !b.has(f))) invalid();
    }

    static String text(JsonNode b, String f) {
        if (!b.get(f).isString()) invalid();
        return b.get(f).stringValue();
    }

    static UUID id(String s) {
        try {
            if (s == null
                    || !s.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))
                throw new IllegalArgumentException();
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            invalid();
            return null;
        }
    }

    static void noQuery(HttpServletRequest r) {
        if (!r.getParameterMap().isEmpty()) invalid();
    }

    static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static String key(HttpServletRequest r) {
        var keys = Collections.list(r.getHeaders("Idempotency-Key"));
        if (keys.size() != 1) invalid();
        return keys.getFirst();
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
    void db(HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
