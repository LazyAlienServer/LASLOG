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
public final class ProjectProfileController {
    private final ProjectProfileService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ProjectProfileController(
            ProjectProfileService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @PostMapping("/api/v1/projects")
    ResponseEntity<?> create(
            @RequestBody JsonNode body, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        boolean typed = body != null && (body.has("projectType") || body.has("businessStatus"));
        if (typed) body(body, "name", "summary", "confirmed", "projectType", "businessStatus");
        else body(body, "name", "summary", "confirmed");
        return response(
                request,
                service.create(
                        browserSession.actor(request, auth),
                        text(body, "name"),
                        summary(body),
                        typed ? text(body, "projectType") : null,
                        typed ? text(body, "businessStatus") : null,
                        bool(body, "confirmed"),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/projects/{project}")
    ResponseEntity<?> profile(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var value = service.profile(browserSession.actor(request, auth), uuid(project));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(value.revision())).etag())
                .body(ApiResponse.versioned(value));
    }

    @GetMapping("/api/v1/projects/{project}/classification")
    ResponseEntity<?> classification(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.classificationPreview(browserSession.actor(request, auth), uuid(project)));
    }

    @PostMapping("/api/v1/projects/{project}/classification")
    ResponseEntity<?> classify(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(
                body,
                "projectType",
                "businessStatus",
                "impact",
                "acknowledged",
                "managementVersion",
                "ownerSetVersion",
                "confirmed");
        return response(
                request,
                service.classify(
                        browserSession.actor(request, auth),
                        uuid(project),
                        text(body, "projectType"),
                        text(body, "businessStatus"),
                        text(body, "impact"),
                        bool(body, "acknowledged"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/projects/{project}/business-status")
    ResponseEntity<?> businessStatus(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        if (body != null && body.has("note"))
            body(
                    body,
                    "businessStatus",
                    "note",
                    "managementVersion",
                    "ownerSetVersion",
                    "confirmed");
        else body(body, "businessStatus", "managementVersion", "ownerSetVersion", "confirmed");
        return response(
                request,
                service.changeBusinessStatus(
                        browserSession.actor(request, auth),
                        uuid(project),
                        text(body, "businessStatus"),
                        nullableText(body, "note"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/api/v1/projects/{project}/profile")
    ResponseEntity<?> update(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "name", "summary", "managementVersion", "ownerSetVersion", "confirmed");
        return response(
                request,
                service.update(
                        browserSession.actor(request, auth),
                        uuid(project),
                        text(body, "name"),
                        summary(body),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/api/v1/platform/projects/{project}/interventions/profile")
    ResponseEntity<?> intervene(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(
                body,
                "name",
                "summary",
                "managementVersion",
                "ownerSetVersion",
                "confirmed",
                "context",
                "reason");
        return response(
                request,
                service.intervene(
                        browserSession.actor(request, auth),
                        uuid(project),
                        text(body, "name"),
                        summary(body),
                        text(body, "context"),
                        text(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    private static ProjectProfileService.Guard guard(JsonNode body) {
        return new ProjectProfileService.Guard(
                version(body, "managementVersion"),
                version(body, "ownerSetVersion"),
                bool(body, "confirmed"));
    }

    private static void body(JsonNode body, String... fields) {
        if (body == null || !body.isObject() || body.size() != fields.length) invalid();
        for (String field : fields) if (!body.has(field)) invalid();
    }

    private static String text(JsonNode body, String field) {
        var value = body.get(field);
        if (value == null || !value.isString()) invalid();
        return value.stringValue();
    }

    private static String summary(JsonNode body) {
        return nullableText(body, "summary");
    }

    private static String nullableText(JsonNode body, String field) {
        var value = body.get(field);
        return value == null || value.isNull() ? null : text(body, field);
    }

    private static boolean bool(JsonNode body, String field) {
        var value = body.get(field);
        if (value == null || !value.isBoolean()) invalid();
        return value.booleanValue();
    }

    private static long version(JsonNode body, String field) {
        try {
            String value = text(body, field);
            if (!value.matches("0|[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
            return Long.parseLong(value);
        } catch (IllegalArgumentException failure) {
            invalid();
            return 0;
        }
    }

    private static String header(HttpServletRequest request, String name, boolean required) {
        var values = Collections.list(request.getHeaders(name));
        if (values.size() > 1 || (required && values.size() != 1)) invalid();
        return values.isEmpty() ? null : values.getFirst();
    }

    private static void noQuery(HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) invalid();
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
