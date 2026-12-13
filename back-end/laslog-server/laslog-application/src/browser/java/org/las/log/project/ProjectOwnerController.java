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
public final class ProjectOwnerController {
    private final ProjectOwnerService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ProjectOwnerController(
            ProjectOwnerService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/projects/{project}/owners")
    ResponseEntity<?> owners(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        var q = query(request);
        return response(
                request,
                service.owners(
                        browserSession.actor(request, auth), uuid(project), q.limit(), q.cursor()));
    }

    @GetMapping("/api/v1/projects/{project}/owner-proposals")
    ResponseEntity<?> proposals(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        var q = query(request);
        return response(
                request,
                service.proposals(
                        browserSession.actor(request, auth), uuid(project), q.limit(), q.cursor()));
    }

    @GetMapping("/api/v1/projects/{project}/owner-proposals/{proposal}")
    ResponseEntity<?> detail(
            @PathVariable String project,
            @PathVariable String proposal,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        var value =
                service.detail(browserSession.actor(request, auth), uuid(project), uuid(proposal));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(value.proposal().revision())).etag())
                .body(ApiResponse.versioned(value));
    }

    @PostMapping("/api/v1/projects/{project}/owner-proposals")
    ResponseEntity<?> propose(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "candidatePrincipalId");
        return response(
                request,
                service.propose(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(string(body, "candidatePrincipalId")),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/projects/{project}/owner-proposals/{proposal}/response")
    ResponseEntity<?> respond(
            @PathVariable String project,
            @PathVariable String proposal,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "response", "proposalVersion");
        return response(
                request,
                service.respond(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(proposal),
                        string(body, "response"),
                        version(body, "proposalVersion"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @DeleteMapping("/api/v1/projects/{project}/owner-proposals/{proposal}")
    ResponseEntity<?> cancel(
            @PathVariable String project,
            @PathVariable String proposal,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "proposalVersion");
        return response(
                request,
                service.cancel(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(proposal),
                        version(body, "proposalVersion"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/projects/{project}/owner-exit")
    ResponseEntity<?> exit(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body);
        return response(
                request,
                service.exit(
                        browserSession.actor(request, auth),
                        uuid(project),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/platform/projects/{project}/interventions/owner-replacement")
    ResponseEntity<?> replace(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(
                body,
                "targetPrincipalId",
                "context",
                "reason",
                "expectedLifecycle",
                "expectedArchiveReason");
        return response(
                request,
                service.replace(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(string(body, "targetPrincipalId")),
                        string(body, "context"),
                        string(body, "reason"),
                        string(body, "expectedLifecycle"),
                        string(body, "expectedArchiveReason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/platform/projects/{project}/interventions/owner-removal")
    ResponseEntity<?> remove(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        noQuery(request);
        body(body, "targetPrincipalId", "context", "reason");
        return response(
                request,
                service.remove(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(string(body, "targetPrincipalId")),
                        string(body, "context"),
                        string(body, "reason"),
                        guard(body),
                        header(request, "If-Match", false),
                        header(request, "Idempotency-Key", true),
                        RequestIdFilter.requestId(request)));
    }

    private record Query(Integer limit, String cursor) {}

    private static Query query(HttpServletRequest request) {
        var values = request.getParameterMap();
        if (values.keySet().stream().anyMatch(k -> !Set.of("limit", "cursor").contains(k))
                || values.values().stream().anyMatch(v -> v.length != 1)) invalid();
        Integer limit = null;
        String raw = request.getParameter("limit");
        if (raw != null) {
            try {
                if (!raw.matches("-?[0-9]{1,10}")) throw new IllegalArgumentException();
                limit = Integer.valueOf(raw);
            } catch (IllegalArgumentException failure) {
                invalid();
            }
        }
        String cursor = request.getParameter("cursor");
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]{1,2048}")) invalid();
        return new Query(limit, cursor);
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

    private static ProjectOwnerService.Guard guard(JsonNode body) {
        return new ProjectOwnerService.Guard(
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
        if (values.size() > 1 || (required && values.size() != 1)) invalid();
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
