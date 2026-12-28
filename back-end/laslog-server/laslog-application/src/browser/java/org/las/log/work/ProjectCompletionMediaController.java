package org.las.log.work;

import static org.las.log.api.BrowserRequest.invalid;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.uuid;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.api.ContentFileRangeResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectCompletionOperations;
import org.las.log.storage.ContentFileStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Only published images of an exact project completion occurrence; staging is never readable here.
 */
@ContentFileRangeResponse
@BrowserAuthorityErrors
@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class ProjectCompletionMediaController {
    private final BrowserSessionAccess browser;
    private final ProjectCompletionOperations projects;
    private final ProjectMediaTransfers transfers;

    public ProjectCompletionMediaController(
            BrowserSessionAccess browser,
            ProjectCompletionOperations projects,
            ContentFileStore store) {
        this.browser = browser;
        this.projects = projects;
        this.transfers = new ProjectMediaTransfers(store);
    }

    @RequestMapping(
            value = "/api/v1/projects/{project}/media/completion/{completion}/{image}/content",
            method = {RequestMethod.GET, RequestMethod.HEAD})
    ResponseEntity<?> content(
            @PathVariable String project,
            @PathVariable String completion,
            @PathVariable String image,
            HttpServletRequest request,
            Authentication auth) {
        boolean head = "HEAD".equals(request.getMethod());
        if (head) queries(request, "disposition");
        else queries(request, "disposition", "variant");
        String disposition = request.getParameter("disposition");
        if (disposition != null && !disposition.equals("inline")) invalid();
        var variant = ContentFileStore.Variant.parse(request.getParameter("variant"));
        var login = browser.actor(request, auth);
        var projectId = uuid(project);
        var completionId = uuid(completion);
        var imageId = uuid(image);
        return transfers.response(
                request,
                use -> projects.completionImage(login, projectId, completionId, imageId, use),
                variant,
                head,
                false,
                false);
    }
}
