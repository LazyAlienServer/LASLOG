package org.las.log.project;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class ProjectDeletionController {
    private final ProjectDeletionService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ProjectDeletionController(
            ProjectDeletionService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/projects/{project}/deletion")
    ResponseEntity<?> detail(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var value = service.detail(browserSession.actor(request, auth), uuid(project));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(value.managementVersion())).etag())
                .body(ApiResponse.versioned(value));
    }

    @GetMapping("/api/v1/platform/projects/{project}/tombstone")
    ResponseEntity<?> tombstone(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request, service.tombstone(browserSession.actor(request, auth), uuid(project)));
    }

    @GetMapping("/api/v1/projects/{project}/deletion-impact")
    ResponseEntity<?> requestImpact(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.requestImpact(browserSession.actor(request, auth), uuid(project), false));
    }

    @PostMapping("/api/v1/projects/{project}/deletion")
    ResponseEntity<?> initiate(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body);
        return response(
                request,
                service.request(
                        browserSession.actor(request, auth),
                        uuid(project),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @DeleteMapping("/api/v1/projects/{project}/deletion")
    ResponseEntity<?> cancel(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "requestId", "deletionVersion");
        return response(
                request,
                service.cancel(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(string(body, "requestId")),
                        version(body, "deletionVersion"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/platform/projects/{project}/interventions/deletion-impact")
    ResponseEntity<?> interventionRequestImpact(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.requestImpact(browserSession.actor(request, auth), uuid(project), true));
    }

    @PostMapping("/api/v1/platform/projects/{project}/interventions/deletion")
    ResponseEntity<?> requestIntervention(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "context", "reason");
        return response(
                request,
                service.requestIntervention(
                        browserSession.actor(request, auth),
                        uuid(project),
                        string(body, "context"),
                        string(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @DeleteMapping("/api/v1/platform/projects/{project}/interventions/deletion")
    ResponseEntity<?> cancelIntervention(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "requestId", "deletionVersion", "context", "reason");
        return response(
                request,
                service.cancelIntervention(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(string(body, "requestId")),
                        version(body, "deletionVersion"),
                        string(body, "context"),
                        string(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/platform/projects/{project}/deletion/hold")
    ResponseEntity<?> hold(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        return hold(project, body, request, auth, true);
    }

    @DeleteMapping("/api/v1/platform/projects/{project}/deletion/hold")
    ResponseEntity<?> unhold(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        return hold(project, body, request, auth, false);
    }

    private ResponseEntity<?> hold(
            String project,
            JsonNode body,
            HttpServletRequest request,
            Authentication auth,
            boolean held) {
        noQuery(request);
        body(body, "requestId", "deletionVersion", "context", "reason");
        return response(
                request,
                service.hold(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(string(body, "requestId")),
                        version(body, "deletionVersion"),
                        held,
                        string(body, "context"),
                        string(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    private static void body(JsonNode body, String... fields) {
        if (body == null
                || !body.isObject()
                || body.size() != fields.length + 3
                || !body.has("managementVersion")
                || !body.has("ownerSetVersion")
                || !body.has("confirmed")) invalid();
        for (String field : fields) if (!body.has(field)) invalid();
        if (!body.get("confirmed").isBoolean()) invalid();
    }

    private static ProjectDeletionService.Guard guard(JsonNode body) {
        return new ProjectDeletionService.Guard(
                version(body, "managementVersion"),
                version(body, "ownerSetVersion"),
                body.get("confirmed").booleanValue());
    }

    private static String string(JsonNode body, String field) {
        var value = body.get(field);
        if (value == null || !value.isString()) invalid();
        return value.stringValue();
    }

    private static long version(JsonNode body, String field) {
        try {
            String value = string(body, field);
            if (!value.matches("0|[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
            return Long.parseLong(value);
        } catch (IllegalArgumentException failure) {
            invalid();
            return 0;
        }
    }

    private static String header(HttpServletRequest request, String name, boolean required) {
        var values = Collections.list(request.getHeaders(name));
        if (required && values.isEmpty())
            throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        if (values.size() > 1) invalid();
        return values.isEmpty() ? null : values.getFirst();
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

    private static void noQuery(HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) invalid();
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
