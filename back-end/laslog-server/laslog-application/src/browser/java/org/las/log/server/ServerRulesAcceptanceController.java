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
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class ServerRulesAcceptanceController {
    private final ServerRulesAcceptanceService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;
    private final String defaultAddress;

    public ServerRulesAcceptanceController(
            ServerRulesAcceptanceService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors,
            org.springframework.core.env.Environment environment) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
        try {
            defaultAddress =
                    ServerPresentation.address(
                            environment.getProperty("laslog.server.default-connection-address"));
        } catch (ApiException invalid) {
            throw new IllegalArgumentException(
                    "laslog.server.default-connection-address must be a host with an optional port",
                    invalid);
        }
    }

    @InitBinder
    public void canonicalReferences(org.springframework.web.bind.WebDataBinder binder) {
        binder.registerCustomEditor(
                UUID.class,
                new java.beans.PropertyEditorSupport() {
                    @Override
                    public void setAsText(String value) {
                        setValue(reference(value));
                    }
                });
    }

    @GetMapping("/api/v1/me/server-access")
    public ResponseEntity<?> access(HttpServletRequest request, Authentication auth) {
        return response(request, service.access(browserSession.actor(request, auth)));
    }

    @GetMapping("/api/v1/servers/available")
    public ResponseEntity<?> available(HttpServletRequest request, Authentication auth) {
        var actor = browserSession.actor(request, auth);
        if (request.getQueryString() == null) return response(request, service.available(actor));
        var terms = request.getParameterValues("q");
        if (request.getParameterMap().size() != 1 || terms == null || terms.length != 1)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(
                request,
                service.search(actor, org.las.log.api.text.SearchTerms.require(terms[0]), 100));
    }

    @GetMapping("/api/v1/servers/{id}/preview")
    public ResponseEntity<?> preview(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        var detail = service.preview(browserSession.actor(request, auth), id);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(detail.revision())).etag())
                .body(detail);
    }

    @GetMapping("/api/v1/servers/{id}/presentation")
    public ResponseEntity<?> presentation(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(
                request,
                service.presentation(browserSession.actor(request, auth), id, defaultAddress));
    }

    @GetMapping("/api/v1/servers/{id}/rule-acceptance")
    public ResponseEntity<?> own(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.own(browserSession.actor(request, auth), id));
    }

    @PostMapping("/api/v1/servers/{id}/rule-acceptance")
    public ResponseEntity<?> accept(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        if (body == null
                || !body.isObject()
                || body.size() != 3
                || !body.has("rulesId")
                || !body.has("rulesVersion")
                || !body.has("confirmed")
                || !body.get("rulesId").isString()
                || !body.get("rulesVersion").isString()
                || !body.get("confirmed").isBoolean())
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(
                request,
                service.accept(
                        browserSession.actor(request, auth),
                        id,
                        reference(body.get("rulesId").stringValue()),
                        body.get("rulesVersion").stringValue(),
                        body.get("confirmed").booleanValue(),
                        expected,
                        RequestIdFilter.requestId(request)));
    }

    private static UUID reference(String value) {
        if (value == null
                || !value.matches(
                        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return UUID.fromString(value);
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(HttpServletRequest request, T data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, data));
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
