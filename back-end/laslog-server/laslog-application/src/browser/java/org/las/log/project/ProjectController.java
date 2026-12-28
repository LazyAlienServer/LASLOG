package org.las.log.project;

import jakarta.servlet.http.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class ProjectController {
    private final ProjectQueryService service;
    private final ProjectTaskQueries tasks;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ProjectController(
            ProjectQueryService service,
            ProjectTaskQueries tasks,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.tasks = tasks;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/projects")
    ResponseEntity<?> list(HttpServletRequest request, Authentication auth) {
        var q = query(request, true, true);
        String sort = request.getParameter("sort");
        if (sort != null) {
            if (!sort.equals("RELEVANCE")
                    || (q.relationship() != null && !q.relationship().equals("READABLE"))
                    || request.getParameter("projectType") != null
                    || request.getParameter("businessStatus") != null
                    || request.getParameter("lifecycle") != null) invalid();
            return response(
                    request,
                    service.search(
                            browserSession.actor(request, auth),
                            org.las.log.api.text.SearchTerms.require(request.getParameter("q")),
                            q.limit(),
                            q.cursor()));
        }
        return response(
                request,
                service.list(
                        browserSession.actor(request, auth),
                        q.relationship(),
                        request.getParameter("projectType"),
                        request.getParameter("businessStatus"),
                        request.getParameter("lifecycle"),
                        request.getParameter("q"),
                        q.limit(),
                        q.cursor(),
                        tasks::primaryForAuthorizedProjects));
    }

    @GetMapping("/api/v1/platform/projects")
    ResponseEntity<?> platformList(HttpServletRequest request, Authentication auth) {
        var q =
                query(
                        request,
                        Set.of(
                                "limit",
                                "cursor",
                                "q",
                                "projectType",
                                "owner",
                                "visibility",
                                "phase"));
        String owner = request.getParameter("owner");
        var filter =
                new ProjectQueryService.GovernanceFilter(
                        request.getParameter("q"),
                        request.getParameter("projectType"),
                        owner == null ? null : uuid(owner),
                        request.getParameter("visibility"),
                        request.getParameter("phase"));
        return response(
                request,
                service.platformList(
                        browserSession.actor(request, auth), filter, q.limit(), q.cursor()));
    }

    @GetMapping("/api/v1/projects/{project}/governance")
    ResponseEntity<?> governance(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        query(request, false, false);
        var value = service.governance(browserSession.actor(request, auth), uuid(project));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(value.managementVersion())).etag())
                .body(ApiResponse.versioned(value));
    }

    @GetMapping("/api/v1/projects/{project}/authority")
    ResponseEntity<?> authority(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        query(request, false, false);
        return response(
                request, service.authority(browserSession.actor(request, auth), uuid(project)));
    }

    @GetMapping("/api/v1/projects/{project}/members")
    ResponseEntity<?> members(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        var q = query(request, true, false);
        return response(
                request,
                service.members(
                        browserSession.actor(request, auth), uuid(project), q.limit(), q.cursor()));
    }

    private record Query(Integer limit, String cursor, String relationship) {}

    private static Query query(HttpServletRequest request, boolean paged, boolean relationship) {
        return query(
                request,
                relationship
                        ? Set.of(
                                "limit",
                                "cursor",
                                "relationship",
                                "projectType",
                                "businessStatus",
                                "lifecycle",
                                "q",
                                "sort")
                        : paged ? Set.of("limit", "cursor") : Set.of());
    }

    private static Query query(HttpServletRequest request, Set<String> allowed) {
        var values = request.getParameterMap();
        if (values.keySet().stream().anyMatch(key -> !allowed.contains(key))
                || values.values().stream().anyMatch(value -> value.length != 1)) invalid();
        Integer limit = null;
        String cursor = request.getParameter("cursor");
        try {
            String raw = request.getParameter("limit");
            if (raw != null) {
                if (!raw.matches("-?[0-9]{1,10}")) throw new IllegalArgumentException();
                limit = Integer.valueOf(raw);
            }
        } catch (IllegalArgumentException failure) {
            invalid();
        }
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]{1,2048}")) invalid();
        return new Query(limit, cursor, request.getParameter("relationship"));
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
