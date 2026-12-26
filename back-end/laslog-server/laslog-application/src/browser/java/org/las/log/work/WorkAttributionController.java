package org.las.log.work;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@RestController
public final class WorkAttributionController extends WorkHttp {
    private final WorkAttributionService service;
    private final WorkAttributionQueries queries;

    public WorkAttributionController(
            WorkAttributionService service, WorkAttributionQueries queries,
            BrowserSessionAccess browserSession) {
        super(browserSession);
        this.service = service;
        this.queries = queries;
    }

    @GetMapping("/api/v1/works/{w}/attributions")
    ResponseEntity<?> current(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "limit", "cursor");
        return response(
                request,
                queries.current(
                        actor(request, auth), uuid(w), limit(request), query(request, "cursor")));
    }

    @GetMapping("/api/v1/works/{w}/attributions/{a}")
    ResponseEntity<?> relation(
            @PathVariable String w,
            @PathVariable String a,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        var result = queries.detailAttribution(actor(request, auth), uuid(w), uuid(a));
        return versioned(result, result.revision());
    }

    @GetMapping("/api/v1/works/{w}/attribution-targets")
    ResponseEntity<?> targets(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "limit", "cursor", "q", "principalId");
        String principal = query(request, "principalId");
        return response(
                request,
                queries.targets(
                        actor(request, auth),
                        uuid(w),
                        limit(request),
                        query(request, "cursor"),
                        query(request, "q"),
                        principal == null ? null : uuid(principal)));
    }

    @GetMapping("/api/v1/works/{w}/attribution-requests")
    ResponseEntity<?> requests(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "limit", "cursor");
        return response(
                request,
                queries.list(
                        actor(request, auth), uuid(w), limit(request), query(request, "cursor")));
    }

    @PostMapping(
            value = {
                "/api/v1/works/{w}/attribution-requests",
                "/api/v1/platform/works/{w}/interventions/attribution-requests"
            },
            consumes = "application/json")
    ResponseEntity<?> invite(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        boolean reconsent = body != null && body.has("authorEditFor");
        if (reconsent)
            fields(
                    body,
                    platform(request),
                    "version",
                    "principalId",
                    "type",
                    "confirmed",
                    "authorEditFor");
        else fields(body, platform(request), "version", "principalId", "type", "confirmed");
        return created(
                request,
                service.request(
                        actor(request, auth),
                        uuid(w),
                        new WorkAttributionService.Invite(
                                version(body, "version"),
                                uuid(text(body, "principalId")),
                                text(body, "type"),
                                bool(body, "confirmed")),
                        reconsent ? uuid(text(body, "authorEditFor")) : null,
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @GetMapping("/api/v1/works/{w}/attribution-requests/{r}")
    ResponseEntity<?> detail(
            @PathVariable String w,
            @PathVariable String r,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        var result = queries.detail(actor(request, auth), uuid(w), uuid(r));
        return versioned(result, result.revision());
    }

    @PostMapping(
            value = "/api/v1/works/{w}/attribution-requests/{r}/response",
            consumes = "application/json")
    ResponseEntity<?> respond(
            @PathVariable String w,
            @PathVariable String r,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        boolean editConsent = body != null && body.has("authorEditConfirmed");
        if (editConsent)
            fields(body, false, "requestVersion", "decision", "confirmed", "authorEditConfirmed");
        else fields(body, false, "requestVersion", "decision", "confirmed");
        return response(
                request,
                service.respond(
                        actor(request, auth),
                        uuid(w),
                        uuid(r),
                        new WorkAttributionService.Response(
                                version(body, "requestVersion"),
                                text(body, "decision"),
                                bool(body, "confirmed"),
                                editConsent && bool(body, "authorEditConfirmed")),
                        match(request),
                        key(request),
                        requestId(request)));
    }

    @DeleteMapping(
            value = {
                "/api/v1/works/{w}/attribution-requests/{r}",
                "/api/v1/platform/works/{w}/interventions/attribution-requests/{r}"
            },
            consumes = "application/json")
    ResponseEntity<?> cancel(
            @PathVariable String w,
            @PathVariable String r,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "requestVersion", "confirmed");
        return response(
                request,
                service.cancel(
                        actor(request, auth),
                        uuid(w),
                        uuid(r),
                        new WorkAttributionService.Cancel(
                                version(body, "requestVersion"), bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @DeleteMapping(
            value = {
                "/api/v1/works/{w}/attributions/{a}",
                "/api/v1/platform/works/{w}/interventions/attributions/{a}"
            },
            consumes = "application/json")
    ResponseEntity<?> remove(
            @PathVariable String w,
            @PathVariable String a,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "attributionVersion", "confirmed");
        return response(
                request,
                service.remove(
                        actor(request, auth),
                        uuid(w),
                        uuid(a),
                        new WorkAttributionService.Remove(
                                version(body, "attributionVersion"), bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @GetMapping("/api/v1/me/work-attribution-requests")
    ResponseEntity<?> inbox(HttpServletRequest request, Authentication auth) {
        queries(request, "state", "limit", "cursor");
        return response(
                request,
                queries.ownInbox(
                        actor(request, auth),
                        query(request, "state"),
                        limit(request),
                        query(request, "cursor")));
    }

    @GetMapping("/api/v1/me/work-attributions")
    ResponseEntity<?> own(HttpServletRequest request, Authentication auth) {
        queries(request, "type", "workId", "limit", "cursor");
        String work = query(request, "workId");
        return response(
                request,
                queries.ownAttributions(
                        actor(request, auth),
                        query(request, "type"),
                        work == null ? null : uuid(work),
                        limit(request),
                        query(request, "cursor")));
    }
}
