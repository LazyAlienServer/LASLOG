package org.las.log.work;

import static org.las.log.api.BrowserRequest.decimal;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.uuid;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectRosterService;
import org.las.log.storage.ContentFileStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@BrowserAuthorityErrors
@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class ProjectInviteeThumbnailController {
    private final BrowserSessionAccess browser;
    private final ProjectRosterService roster;
    private final ProjectMediaTransfers media;

    public ProjectInviteeThumbnailController(
            ProjectRosterService roster, ContentFileStore store, BrowserSessionAccess browser) {
        this.browser = browser;
        this.roster = roster;
        media = new ProjectMediaTransfers(store);
    }

    @GetMapping(
            "/api/v1/me/project-invitations/{invitation}/brief/cover/{revision}/{image}/thumbnail")
    ResponseEntity<?> thumbnail(
            @PathVariable String invitation,
            @PathVariable String revision,
            @PathVariable String image,
            HttpServletRequest request,
            Authentication authentication) {
        queries(request);
        decimal(revision);
        var caller = browser.actor(request, authentication);
        var id = uuid(invitation);
        var cover = uuid(image);
        return media.thumbnail(
                request, read -> roster.inviteeCover(caller, id, revision, cover, read));
    }
}
