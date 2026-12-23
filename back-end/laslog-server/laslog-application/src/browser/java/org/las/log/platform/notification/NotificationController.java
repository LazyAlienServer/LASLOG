package org.las.log.platform.notification;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class NotificationController {
    public record ReadBody(boolean confirmed) {}

    private final PlatformNotificationService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public NotificationController(
            PlatformNotificationService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/me/notifications")
    public ResponseEntity<ApiResponse<List<PlatformNotificationService.Notice>>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "false") boolean unread,
            @RequestParam(required = false) PlatformNotificationService.Category category,
            HttpServletRequest request,
            Authentication auth) {
        var inbox =
                service.inbox(browserSession.actor(request, auth), page, limit, unread, category);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("X-Has-More", Boolean.toString(inbox.hasMore()))
                .body(ApiResponse.of(request, inbox.items()));
    }

    @GetMapping("/api/v1/me/notifications/unread-count")
    public ResponseEntity<ApiResponse<String>> unreadCount(
            HttpServletRequest request, Authentication auth) {
        var count = service.unreadCount(browserSession.actor(request, auth));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, Long.toString(count)));
    }

    @PostMapping("/api/v1/me/notifications/read-all")
    public ResponseEntity<Void> readAll(
            @RequestBody ReadBody body, HttpServletRequest request, Authentication auth) {
        if (!body.confirmed() || request.getQueryString() != null)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        service.readAll(browserSession.actor(request, auth));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/api/v1/me/notification-preferences")
    public ResponseEntity<ApiResponse<PlatformNotificationService.Preference>> preferences(
            HttpServletRequest request, Authentication auth) {
        return preferenceResponse(service.preference(browserSession.actor(request, auth)));
    }

    @PutMapping("/api/v1/me/notification-preferences")
    public ResponseEntity<ApiResponse<PlatformNotificationService.Preference>> preference(
            @RequestBody tools.jackson.databind.JsonNode raw,
            @RequestHeader(name = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        if (raw == null
                || !raw.isObject()
                || raw.size() != 2
                || !raw.has("whitelistRemindersEnabled")
                || !raw.get("whitelistRemindersEnabled").isBoolean()
                || !raw.has("confirmed")
                || !raw.get("confirmed").isBoolean())
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return preferenceResponse(
                service.updatePreference(
                        browserSession.actor(request, auth),
                        raw.get("whitelistRemindersEnabled").booleanValue(),
                        raw.get("confirmed").booleanValue(),
                        expected,
                        RequestIdFilter.requestId(request)));
    }

    private static ResponseEntity<ApiResponse<PlatformNotificationService.Preference>>
            preferenceResponse(PlatformNotificationService.Preference value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(value.revision())).etag())
                .body(ApiResponse.versioned(value));
    }

    @GetMapping("/api/v1/admin/notifications/diagnostics")
    public ResponseEntity<ApiResponse<PlatformNotificationService.DeliveryDiagnostics>> diagnostics(
            HttpServletRequest request, Authentication auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.of(
                                request, service.diagnostics(browserSession.actor(request, auth))));
    }

    @GetMapping("/api/v1/admin/notifications/status")
    public ResponseEntity<ApiResponse<PlatformNotificationService.DeliveryStatus>> status(
            HttpServletRequest request, Authentication auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, service.status(browserSession.actor(request, auth))));
    }

    @PostMapping("/api/v1/me/notifications/{id}/read")
    public ResponseEntity<Void> read(
            @PathVariable UUID id,
            @RequestBody ReadBody body,
            HttpServletRequest request,
            Authentication auth) {
        if (!body.confirmed()) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        service.read(browserSession.actor(request, auth), id);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @ExceptionHandler(ApiException.class)
    public void denied(
            HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response,
            Authentication auth,
            ApiException failure)
            throws java.io.IOException {
        if (failure.code() == ApiErrorCode.SSO_ACCESS_DENIED
                || failure.code() == ApiErrorCode.SESSION_EXPIRED) {
            try {
                browserSession.endCurrent(auth, request, response);
            } catch (RuntimeException unavailable) {
                errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return;
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
        errors.write(request, response, failure.code());
    }

    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class)
    public void session(
            HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SESSION_EXPIRED);
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(
            HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
}
