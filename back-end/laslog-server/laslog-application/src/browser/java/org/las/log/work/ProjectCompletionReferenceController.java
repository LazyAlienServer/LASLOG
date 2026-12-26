package org.las.log.work;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectCompletionOperations;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class ProjectCompletionReferenceController extends WorkHttp {
    private final ProjectCompletionOperations projects;

    public ProjectCompletionReferenceController(
            BrowserSessionAccess browser, ProjectCompletionOperations projects) {
        super(browser);
        this.projects = projects;
    }

    @PostMapping("/api/v1/projects/{project}/completions/reference-targets")
    ResponseEntity<?> qualify(
            @PathVariable String project,
            @RequestBody JsonNode input,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                projects.qualifyCompletionTargets(
                        actor(request, auth), uuid(project), referenceKeys(input)));
    }
}
