package org.las.log.work;

import static org.las.log.api.BrowserRequest.bool;
import static org.las.log.api.BrowserRequest.fields;
import static org.las.log.api.BrowserRequest.isPlatformRoute;
import static org.las.log.api.BrowserRequest.key;
import static org.las.log.api.BrowserRequest.limit;
import static org.las.log.api.BrowserRequest.match;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.text;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserRequest.version;
import static org.las.log.api.BrowserResponse.created;
import static org.las.log.api.BrowserResponse.response;
import static org.las.log.api.BrowserResponse.versioned;
import static org.las.log.api.RequestIdFilter.requestId;
import static org.las.log.work.WorkInterventionRequest.intervention;
import static org.las.log.work.WorkInterventionRequest.interventionFields;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@BrowserAuthorityErrors
@RestController
public final class WorkAttributionController {
    private final BrowserSessionAccess browserSession;
    private final WorkAttributionService service;
    private final WorkAttributionQueries queries;

    public WorkAttributionController(
            WorkAttributionService service,
            WorkAttributionQueries queries,
            BrowserSessionAccess browserSession) {
        this.browserSession = browserSession;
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
                        browserSession.actor(request, auth),
                        uuid(w),
                        limit(request),
                        request.getParameter("cursor")));
    }

    @GetMapping("/api/v1/works/{w}/attributions/{a}")
    ResponseEntity<?> relation(
            @PathVariable String w,
            @PathVariable String a,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        var result =
                queries.detailAttribution(browserSession.actor(request, auth), uuid(w), uuid(a));
        return versioned(result, result.revision());
    }

    @GetMapping("/api/v1/works/{w}/attribution-targets")
    ResponseEntity<?> targets(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "limit", "cursor", "q", "principalId");
        String principal = request.getParameter("principalId");
        return response(
                request,
                queries.targets(
                        browserSession.actor(request, auth),
                        uuid(w),
                        limit(request),
                        request.getParameter("cursor"),
                        request.getParameter("q"),
                        principal == null ? null : uuid(principal)));
    }

    @GetMapping("/api/v1/works/{w}/attribution-requests")
    ResponseEntity<?> requests(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "limit", "cursor");
        return response(
                request,
                queries.list(
                        browserSession.actor(request, auth),
                        uuid(w),
                        limit(request),
                        request.getParameter("cursor")));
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
                    interventionFields(isPlatformRoute(request)),
                    "version",
                    "principalId",
                    "type",
                    "confirmed",
                    "authorEditFor");
        else
            fields(
                    body,
                    interventionFields(isPlatformRoute(request)),
                    "version",
                    "principalId",
                    "type",
                    "confirmed");
        return created(
                request,
                service.request(
                        browserSession.actor(request, auth),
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
                        intervention(body, isPlatformRoute(request))));
    }

    @GetMapping("/api/v1/works/{w}/attribution-requests/{r}")
    ResponseEntity<?> detail(
            @PathVariable String w,
            @PathVariable String r,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        var result = queries.detail(browserSession.actor(request, auth), uuid(w), uuid(r));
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
            fields(body, "requestVersion", "decision", "confirmed", "authorEditConfirmed");
        else fields(body, "requestVersion", "decision", "confirmed");
        return response(
                request,
                service.respond(
                        browserSession.actor(request, auth),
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
        fields(body, interventionFields(isPlatformRoute(request)), "requestVersion", "confirmed");
        return response(
                request,
                service.cancel(
                        browserSession.actor(request, auth),
                        uuid(w),
                        uuid(r),
                        new WorkAttributionService.Cancel(
                                version(body, "requestVersion"), bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, isPlatformRoute(request))));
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
        fields(
                body,
                interventionFields(isPlatformRoute(request)),
                "attributionVersion",
                "confirmed");
        return response(
                request,
                service.remove(
                        browserSession.actor(request, auth),
                        uuid(w),
                        uuid(a),
                        new WorkAttributionService.Remove(
                                version(body, "attributionVersion"), bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, isPlatformRoute(request))));
    }

    @GetMapping("/api/v1/me/work-attribution-requests")
    ResponseEntity<?> inbox(HttpServletRequest request, Authentication auth) {
        queries(request, "state", "limit", "cursor");
        return response(
                request,
                queries.ownInbox(
                        browserSession.actor(request, auth),
                        request.getParameter("state"),
                        limit(request),
                        request.getParameter("cursor")));
    }

    @GetMapping("/api/v1/me/work-attributions")
    ResponseEntity<?> own(HttpServletRequest request, Authentication auth) {
        queries(request, "type", "workId", "limit", "cursor");
        String work = request.getParameter("workId");
        return response(
                request,
                queries.ownAttributions(
                        browserSession.actor(request, auth),
                        request.getParameter("type"),
                        work == null ? null : uuid(work),
                        limit(request),
                        request.getParameter("cursor")));
    }
}
