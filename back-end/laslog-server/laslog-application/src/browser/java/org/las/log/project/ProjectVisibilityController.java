package org.las.log.project;

import jakarta.servlet.http.*;
import java.time.*;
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
public final class ProjectVisibilityController {
    private final ProjectVisibilityService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ProjectVisibilityController(
            ProjectVisibilityService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/projects/{project}/visibility")
    ResponseEntity<?> visibility(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var v = service.visibility(browserSession.actor(request, auth), uuid(project));
        return stable(v, v.managementVersion());
    }

    @GetMapping("/api/v1/projects/{project}/visitor-admission")
    ResponseEntity<?> admission(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var v = service.admission(browserSession.actor(request, auth), uuid(project));
        return stable(v, v.managementVersion());
    }

    @GetMapping("/api/v1/platform/projects/{project}/suspension")
    ResponseEntity<?> suspension(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var v = service.suspension(browserSession.actor(request, auth), uuid(project));
        return stable(v, v.managementVersion());
    }

    @GetMapping("/api/v1/me/project-creation")
    ResponseEntity<?> creation(HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(request, service.creation(browserSession.actor(request, auth)));
    }

    @GetMapping("/api/v1/platform/principals/{principal}/project-creation-restriction")
    ResponseEntity<?> restriction(
            @PathVariable String principal, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var v = service.restriction(browserSession.actor(request, auth), uuid(principal));
        return stable(v, v.revision());
    }

    @PutMapping("/api/v1/projects/{project}/visibility")
    ResponseEntity<?> visibility(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(
                body,
                "managementVersion",
                "ownerSetVersion",
                "confirmed",
                "visibility",
                "impactConfirmed");
        return response(
                request,
                service.visibility(
                        browserSession.actor(request, auth),
                        uuid(project),
                        text(body, "visibility"),
                        bool(body, "impactConfirmed"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/api/v1/projects/{project}/visitor-admission")
    ResponseEntity<?> admission(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(
                body,
                "managementVersion",
                "ownerSetVersion",
                "confirmed",
                "enabled",
                "impactConfirmed");
        return response(
                request,
                service.admission(
                        browserSession.actor(request, auth),
                        uuid(project),
                        bool(body, "enabled"),
                        bool(body, "impactConfirmed"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/projects/{project}/archive-impact")
    ResponseEntity<?> archiveImpact(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.archiveImpact(browserSession.actor(request, auth), uuid(project), false));
    }

    @PostMapping("/api/v1/projects/{project}/archive")
    ResponseEntity<?> archive(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "managementVersion", "ownerSetVersion", "confirmed");
        return response(
                request,
                service.archive(
                        browserSession.actor(request, auth),
                        uuid(project),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/projects/{project}/restore")
    ResponseEntity<?> restore(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "managementVersion", "ownerSetVersion", "confirmed");
        return response(
                request,
                service.restore(
                        browserSession.actor(request, auth),
                        uuid(project),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/api/v1/platform/projects/{project}/suspension")
    ResponseEntity<?> suspension(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(
                body,
                "managementVersion",
                "ownerSetVersion",
                "confirmed",
                "imposed",
                "until",
                "context",
                "reason");
        return response(
                request,
                service.suspension(
                        browserSession.actor(request, auth),
                        uuid(project),
                        bool(body, "imposed"),
                        instant(body, "until"),
                        text(body, "context"),
                        text(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/api/v1/platform/principals/{principal}/project-creation-restriction")
    ResponseEntity<?> restriction(
            @PathVariable String principal,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "revision", "confirmed", "imposed", "until", "reason");
        return response(
                request,
                service.restriction(
                        browserSession.actor(request, auth),
                        uuid(principal),
                        bool(body, "imposed"),
                        instant(body, "until"),
                        text(body, "reason"),
                        Long.toString(version(body, "revision")),
                        header(request, "If-Match", false),
                        bool(body, "confirmed"),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/platform/projects/{project}/interventions/visibility")
    ResponseEntity<?> interveneVisibility(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(
                body,
                "managementVersion",
                "ownerSetVersion",
                "confirmed",
                "visibility",
                "impactConfirmed",
                "context",
                "reason");
        return response(
                request,
                service.interveneVisibility(
                        browserSession.actor(request, auth),
                        uuid(project),
                        text(body, "visibility"),
                        bool(body, "impactConfirmed"),
                        text(body, "context"),
                        text(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/platform/projects/{project}/interventions/visitor-admission")
    ResponseEntity<?> interveneAdmission(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(
                body,
                "managementVersion",
                "ownerSetVersion",
                "confirmed",
                "enabled",
                "impactConfirmed",
                "context",
                "reason");
        return response(
                request,
                service.interveneAdmission(
                        browserSession.actor(request, auth),
                        uuid(project),
                        bool(body, "enabled"),
                        bool(body, "impactConfirmed"),
                        text(body, "context"),
                        text(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/platform/projects/{project}/interventions/archive-impact")
    ResponseEntity<?> interventionArchiveImpact(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return response(
                request,
                service.archiveImpact(browserSession.actor(request, auth), uuid(project), true));
    }

    @PostMapping("/api/v1/platform/projects/{project}/interventions/archive")
    ResponseEntity<?> interveneArchive(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "managementVersion", "ownerSetVersion", "confirmed", "context", "reason");
        return response(
                request,
                service.interveneArchive(
                        browserSession.actor(request, auth),
                        uuid(project),
                        text(body, "context"),
                        text(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/platform/projects/{project}/interventions/restore")
    ResponseEntity<?> interveneRestore(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "managementVersion", "ownerSetVersion", "confirmed", "context", "reason");
        return response(
                request,
                service.interveneRestore(
                        browserSession.actor(request, auth),
                        uuid(project),
                        text(body, "context"),
                        text(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    private static ProjectVisibilityService.Guard guard(JsonNode b) {
        return new ProjectVisibilityService.Guard(
                version(b, "managementVersion"),
                version(b, "ownerSetVersion"),
                bool(b, "confirmed"));
    }

    private static void body(JsonNode b, String... fields) {
        if (b == null || !b.isObject() || b.size() != fields.length) invalid();
        for (String field : fields) if (!b.has(field)) invalid();
    }

    private static String text(JsonNode b, String field) {
        var v = b.get(field);
        if (v == null || !v.isString()) invalid();
        return v.stringValue();
    }

    private static boolean bool(JsonNode b, String field) {
        var v = b.get(field);
        if (v == null || !v.isBoolean()) invalid();
        return v.booleanValue();
    }

    private static long version(JsonNode b, String field) {
        try {
            String v = text(b, field);
            if (!v.matches("0|[1-9][0-9]{0,18}")) throw new IllegalArgumentException();
            return Long.parseLong(v);
        } catch (IllegalArgumentException failure) {
            invalid();
            return 0;
        }
    }

    private static Instant instant(JsonNode b, String field) {
        var v = b.get(field);
        if (v == null) invalid();
        if (v.isNull()) return null;
        try {
            String value = text(b, field);
            if (!value.endsWith("Z")) throw new DateTimeException("UTC required");
            return Instant.parse(value);
        } catch (DateTimeException failure) {
            invalid();
            return null;
        }
    }

    private static String header(HttpServletRequest r, String name, boolean required) {
        var v = Collections.list(r.getHeaders(name));
        if (v.size() > 1 || (required && v.size() != 1)) invalid();
        return v.isEmpty() ? null : v.getFirst();
    }

    private static void noQuery(HttpServletRequest r) {
        if (!r.getParameterMap().isEmpty()) invalid();
    }

    private static UUID uuid(String v) {
        try {
            if (!v.matches(
                    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
                throw new IllegalArgumentException();
            return UUID.fromString(v);
        } catch (IllegalArgumentException failure) {
            invalid();
            return null;
        }
    }

    private static ResponseEntity<?> stable(Object value, String version) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(version)).etag())
                .body(ApiResponse.versioned(value));
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }

    @ExceptionHandler(SecurityStateException.class)
    void session(HttpServletRequest r, HttpServletResponse s) throws java.io.IOException {
        errors.write(r, s, BrowserSessionAccess.sessionError(r));
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    void sso(HttpServletRequest r, HttpServletResponse s) throws java.io.IOException {
        errors.write(r, s, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    void persistence(HttpServletRequest r, HttpServletResponse s) throws java.io.IOException {
        errors.write(r, s, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
