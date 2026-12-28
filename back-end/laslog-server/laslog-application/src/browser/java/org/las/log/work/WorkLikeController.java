package org.las.log.work;

import static org.las.log.api.BrowserRequest.bool;
import static org.las.log.api.BrowserRequest.fields;
import static org.las.log.api.BrowserRequest.limit;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserResponse.response;
import static org.las.log.api.RequestIdFilter.requestId;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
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
@RequestMapping("/api/v1")
public final class WorkLikeController {
    private final BrowserSessionAccess browser;
    private final WorkInteractions interactions;

    public WorkLikeController(WorkInteractions interactions, BrowserSessionAccess browser) {
        this.browser = browser;
        this.interactions = interactions;
    }

    @PutMapping("/works/{work}/like")
    ResponseEntity<?> like(
            @PathVariable String work,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication auth) {
        queries(r);
        fields(b, "liked");
        return response(
                r,
                interactions.desired(
                        browser.actor(r, auth), uuid(work), bool(b, "liked"), requestId(r)));
    }

    @GetMapping("/works/{work}/likes")
    ResponseEntity<?> people(@PathVariable String work, HttpServletRequest r, Authentication auth) {
        queries(r, "limit", "cursor");
        return response(
                r,
                interactions.people(
                        browser.actor(r, auth), uuid(work), limit(r), r.getParameter("cursor")));
    }

    @GetMapping("/me/work-like-notices/{event}")
    ResponseEntity<?> notice(
            @PathVariable String event, HttpServletRequest r, Authentication auth) {
        queries(r);
        return response(r, interactions.notice(browser.actor(r, auth), uuid(event)));
    }
}
