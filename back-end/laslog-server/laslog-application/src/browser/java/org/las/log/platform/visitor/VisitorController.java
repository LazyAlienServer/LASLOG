package org.las.log.platform.visitor;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.AdminHistoryRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class VisitorController {
    private final VisitorAssignmentService service;
    private final VisitorHistory history;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public VisitorController(
            VisitorAssignmentService service,
            VisitorHistory history,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.history = history;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/visitor-capabilities")
    public ResponseEntity<ApiResponse<List<VisitorAssignmentService.Capability>>> catalog(
            HttpServletRequest request, Authentication auth) {
        return response(request, service.catalog(browserSession.actor(request, auth)));
    }

    @GetMapping("/api/v1/admin/visitor-assignments")
    public ResponseEntity<ApiResponse<AdminHistoryPage<VisitorHistory.Assignment>>> history(
            @RequestParam(required = false) UUID principalId,
            @RequestParam(required = false) String capability,
            @RequestParam(required = false) String scopeType,
            @RequestParam(required = false) UUID scopeId,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String term,
            @RequestParam(required = false) Instant expiresBefore,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String cursor,
            HttpServletRequest request,
            Authentication auth) {
        AdminHistoryRequest.only(
                request,
                "principalId",
                "capability",
                "scopeType",
                "scopeId",
                "state",
                "term",
                "expiresBefore",
                "limit",
                "cursor");
        return response(
                request,
                history.list(
                        browserSession.actor(request, auth),
                        new VisitorHistory.Filter(
                                principalId,
                                capability,
                                scopeType,
                                scopeId,
                                state,
                                term,
                                expiresBefore),
                        limit,
                        cursor));
    }

    @GetMapping("/api/v1/admin/visitor-assignments/targets/{id}")
    public ResponseEntity<ApiResponse<VisitorAssignmentService.Overview>> target(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.target(browserSession.actor(request, auth), id));
    }

    @GetMapping("/api/v1/me/visitor-assignments")
    public ResponseEntity<ApiResponse<List<VisitorAssignment>>> own(
            HttpServletRequest request, Authentication auth) {
        return response(request, service.own(browserSession.actor(request, auth)));
    }

    @PostMapping("/api/v1/admin/visitor-assignments")
    public ResponseEntity<ApiResponse<VisitorAssignment>> create(
            @RequestBody JsonNode body, HttpServletRequest request, Authentication auth) {
        shape(
                body,
                "principalId",
                "capability",
                "scopeId",
                "expiresAt",
                "reason",
                "confirmed",
                "expectedRevision");
        return response(
                request,
                service.create(
                        browserSession.actor(request, auth),
                        uuid(body, "principalId"),
                        text(body, "capability"),
                        uuid(body, "scopeId"),
                        expiry(body),
                        text(body, "reason"),
                        confirmed(body),
                        text(body, "expectedRevision"),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/api/v1/admin/visitor-assignments/{id}")
    public ResponseEntity<?> expiry(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "expiresAt", "reason", "confirmed", "expectedRevision");
        return org.las.log.gateway.execution.GameExecutionResponse.of(
                request,
                service.changeExpiryOutcome(
                        browserSession.actor(request, auth),
                        id,
                        expiry(body),
                        text(body, "reason"),
                        confirmed(body),
                        text(body, "expectedRevision"),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/admin/visitor-assignments/{id}/revoke-impact")
    public ResponseEntity<ApiResponse<OperationImpact>> revokeImpact(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        AdminHistoryRequest.only(request);
        return response(request, service.revokeImpact(browserSession.actor(request, auth), id));
    }

    @PostMapping("/api/v1/admin/visitor-assignments/{id}/revoke")
    public ResponseEntity<?> revoke(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "reason", "confirmed", "expectedRevision");
        return org.las.log.gateway.execution.GameExecutionResponse.of(
                request,
                service.revokeOutcome(
                        browserSession.actor(request, auth),
                        id,
                        text(body, "reason"),
                        confirmed(body),
                        text(body, "expectedRevision"),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/admin/visitor-assignments/{id}/execution")
    public ResponseEntity<?> execution(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(
                request, service.executionStatus(browserSession.actor(request, auth), id, false));
    }

    @GetMapping("/api/v1/me/visitor-assignments/{id}/execution")
    public ResponseEntity<?> ownExecution(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(
                request, service.executionStatus(browserSession.actor(request, auth), id, true));
    }

    private static void shape(JsonNode body, String... fields) {
        if (body == null
                || !body.isObject()
                || body.size() != fields.length
                || java.util.Arrays.stream(fields).anyMatch(f -> !body.has(f))) invalid();
    }

    private static String text(JsonNode body, String field) {
        if (!body.get(field).isString()) invalid();
        return body.get(field).stringValue();
    }

    private static UUID uuid(JsonNode body, String field) {
        String value = text(body, field);
        if (!value.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            invalid();
        return UUID.fromString(value);
    }

    private static Instant expiry(JsonNode body) {
        var node = body.get("expiresAt");
        if (node.isNull()) return null;
        String value = text(body, "expiresAt");
        if (!value.matches(
                "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))
            invalid();
        try {
            return Instant.parse(value);
        } catch (java.time.DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static boolean confirmed(JsonNode body) {
        if (!body.get("confirmed").isBoolean()) invalid();
        return body.get("confirmed").booleanValue();
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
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
