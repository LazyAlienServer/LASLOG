package org.las.log.platform.recovery;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.api.ApiException;
import org.las.log.api.ApiResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.platform.recovery.infrastructure.RecoveryMapper;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class RecoveryController {
    public record BindBody(String token, boolean confirmed) {
        @Override
        public String toString() {
            return "HostClaimBody[REDACTED]";
        }
    }

    public record ConfirmBody(boolean confirmed) {}

    public record OperationBody(
            String action, UUID targetPrincipalId, String reason, boolean confirmed) {}

    private final PlatformRecoveryService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public RecoveryController(
            PlatformRecoveryService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @PostMapping("/api/v1/host-claims/bind")
    public ResponseEntity<ApiResponse<PlatformRecoveryService.State>> bind(
            @RequestBody BindBody body, HttpServletRequest request, Authentication auth) {
        confirm(body.confirmed());
        return response(request, service.bind(browserSession.actor(request, auth), body.token()));
    }

    @GetMapping("/api/v1/host-claims/{id}")
    public ResponseEntity<ApiResponse<PlatformRecoveryService.State>> state(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.state(browserSession.actor(request, auth), id));
    }

    @PostMapping("/api/v1/host-claims/{id}/activate")
    public ResponseEntity<ApiResponse<PlatformRecoveryService.State>> activate(
            @PathVariable UUID id,
            @RequestBody ConfirmBody body,
            HttpServletRequest request,
            Authentication auth) {
        confirm(body.confirmed());
        return response(request, service.activate(browserSession.actor(request, auth), id));
    }

    @GetMapping("/api/v1/recovery/{id}/administrators")
    public ResponseEntity<ApiResponse<List<PlatformRecoveryService.AdministratorView>>>
            administrators(@PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.administrators(browserSession.actor(request, auth), id));
    }

    @GetMapping("/api/v1/recovery/{id}/audit")
    public ResponseEntity<ApiResponse<List<RecoveryMapper.Audit>>> audit(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.audit(browserSession.actor(request, auth), id));
    }

    @GetMapping("/api/v1/recovery/{id}/operation")
    public ResponseEntity<ApiResponse<RecoveryMapper.Operation>> pending(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.pending(browserSession.actor(request, auth), id));
    }

    @PostMapping("/api/v1/recovery/{id}/operations")
    public ResponseEntity<ApiResponse<RecoveryMapper.Operation>> prepare(
            @PathVariable UUID id,
            @RequestBody OperationBody body,
            HttpServletRequest request,
            Authentication auth) {
        confirm(body.confirmed());
        return response(
                request,
                service.prepare(
                        browserSession.actor(request, auth),
                        id,
                        body.action(),
                        body.targetPrincipalId(),
                        body.reason()));
    }

    @PostMapping("/api/v1/recovery/operations/{id}/apply")
    public ResponseEntity<ApiResponse<PlatformRecoveryService.State>> apply(
            @PathVariable UUID id,
            @RequestBody ConfirmBody body,
            HttpServletRequest request,
            Authentication auth) {
        confirm(body.confirmed());
        return response(request, service.apply(browserSession.actor(request, auth), id));
    }

    private static void confirm(boolean value) {
        if (!value) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(
            HttpServletRequest request, T value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }

    @ExceptionHandler(ApiException.class)
    public void rejected(
            HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response,
            Authentication auth,
            ApiException denied)
            throws java.io.IOException {
        if (denied.code() == ApiErrorCode.SSO_ACCESS_DENIED
                || denied.code() == ApiErrorCode.SESSION_EXPIRED) {
            try {
                browserSession.endCurrent(auth, request, response);
            } catch (RuntimeException unavailable) {
                errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return;
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
        errors.write(request, response, denied.code());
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
