package org.las.log.work;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@RequestMapping("/api/v1")
public final class WorkLikeController extends WorkHttp {
    private final WorkInteractions interactions;

    public WorkLikeController(WorkInteractions interactions, BrowserSessionAccess browser) {
        super(browser);
        this.interactions = interactions;
    }

    @PutMapping("/works/{work}/like")
    ResponseEntity<?> like(
            @PathVariable String work,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication auth) {
        queries(r);
        fields(b, false, "liked");
        return response(
                r,
                interactions.desired(actor(r, auth), uuid(work), bool(b, "liked"), requestId(r)));
    }

    @GetMapping("/works/{work}/likes")
    ResponseEntity<?> people(@PathVariable String work, HttpServletRequest r, Authentication auth) {
        queries(r, "limit", "cursor");
        return response(
                r, interactions.people(actor(r, auth), uuid(work), limit(r), query(r, "cursor")));
    }

    @GetMapping("/me/work-like-notices/{event}")
    ResponseEntity<?> notice(
            @PathVariable String event, HttpServletRequest r, Authentication auth) {
        queries(r);
        return response(r, interactions.notice(actor(r, auth), uuid(event)));
    }
}
