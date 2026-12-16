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
public final class WorkController extends WorkHttp {
    private final WorkService service;
    private final WorkAuditService audit;

    public WorkController(
            WorkService service, WorkAuditService audit, BrowserSessionAccess browserSession) {
        super(browserSession);
        this.service = service;
        this.audit = audit;
    }

    @GetMapping("/api/v1/works/{w}/audit")
    ResponseEntity<?> audit(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "limit", "cursor");
        return response(
                request,
                audit.list(
                        actor(request, auth), uuid(w), limit(request), query(request, "cursor")));
    }

    @PostMapping(value = "/api/v1/works", consumes = "application/json")
    ResponseEntity<?> create(
            @RequestBody JsonNode body, HttpServletRequest request, Authentication auth) {
        queries(request);
        fields(body, false, "ownerType", "projectId", "title", "summary", "body", "confirmed");
        return created(
                request,
                service.create(
                        actor(request, auth),
                        new WorkService.Create(
                                text(body, "ownerType"),
                                nullableId(body, "projectId"),
                                text(body, "title"),
                                nullable(body, "summary"),
                                nullable(body, "body"),
                                bool(body, "confirmed")),
                        key(request),
                        requestId(request),
                        null));
    }

    @PostMapping(
            value = "/api/v1/platform/projects/{p}/work-interventions",
            consumes = "application/json")
    ResponseEntity<?> projectCreate(
            @PathVariable String p,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, true, "ownerType", "projectId", "title", "summary", "body", "confirmed");
        if (!"PROJECT".equals(text(body, "ownerType"))
                || !uuid(p).equals(nullableId(body, "projectId"))) invalid();
        return created(
                request,
                service.create(
                        actor(request, auth),
                        new WorkService.Create(
                                "PROJECT",
                                uuid(p),
                                text(body, "title"),
                                nullable(body, "summary"),
                                nullable(body, "body"),
                                bool(body, "confirmed")),
                        key(request),
                        requestId(request),
                        intervention(body, true)));
    }

    @GetMapping("/api/v1/works")
    ResponseEntity<?> list(HttpServletRequest request, Authentication auth) {
        queries(request, "relationship", "ownerType", "ownerId", "state", "limit", "cursor");
        String owner = query(request, "ownerId");
        return response(
                request,
                service.list(
                        actor(request, auth),
                        new WorkService.ListQuery(
                                query(request, "relationship"),
                                query(request, "ownerType"),
                                owner == null ? null : uuid(owner),
                                query(request, "state"),
                                limit(request),
                                query(request, "cursor"))));
    }

    @GetMapping("/api/v1/works/{w}")
    ResponseEntity<?> detail(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        var result = service.detail(actor(request, auth), uuid(w));
        return versioned(result, result.version());
    }

    @GetMapping("/api/v1/works/{w}/authority")
    ResponseEntity<?> authority(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, service.authority(actor(request, auth), uuid(w)));
    }

    @PutMapping(
            value = {
                "/api/v1/works/{w}/content",
                "/api/v1/platform/works/{w}/interventions/content"
            },
            consumes = "application/json")
    ResponseEntity<?> content(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "version", "title", "summary", "body", "confirmed");
        return response(
                request,
                service.content(
                        actor(request, auth),
                        uuid(w),
                        new WorkService.Content(
                                version(body, "version"),
                                text(body, "title"),
                                nullable(body, "summary"),
                                nullable(body, "body"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @PutMapping(
            value = {
                "/api/v1/works/{w}/lifecycle",
                "/api/v1/platform/works/{w}/interventions/lifecycle"
            },
            consumes = "application/json")
    ResponseEntity<?> lifecycle(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "version", "action", "confirmed");
        return response(
                request,
                service.lifecycle(
                        actor(request, auth),
                        uuid(w),
                        new WorkService.Lifecycle(
                                version(body, "version"),
                                text(body, "action"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @PutMapping(
            value = {
                "/api/v1/works/{w}/visibility",
                "/api/v1/platform/works/{w}/interventions/visibility"
            },
            consumes = "application/json")
    ResponseEntity<?> visibility(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "version", "visibility", "confirmed");
        return response(
                request,
                service.visibility(
                        actor(request, auth),
                        uuid(w),
                        new WorkService.Visibility(
                                version(body, "version"),
                                text(body, "visibility"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @PutMapping(
            value = {
                "/api/v1/works/{w}/visitor-admission",
                "/api/v1/platform/works/{w}/interventions/visitor-admission"
            },
            consumes = "application/json")
    ResponseEntity<?> admission(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "version", "enabled", "confirmed");
        return response(
                request,
                service.visitorAdmission(
                        actor(request, auth),
                        uuid(w),
                        new WorkService.VisitorAdmission(
                                version(body, "version"),
                                bool(body, "enabled"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @GetMapping("/api/v1/me/work-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, service.operationByKey(actor(request, auth), key(request)));
    }

    @GetMapping("/api/v1/me/work-operations/{operation}")
    ResponseEntity<?> operation(
            @PathVariable String operation, HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, service.operation(actor(request, auth), uuid(operation)));
    }
}
