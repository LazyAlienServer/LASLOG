package org.las.log.overview;

import static org.las.log.api.BrowserRequest.bool;
import static org.las.log.api.BrowserRequest.fields;
import static org.las.log.api.BrowserRequest.limit;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.text;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserResponse.response;
import static org.las.log.api.RequestIdFilter.requestId;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.announcement.AnnouncementInvestigationService;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.poll.PollInvestigationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@BrowserAuthorityErrors
@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class ContentInvestigationController {
    private final BrowserSessionAccess browserSession;
    private final PollInvestigationService polls;
    private final AnnouncementInvestigationService announcements;

    public ContentInvestigationController(
            PollInvestigationService polls,
            AnnouncementInvestigationService announcements,
            BrowserSessionAccess browserSession) {
        this.browserSession = browserSession;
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
        fields(b, "principalId", "reason", "confirmed");
        return response(
                r,
                polls.inspect(
                        browserSession.actor(r, a),
                        uuid(id),
                        uuid(text(b, "principalId")),
                        text(b, "reason"),
                        bool(b, "confirmed"),
                        limit(r),
                        r.getParameter("cursor"),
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
        fields(b, "revisionId", "reason", "confirmed");
        return response(
                r,
                announcements.inspect(
                        browserSession.actor(r, a),
                        uuid(id),
                        uuid(text(b, "revisionId")),
                        text(b, "reason"),
                        bool(b, "confirmed"),
                        requestId(r)));
    }
}
