package org.las.log.server;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.server-deletion",
        name = "enabled",
        havingValue = "true")
public final class ServerDeletionController {
    private final ServerDeletionService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ServerDeletionController(
            ServerDeletionService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @InitBinder
    public void canonicalReferences(org.springframework.web.bind.WebDataBinder binder) {
        binder.registerCustomEditor(
                UUID.class,
                new java.beans.PropertyEditorSupport() {
                    @Override
                    public void setAsText(String value) {
                        setValue(uuid(value));
                    }
                });
    }

    @GetMapping("/api/v1/servers/{server}/deletion")
    public ResponseEntity<?> view(
            @PathVariable UUID server, HttpServletRequest request, Authentication auth) {
        return response(request, service.view(browserSession.actor(request, auth), server));
    }

    @GetMapping("/api/v1/servers/{server}/deletion-impact")
    public ResponseEntity<?> requestImpact(
            @PathVariable UUID server, HttpServletRequest request, Authentication auth) {
        if (!request.getParameterMap().isEmpty())
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(
                request, service.requestImpact(browserSession.actor(request, auth), server));
    }

    @GetMapping("/api/v1/servers/{server}/deletion-history")
    public ResponseEntity<?> history(
            @PathVariable UUID server, HttpServletRequest request, Authentication auth) {
        return response(request, service.history(browserSession.actor(request, auth), server));
    }

    @PostMapping("/api/v1/servers/{server}/deletion")
    public ResponseEntity<?> change(
            @PathVariable UUID server,
            @RequestBody JsonNode raw,
            @RequestHeader(name = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        if (raw == null
                || !raw.isObject()
                || raw.size() != 6
                || !raw.has("action")
                || !raw.get("action").isString()
                || !raw.has("requestId")
                || !(raw.get("requestId").isNull() || raw.get("requestId").isString())
                || !raw.has("expectedRequestRevision")
                || !raw.get("expectedRequestRevision").isString()
                || !raw.has("reason")
                || !raw.get("reason").isString()
                || !raw.has("confirmed")
                || !raw.get("confirmed").isBoolean()
                || !raw.has("serverId")
                || !raw.get("serverId").isString()
                || !uuid(raw.get("serverId").stringValue()).equals(server))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        UUID reference =
                raw.get("requestId").isNull() ? null : uuid(raw.get("requestId").stringValue());
        return response(
                request,
                service.change(
                        browserSession.actor(request, auth),
                        server,
                        raw.get("action").stringValue(),
                        reference,
                        raw.get("expectedRequestRevision").stringValue(),
                        raw.get("reason").stringValue(),
                        raw.get("confirmed").booleanValue(),
                        expected,
                        RequestIdFilter.requestId(request)));
    }

    private static UUID uuid(String text) {
        if (!text.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return UUID.fromString(text);
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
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
