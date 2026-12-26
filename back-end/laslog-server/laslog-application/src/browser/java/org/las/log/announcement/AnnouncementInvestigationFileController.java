package org.las.log.announcement;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BinaryResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.work.WorkHttp;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class AnnouncementInvestigationFileController extends WorkHttp {
    private final AnnouncementInvestigationService announcements;

    public AnnouncementInvestigationFileController(
            AnnouncementInvestigationService announcements, BrowserSessionAccess browserSession) {
        super(browserSession);
        this.announcements = announcements;
    }

    @PostMapping(
            value = "/api/v1/platform/announcements/{id}/investigations/files/{file}/content",
            consumes = "application/json")
    ResponseEntity<?> content(
            @PathVariable String id,
            @PathVariable String file,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(b, false, "revisionId", "reason", "confirmed");
        var scope = ContentFileReadScope.current(r);
        var opened =
                announcements.open(
                        actor(r, a),
                        uuid(id),
                        uuid(text(b, "revisionId")),
                        uuid(file),
                        text(b, "reason"),
                        bool(b, "confirmed"),
                        requestId(r),
                        scope);
        var h = new org.springframework.http.HttpHeaders();
        h.setCacheControl("no-store");
        h.set("X-Content-Type-Options", "nosniff");
        h.setContentType(org.springframework.http.MediaType.parseMediaType(opened.mediaType()));
        h.setContentLength(opened.size());
        h.setContentDisposition(
                org.springframework.http.ContentDisposition.attachment()
                        .filename(opened.name(), java.nio.charset.StandardCharsets.UTF_8)
                        .build());
        BinaryResponse.handoff(r);
        return ResponseEntity.ok().headers(h).body(opened.resource());
    }
}
