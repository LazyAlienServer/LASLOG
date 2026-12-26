package org.las.log.work;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectMediaService;
import org.las.log.project.ProjectTaskQueries;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@RequestMapping("/api/v1/projects/{project}")
public final class ProjectReferenceEditorController extends WorkHttp {
    private final ProjectMediaService media;
    private final ProjectTaskQueries tasks;

    public ProjectReferenceEditorController(
            BrowserSessionAccess browser, ProjectMediaService media, ProjectTaskQueries tasks) {
        super(browser);
        this.media = media;
        this.tasks = tasks;
    }

    @PostMapping("/media/description/reference-targets")
    ResponseEntity<?> description(
            @PathVariable String project,
            @RequestBody JsonNode input,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                media.qualifyDescription(
                        actor(request, auth), uuid(project), referenceKeys(input)));
    }

    @PostMapping({"/tasks/reference-targets", "/tasks/{task}/reference-targets"})
    ResponseEntity<?> task(
            @PathVariable String project,
            @PathVariable(required = false) String task,
            @RequestBody JsonNode input,
            HttpServletRequest request,
            Authentication auth) {
        queries(request, "field");
        String field = requiredQuery(request, "field");
        if (!"description".equals(field) && !"completion".equals(field)) invalid();
        return response(
                request,
                tasks.qualifyTask(
                        actor(request, auth),
                        uuid(project),
                        task == null ? null : uuid(task),
                        "completion".equals(field),
                        referenceKeys(input)));
    }

    @PostMapping({
        "/progress/stages/reference-targets",
        "/progress/stages/{stage}/reference-targets"
    })
    ResponseEntity<?> stage(
            @PathVariable String project,
            @PathVariable(required = false) String stage,
            @RequestBody JsonNode input,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                tasks.qualifyStage(
                        actor(request, auth),
                        uuid(project),
                        stage == null ? null : uuid(stage),
                        referenceKeys(input)));
    }
}
