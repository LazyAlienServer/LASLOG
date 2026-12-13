package org.las.log.platform.governance;

import jakarta.servlet.http.HttpServletRequest;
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
public final class AdministratorController {
    public record ChangeBody(
            Boolean active, String reason, Boolean confirmed, String expectedRevision) {}

    public record AccessBody(
            String action,
            String reason,
            Boolean confirmed,
            String expectedRevision,
            String expectedImpactDigest) {}

    private final PlatformAdministratorService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public AdministratorController(
            PlatformAdministratorService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/admin/administrators")
    public ResponseEntity<ApiResponse<PlatformAdministratorService.Overview>> overview(
            HttpServletRequest request, Authentication auth) {
        return response(request, service.overview(browserSession.actor(request, auth)));
    }

    @GetMapping("/api/v1/admin/administrators/targets/{id}")
    public ResponseEntity<ApiResponse<PlatformAdministratorService.Target>> target(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.target(browserSession.actor(request, auth), id));
    }

    @PostMapping("/api/v1/admin/administrators/{id}/assignment")
    public ResponseEntity<ApiResponse<PlatformAdministratorService.Result>> change(
            @PathVariable UUID id,
            @RequestBody ChangeBody body,
            HttpServletRequest request,
            Authentication auth) {
        if (body.active() == null || body.confirmed() == null)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(
                request,
                service.change(
                        browserSession.actor(request, auth),
                        id,
                        body.active(),
                        body.reason(),
                        body.confirmed(),
                        body.expectedRevision(),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/admin/platform-access/{id}/impact")
    public ResponseEntity<ApiResponse<PlatformAdministratorService.AccessImpact>> impact(
            @PathVariable UUID id,
            @RequestParam String action,
            HttpServletRequest request,
            Authentication auth) {
        return response(
                request, service.accessImpact(browserSession.actor(request, auth), id, action));
    }

    @PostMapping("/api/v1/admin/platform-access/{id}")
    public ResponseEntity<?> access(
            @PathVariable UUID id,
            @RequestBody AccessBody body,
            HttpServletRequest request,
            Authentication auth) {
        if (body.confirmed() == null) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return org.las.log.gateway.execution.GameExecutionResponse.of(
                request,
                service.changeAccessOutcome(
                        browserSession.actor(request, auth),
                        id,
                        body.action(),
                        body.reason(),
                        body.confirmed(),
                        body.expectedRevision(),
                        body.expectedImpactDigest(),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/admin/platform-access/{id}/execution")
    public ResponseEntity<?> execution(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.executionStatus(browserSession.actor(request, auth), id));
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(
            HttpServletRequest request, T value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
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
    public void password(
            HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED);
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(
            HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
}
