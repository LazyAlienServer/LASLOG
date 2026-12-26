package org.las.log.work;

import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserResponse.response;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectCompletionOperations;
import org.las.log.reference.ReferenceTargetRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@BrowserAuthorityErrors
@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class ProjectCompletionReferenceController {
    private final BrowserSessionAccess browser;
    private final ProjectCompletionOperations projects;

    public ProjectCompletionReferenceController(
            BrowserSessionAccess browser, ProjectCompletionOperations projects) {
        this.browser = browser;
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
                        browser.actor(request, auth),
                        uuid(project),
                        ReferenceTargetRequest.parse(input)));
    }
}
