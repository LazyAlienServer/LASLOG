package org.las.log.server;

import jakarta.servlet.http.*;
import java.time.Instant;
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
public final class WhitelistReviewController {
    private final WhitelistReviewService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public WhitelistReviewController(
            WhitelistReviewService service,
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
                        if (!value.matches(
                                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
                            throw new IllegalArgumentException("Invalid reference");
                        setValue(UUID.fromString(value));
                    }
                });
    }

    @GetMapping("/api/v1/servers/{server}/applications/review-queue")
    public ResponseEntity<?> queue(
            @PathVariable UUID server, HttpServletRequest request, Authentication auth) {
        return response(request, service.queue(browserSession.actor(request, auth), server));
    }

    @GetMapping("/api/v1/servers/{server}/applications/{application}/review-preview")
    public ResponseEntity<?> preview(
            @PathVariable UUID server,
            @PathVariable UUID application,
            HttpServletRequest request,
            Authentication auth) {
        var body = service.preview(browserSession.actor(request, auth), server, application);
        if (body.application().renewal() != null) return response(request, body);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(
                        TextRepresentation.etag(
                                body.application().revision(),
                                body.application().expiredTextFields(),
                                TextRepresentation.APPLICATION))
                .body(body);
    }

    @PostMapping("/api/v1/servers/{server}/applications/{application}/review")
    public ResponseEntity<?> review(
            @PathVariable UUID server,
            @PathVariable UUID application,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        if (body == null
                || !body.isObject()
                || body.size() != (body.has("expectedEntitlementRevision") ? 5 : 4)
                || !body.has("decision")
                || !body.has("note")
                || !body.has("expiresAt")
                || !body.has("confirmed")
                || !body.get("decision").isString()
                || !(body.get("note").isNull() || body.get("note").isString())
                || !body.get("confirmed").isBoolean()
                || (body.has("expectedEntitlementRevision")
                        && !body.get("expectedEntitlementRevision").isString())) invalid();
        return response(
                request,
                service.decide(
                        browserSession.actor(request, auth),
                        server,
                        application,
                        body.get("decision").stringValue(),
                        body.get("note").isNull() ? null : body.get("note").stringValue(),
                        expiry(body.get("expiresAt")),
                        body.get("confirmed").booleanValue(),
                        expected,
                        body.has("expectedEntitlementRevision")
                                ? body.get("expectedEntitlementRevision").stringValue()
                                : null,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/me")
    public ResponseEntity<?> own(
            @PathVariable UUID server, HttpServletRequest request, Authentication auth) {
        return response(
                request, service.ownEntitlements(browserSession.actor(request, auth), server));
    }

    private static Instant expiry(JsonNode value) {
        if (value.isNull()) return null;
        if (!value.isString()
                || !value.stringValue()
                        .matches(
                                "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))
            invalid();
        try {
            return Instant.parse(value.stringValue());
        } catch (java.time.DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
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
