package org.las.log.poll;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BinaryResponse;
import org.las.log.announcement.AnnouncementInvestigationService;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.work.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class ContentInvestigationController extends WorkHttp {
    private final PollInvestigationService polls;
    private final AnnouncementInvestigationService announcements;

    public ContentInvestigationController(
            PollInvestigationService polls,
            AnnouncementInvestigationService announcements,
            BrowserSessionAccess browserSession) {
        super(browserSession);
        this.polls = polls;
        this.announcements = announcements;
    }

    @PostMapping(
            value = "/api/v1/platform/polls/{id}/investigations",
            consumes = "application/json")
    ResponseEntity<?> poll(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r, "limit", "cursor");
        fields(b, false, "principalId", "reason", "confirmed");
        return response(
                r,
                polls.inspect(
                        actor(r, a),
                        uuid(id),
                        uuid(text(b, "principalId")),
                        text(b, "reason"),
                        bool(b, "confirmed"),
                        limit(r),
                        query(r, "cursor"),
                        requestId(r)));
    }

    @PostMapping(
            value = "/api/v1/platform/announcements/{id}/investigations",
            consumes = "application/json")
    ResponseEntity<?> announcement(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(b, false, "revisionId", "reason", "confirmed");
        return response(
                r,
                announcements.inspect(
                        actor(r, a),
                        uuid(id),
                        uuid(text(b, "revisionId")),
                        text(b, "reason"),
                        bool(b, "confirmed"),
                        requestId(r)));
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
