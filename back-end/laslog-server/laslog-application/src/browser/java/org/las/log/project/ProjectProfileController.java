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
    private final ProjectProfileQueries profiles;
    private final ProjectCompletionOperations completions;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ProjectProfileController(
            ProjectProfileService service,
            ProjectProfileQueries profiles,
            ProjectCompletionOperations completions,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.profiles = profiles;
        this.completions = completions;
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
        var value = profiles.profile(browserSession.actor(request, auth), uuid(project));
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
                profiles.classificationPreview(browserSession.actor(request, auth), uuid(project)));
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
        boolean structured = body != null && body.has("completion");
        if (structured || (body != null && body.has("note")))
            body(
                    body,
                    "businessStatus",
                    structured ? "completion" : "note",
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
                        structured ? completionInput(body.get("completion")) : null,
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/projects/{project}/completions")
    ResponseEntity<?> completionHistory(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        queryKeys(request, Set.of("page", "limit"));
        return response(
                request,
                completions.completionHistory(
                        browserSession.actor(request, auth),
                        uuid(project),
                        NumberedPageParameters.parse(
                                request.getParameter("page"), request.getParameter("limit"))));
    }

    @GetMapping("/api/v1/projects/{project}/completions/{completion}")
    ResponseEntity<?> completion(
            @PathVariable String project,
            @PathVariable String completion,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        return response(
                request,
                completions.completion(
                        browserSession.actor(request, auth), uuid(project), uuid(completion)));
    }

    @PostMapping(
            value = "/api/v1/projects/{project}/completions/uploads",
            consumes = "application/octet-stream")
    ResponseEntity<?> stageCompletionImage(
            @PathVariable String project, HttpServletRequest request, Authentication auth)
            throws java.io.IOException {
        queryKeys(
                request,
                Set.of("confirmed", "size", "managementVersion", "ownerSetVersion", "attemptId"));
        if (!"true".equals(request.getParameter("confirmed"))) invalid();
        long size = decimal(request.getParameter("size"));
        String length = header(request, "Content-Length", false);
        if (length != null && decimal(length) != size) invalid();
        var staged =
                completions.stageCompletionImage(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uploadGuard(request),
                        header(request, "If-Match", false),
                        optionalId(request.getParameter("attemptId")),
                        uuid(header(request, "Idempotency-Key", true)),
                        size,
                        request.getInputStream());
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, staged));
    }

    @GetMapping("/api/v1/projects/{project}/completions/uploads/{upload}")
    ResponseEntity<?> completionUpload(
            @PathVariable String project,
            @PathVariable String upload,
            HttpServletRequest request,
            Authentication auth) {
        queryKeys(request, Set.of("managementVersion", "ownerSetVersion", "attemptId"));
        return response(
                request,
                completions.completionUpload(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uploadGuard(request),
                        header(request, "If-Match", false),
                        optionalId(request.getParameter("attemptId")),
                        uuid(upload)));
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

    private static ProjectCompletions.Input completionInput(JsonNode input) {
        if (input == null || !input.isObject()) invalid();
        if (input.has("attemptId")) body(input, "summaryMarkdown", "attemptId");
        else body(input, "summaryMarkdown");
        return new ProjectCompletions.Input(
                nullableText(input, "summaryMarkdown"),
                input.has("attemptId") ? uuid(text(input, "attemptId")) : null);
    }

    private static ProjectProfileService.Guard uploadGuard(HttpServletRequest request) {
        return new ProjectProfileService.Guard(
                decimal(request.getParameter("managementVersion")),
                decimal(request.getParameter("ownerSetVersion")),
                true);
    }

    private static UUID optionalId(String value) {
        return value == null ? null : uuid(value);
    }

    private static void queryKeys(HttpServletRequest request, Set<String> allowed) {
        if (request.getParameterMap().entrySet().stream()
                .anyMatch(
                        field -> !allowed.contains(field.getKey()) || field.getValue().length != 1))
            invalid();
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
        return decimal(text(body, field));
    }

    private static long decimal(String value) {
        try {
            if (value == null || !value.matches("0|[1-9][0-9]{0,18}"))
                throw new IllegalArgumentException();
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
