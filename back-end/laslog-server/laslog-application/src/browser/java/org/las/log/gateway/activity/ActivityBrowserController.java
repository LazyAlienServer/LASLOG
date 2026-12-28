package org.las.log.gateway.activity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(
        name = {
            "laslog.onboarding.enabled",
            "laslog.activity.enabled",
            "laslog.gateway.enabled",
            "laslog.gateway.login.enabled",
            "laslog.gateway.admission.enabled",
            "laslog.gateway.binding.enabled"
        },
        havingValue = "true")
public final class ActivityBrowserController {
    private final ActivityBrowserService activity;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    ActivityBrowserController(
            ActivityBrowserService activity,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.activity = activity;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/minecraft/activity/overview")
    ResponseEntity<?> overview(HttpServletRequest request, Authentication auth) {
        requireParams(request, Set.of("limit"));
        return response(
                request, activity.overview(browserSession.actor(request, auth), limit(request)));
    }

    @GetMapping("/api/v1/minecraft/activity/history")
    ResponseEntity<?> history(HttpServletRequest request, Authentication auth) {
        requireParams(request, Set.of("serverId", "range", "year"));
        return response(
                request,
                activity.history(
                        browserSession.actor(request, auth),
                        server(request),
                        range(request, "24h"),
                        year(request)));
    }

    @GetMapping("/api/v1/minecraft/activity/online")
    ResponseEntity<?> online(HttpServletRequest request, Authentication auth) {
        requireParams(request, Set.of("serverId", "cursor"));
        return response(
                request,
                activity.online(
                        browserSession.actor(request, auth),
                        server(request),
                        request.getParameter("cursor")));
    }

    @GetMapping("/api/v1/minecraft/activity/participation")
    ResponseEntity<?> participation(HttpServletRequest request, Authentication auth) {
        requireParams(request, Set.of("serverId"));
        return response(
                request,
                activity.participation(browserSession.actor(request, auth), server(request)));
    }

    @GetMapping("/api/v1/me/playtime")
    ResponseEntity<?> playtime(HttpServletRequest request, Authentication auth) {
        requireParams(request, Set.of("range", "year"));
        return response(
                request,
                activity.personal(
                        browserSession.actor(request, auth),
                        range(request, "today"),
                        year(request)));
    }

    @GetMapping("/api/v1/minecraft/playtime/leaderboard")
    ResponseEntity<?> leaderboard(HttpServletRequest request, Authentication auth) {
        requireParams(request, Set.of("serverId", "range", "year", "cursor"));
        return response(
                request,
                activity.rank(
                        browserSession.actor(request, auth),
                        server(request),
                        range(request, "today"),
                        year(request),
                        request.getParameter("cursor")));
    }

    private static void requireParams(HttpServletRequest request, Set<String> allowed) {
        var params = request.getParameterMap();
        if (!allowed.containsAll(params.keySet())
                || params.values().stream().anyMatch(values -> values.length != 1)) throw invalid();
    }

    private static String range(HttpServletRequest request, String fallback) {
        String raw = request.getParameter("range");
        return raw == null ? fallback : raw;
    }

    private static UUID server(HttpServletRequest request) {
        String raw = request.getParameter("serverId");
        if (raw == null) return null;
        if (!raw.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            throw invalid();
        return UUID.fromString(raw);
    }

    private static Integer limit(HttpServletRequest request) {
        String raw = request.getParameter("limit");
        if (raw == null) return null;
        if (!raw.matches("[1-9][0-9]?|100")) throw invalid();
        return Integer.valueOf(raw);
    }

    private static Integer year(HttpServletRequest request) {
        String raw = request.getParameter("year");
        if (raw == null) return null;
        if (!raw.matches("[0-9]{4}")) throw invalid();
        return Integer.valueOf(raw);
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, data));
    }

    @ExceptionHandler(SecurityStateException.class)
    void session(HttpServletRequest request, HttpServletResponse response) throws IOException {
        errors.write(request, response, BrowserSessionAccess.sessionError(request));
    }

    @ExceptionHandler(SsoStateUnavailableException.class)
    void sso(HttpServletRequest request, HttpServletResponse response) throws IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(DataAccessException.class)
    void persistence(HttpServletRequest request, HttpServletResponse response) throws IOException {
        errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static ApiException invalid() {
        return new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
