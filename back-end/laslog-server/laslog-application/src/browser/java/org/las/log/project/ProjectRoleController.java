package org.las.log.project;

import static org.las.log.project.ProjectRoleRequestParser.GOVERNANCE;
import static org.las.log.project.ProjectRoleRequestParser.administrator;
import static org.las.log.project.ProjectRoleRequestParser.guard;
import static org.las.log.project.ProjectRoleRequestParser.header;
import static org.las.log.project.ProjectRoleRequestParser.strings;
import static org.las.log.project.ProjectRoleRequestParser.uuid;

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
@RequestMapping("/api/v1/projects/{project}")
public final class ProjectRoleController {
    private final ProjectRoleQueries roleQueries;
    private final ProjectRoleService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ProjectRoleController(
            ProjectRoleQueries roleQueries,
            ProjectRoleService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.roleQueries = roleQueries;
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/capabilities")
    public ResponseEntity<?> capabilities(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        query(request, false);
        return response(
                request,
                roleQueries.capabilities(browserSession.actor(request, auth), uuid(project)));
    }

    @GetMapping("/roles")
    public ResponseEntity<?> roles(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        var page = query(request, true);
        return response(
                request,
                roleQueries.roles(
                        browserSession.actor(request, auth),
                        uuid(project),
                        page.limit(),
                        page.cursor()));
    }

    @GetMapping("/role-assignment-targets")
    public ResponseEntity<?> assignmentTargets(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        var page = query(request, true, true);
        return response(
                request,
                roleQueries.assignmentTargets(
                        browserSession.actor(request, auth),
                        uuid(project),
                        page.limit(),
                        page.cursor(),
                        request.getParameter("q")));
    }

    @GetMapping("/roles/{role}")
    public ResponseEntity<?> role(
            @PathVariable String project,
            @PathVariable String role,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        var body = roleQueries.role(browserSession.actor(request, auth), uuid(project), uuid(role));
        return stable(body, body.revision());
    }

    @PostMapping("/roles")
    public ResponseEntity<?> createRole(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        return response(
                request,
                service.createRole(
                        browserSession.actor(request, auth),
                        uuid(project),
                        GOVERNANCE.role(body),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/roles/{role}")
    public ResponseEntity<?> updateRole(
            @PathVariable String project,
            @PathVariable String role,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        return response(
                request,
                service.updateRole(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(role),
                        GOVERNANCE.role(body),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    @DeleteMapping("/roles/{role}")
    public ResponseEntity<?> retireRole(
            @PathVariable String project,
            @PathVariable String role,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        GOVERNANCE.shape(body);
        return response(
                request,
                service.retireRole(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(role),
                        guard(body),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/administrator-role")
    public ResponseEntity<?> administratorRole(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        query(request, false);
        var body =
                roleQueries.administratorRole(browserSession.actor(request, auth), uuid(project));
        return stable(body, body.revision());
    }

    @PutMapping("/administrator-role")
    public ResponseEntity<?> configureAdministrator(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        GOVERNANCE.shape(body, "capabilities");
        var guard = guard(body);
        return response(
                request,
                service.configureAdministrator(
                        browserSession.actor(request, auth),
                        uuid(project),
                        new ProjectRoleService.AdministratorCommand(
                                guard.confirmed(),
                                guard.managementVersion(),
                                guard.ownerSetVersion(),
                                strings(body, "capabilities")),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/{family:role-assignments|administrator-assignments}")
    public ResponseEntity<?> assignments(
            @PathVariable String project,
            @PathVariable String family,
            HttpServletRequest request,
            Authentication auth) {
        var page = query(request, true);
        return response(
                request,
                roleQueries.assignments(
                        browserSession.actor(request, auth),
                        uuid(project),
                        administrator(family),
                        page.limit(),
                        page.cursor()));
    }

    @GetMapping("/{family:role-assignments|administrator-assignments}/{assignment}")
    public ResponseEntity<?> assignment(
            @PathVariable String project,
            @PathVariable String family,
            @PathVariable String assignment,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        var body =
                roleQueries.assignment(
                        browserSession.actor(request, auth),
                        uuid(project),
                        administrator(family),
                        uuid(assignment));
        return stable(body, body.revision());
    }

    @PostMapping("/{family:role-assignments|administrator-assignments}")
    public ResponseEntity<?> assign(
            @PathVariable String project,
            @PathVariable String family,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        boolean administrator = administrator(family);
        return response(
                request,
                service.assign(
                        browserSession.actor(request, auth),
                        uuid(project),
                        administrator,
                        GOVERNANCE.assignment(body, administrator),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/{family:role-assignments|administrator-assignments}/{assignment}")
    public ResponseEntity<?> extend(
            @PathVariable String project,
            @PathVariable String family,
            @PathVariable String assignment,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        boolean administrator = administrator(family);
        return response(
                request,
                service.extend(
                        browserSession.actor(request, auth),
                        uuid(project),
                        administrator,
                        uuid(assignment),
                        GOVERNANCE.assignment(body, administrator),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    @DeleteMapping("/{family:role-assignments|administrator-assignments}/{assignment}")
    public ResponseEntity<?> revoke(
            @PathVariable String project,
            @PathVariable String family,
            @PathVariable String assignment,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request, false);
        GOVERNANCE.shape(body);
        return response(
                request,
                service.revoke(
                        browserSession.actor(request, auth),
                        uuid(project),
                        administrator(family),
                        uuid(assignment),
                        guard(body),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    private record Page(Integer limit, String cursor) {}

    private static Page query(HttpServletRequest request, boolean paged) {
        return query(request, paged, false);
    }

    private static Page query(HttpServletRequest request, boolean paged, boolean candidate) {
        var values = request.getParameterMap();
        Set<String> allowed =
                paged
                        ? (candidate ? Set.of("limit", "cursor", "q") : Set.of("limit", "cursor"))
                        : Set.of();
        if (values.keySet().stream().anyMatch(key -> !allowed.contains(key))
                || values.values().stream().anyMatch(value -> value.length != 1)) invalid();
        Integer limit = null;
        String cursor = request.getParameter("cursor");
        try {
            String raw = request.getParameter("limit");
            if (raw != null) {
                if (!raw.matches("-?[0-9]{1,10}")) invalid();
                limit = Integer.valueOf(raw);
            }
        } catch (NumberFormatException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]{1,2048}")) invalid();
        return new Page(limit, cursor);
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }

    private static ResponseEntity<?> stable(Object value, String revision) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(revision)).etag())
                .body(ApiResponse.versioned(value));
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

    @ExceptionHandler(SecurityStateException.class)
    public void session(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, BrowserSessionAccess.sessionError(request));
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void sso(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    public void persistence(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
