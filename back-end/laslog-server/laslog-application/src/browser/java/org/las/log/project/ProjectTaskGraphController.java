package org.las.log.project;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.api.ApiException;
import org.las.log.api.ApiResponse;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.project.ProjectTaskGraph.Scope;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@RequestMapping("/api/v1/projects/{project}/tasks/graph")
public final class ProjectTaskGraphController {
    private static final Set<String> PARAMETERS = Set.of("stageId", "taskId", "neighbors");

    private final ProjectTaskGraph graph;
    private final BrowserSessionAccess browser;
    private final ApiErrorWriter errors;

    public ProjectTaskGraphController(
            ProjectTaskGraph graph, BrowserSessionAccess browser, ApiErrorWriter errors) {
        this.graph = graph;
        this.browser = browser;
        this.errors = errors;
    }

    @GetMapping
    ResponseEntity<?> get(@PathVariable String project, HttpServletRequest r, Authentication a) {
        if (r.getParameterMap().entrySet().stream()
                .anyMatch(e -> !PARAMETERS.contains(e.getKey()) || e.getValue().length != 1))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        String stage = r.getParameter("stageId");
        String task = r.getParameter("taskId");
        String neighbors = r.getParameter("neighbors");
        if ((stage != null && task != null)
                || (neighbors != null && !neighbors.equals("true") && !neighbors.equals("false"))
                || ("true".equals(neighbors) && stage == null && task == null))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        boolean ungrouped = "ungrouped".equals(stage);
        var scope =
                new Scope(
                        ungrouped ? null : uuid(stage),
                        ungrouped,
                        uuid(task),
                        "true".equals(neighbors));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(r, graph.read(browser.actor(r, a), uuid(project), scope)));
    }

    private static UUID uuid(String value) {
        if (value == null) return null;
        if (!value.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return UUID.fromString(value);
    }

    @ExceptionHandler(SecurityStateException.class)
    void session(HttpServletRequest r, HttpServletResponse response) throws IOException {
        errors.write(r, response, BrowserSessionAccess.sessionError(r));
    }

    @ExceptionHandler(SsoStateUnavailableException.class)
    void sso(HttpServletRequest r, HttpServletResponse response) throws IOException {
        errors.write(r, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(DataAccessException.class)
    void persistence(HttpServletRequest r, HttpServletResponse response) throws IOException {
        errors.write(r, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
