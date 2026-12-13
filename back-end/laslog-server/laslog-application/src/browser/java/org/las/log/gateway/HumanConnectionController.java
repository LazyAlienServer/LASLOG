package org.las.log.gateway;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.gateway.human.HumanConnectionService;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class HumanConnectionController {
    private final HumanConnectionService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public HumanConnectionController(
            HumanConnectionService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/me/minecraft/connections")
    ResponseEntity<?> own(HttpServletRequest request, Authentication auth) {
        var q = query(request, true);
        return response(
                request,
                service.list(browserSession.actor(request, auth), null, q.limit(), q.cursor()));
    }

    @GetMapping("/api/v1/me/minecraft/connections/{connection}")
    ResponseEntity<?> ownDetail(
            @PathVariable String connection, HttpServletRequest request, Authentication auth) {
        query(request, false);
        return response(
                request,
                service.detail(browserSession.actor(request, auth), null, uuid(connection)));
    }

    @GetMapping("/api/v1/servers/{server}/connections")
    ResponseEntity<?> scoped(
            @PathVariable String server, HttpServletRequest request, Authentication auth) {
        var q = query(request, true);
        return response(
                request,
                service.list(
                        browserSession.actor(request, auth), uuid(server), q.limit(), q.cursor()));
    }

    @GetMapping("/api/v1/servers/{server}/connections/{connection}")
    ResponseEntity<?> scopedDetail(
            @PathVariable String server,
            @PathVariable String connection,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        return response(
                request,
                service.detail(
                        browserSession.actor(request, auth), uuid(server), uuid(connection)));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/targets")
    ResponseEntity<?> picker(
            @PathVariable String server, HttpServletRequest request, Authentication auth) {
        var q = query(request, true, true);
        return response(
                request,
                service.principals(
                        browserSession.actor(request, auth),
                        uuid(server),
                        q.limit(),
                        q.cursor(),
                        request.getParameter("q")));
    }

    private record Query(Integer limit, String cursor) {}

    private static Query query(HttpServletRequest request, boolean paged) {
        return query(request, paged, false);
    }

    private static Query query(HttpServletRequest request, boolean paged, boolean candidate) {
        var values = request.getParameterMap();
        if ((!paged && !values.isEmpty())
                || values.keySet().stream()
                        .anyMatch(
                                key ->
                                        !(candidate
                                                        ? Set.of("limit", "cursor", "q")
                                                        : Set.of("limit", "cursor"))
                                                .contains(key))
                || values.values().stream().anyMatch(value -> value.length != 1)) invalid();
        Integer limit = null;
        String cursor = request.getParameter("cursor");
        try {
            String raw = request.getParameter("limit");
            if (raw != null) {
                if (!raw.matches("-?[0-9]{1,10}")) throw new IllegalArgumentException();
                limit = Integer.valueOf(raw);
            }
        } catch (IllegalArgumentException failure) {
            invalid();
        }
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]{1,2048}")) invalid();
        return new Query(limit, cursor);
    }

    private static UUID uuid(String value) {
        try {
            if (!value.matches(
                    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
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
