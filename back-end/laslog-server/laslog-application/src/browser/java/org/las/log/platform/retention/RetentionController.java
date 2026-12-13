package org.las.log.platform.retention;

import jakarta.servlet.http.*;
import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class RetentionController {
    private final AuditExportService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public RetentionController(
            AuditExportService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/admin/retention/status")
    public ResponseEntity<?> status(HttpServletRequest request, Authentication auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, service.status(browserSession.actor(request, auth))));
    }

    @PostMapping("/api/v1/admin/audit/export")
    public ResponseEntity<byte[]> export(
            @RequestBody JsonNode raw, HttpServletRequest request, Authentication auth) {
        if (raw == null
                || !raw.isObject()
                || raw.size() != 5
                || !raw.has("fromAt")
                || !raw.get("fromAt").isString()
                || !raw.has("untilAt")
                || !raw.get("untilAt").isString()
                || !raw.has("action")
                || !(raw.get("action").isNull() || raw.get("action").isString())
                || !raw.has("reason")
                || !raw.get("reason").isString()
                || !raw.has("confirmed")
                || !raw.get("confirmed").isBoolean())
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        var file =
                service.export(
                        browserSession.actor(request, auth),
                        instant(raw.get("fromAt").stringValue()),
                        instant(raw.get("untilAt").stringValue()),
                        raw.get("action").isNull() ? null : raw.get("action").stringValue(),
                        raw.get("reason").stringValue(),
                        raw.get("confirmed").booleanValue(),
                        RequestIdFilter.requestId(request));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .contentLength(file.bytes().length)
                .header("Content-Disposition", "attachment; filename=\"laslog-audit.csv\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("X-Export-Id", file.id().toString())
                .body(file.bytes());
    }

    private static Instant instant(String text) {
        if (!text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        try {
            return Instant.parse(text);
        } catch (DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    @ExceptionHandler(ApiException.class)
    public void denied(
            HttpServletRequest request,
            HttpServletResponse response,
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
    public void session(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SESSION_EXPIRED);
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
}
