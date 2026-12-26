package org.las.log.project;

import static org.las.log.project.ProjectRoleRequestParser.INTERVENTION;
import static org.las.log.project.ProjectRoleRequestParser.guard;
import static org.las.log.project.ProjectRoleRequestParser.header;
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
@RequestMapping("/api/v1/platform/projects/{project}/interventions")
public final class ProjectRoleInterventionController {
    private final ProjectRoleInterventionService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ProjectRoleInterventionController(
            ProjectRoleInterventionService service,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @PostMapping("/administrator-assignments")
    public ResponseEntity<?> assign(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request);
        return response(
                request,
                service.assign(
                        browserSession.actor(request, auth),
                        uuid(project),
                        INTERVENTION.assignment(body),
                        intent(body),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/administrator-assignments/{assignment}")
    public ResponseEntity<?> extend(
            @PathVariable String project,
            @PathVariable String assignment,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request);
        return response(
                request,
                service.extend(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(assignment),
                        INTERVENTION.assignment(body),
                        intent(body),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    @DeleteMapping("/administrator-assignments/{assignment}")
    public ResponseEntity<?> revoke(
            @PathVariable String project,
            @PathVariable String assignment,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        query(request);
        INTERVENTION.shape(body);
        return response(
                request,
                service.revoke(
                        browserSession.actor(request, auth),
                        uuid(project),
                        uuid(assignment),
                        guard(body),
                        intent(body),
                        header(request, "If-Match"),
                        header(request, "Idempotency-Key"),
                        RequestIdFilter.requestId(request)));
    }

    private static ProjectRoleInterventionService.Intervention intent(JsonNode body) {
        return new ProjectRoleInterventionService.Intervention(
                ProjectRoleRequestParser.text(body, "context"),
                ProjectRoleRequestParser.text(body, "reason"));
    }

    private static void query(HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) invalid();
    }

    private static ResponseEntity<?> response(HttpServletRequest request, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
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
