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
public final class WorkDeletionController extends WorkHttp {
    private final WorkDeletionService service;

    public WorkDeletionController(
            WorkDeletionService service, BrowserSessionAccess browserSession) {
        super(browserSession);
        this.service = service;
    }

    @DeleteMapping(
            value = {"/api/v1/works/{w}", "/api/v1/platform/works/{w}/interventions/draft"},
            consumes = "application/json")
    ResponseEntity<?> draft(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "version", "confirmed");
        return response(
                request,
                service.draft(
                        actor(request, auth),
                        uuid(w),
                        new WorkDeletionService.Guard(
                                version(body, "version"), bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @PostMapping(
            value = {
                "/api/v1/works/{w}/deletion-requests",
                "/api/v1/platform/works/{w}/interventions/deletion-requests"
            },
            consumes = "application/json")
    ResponseEntity<?> request(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "version", "confirmed");
        return created(
                request,
                service.request(
                        actor(request, auth),
                        uuid(w),
                        new WorkDeletionService.Guard(
                                version(body, "version"), bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @GetMapping("/api/v1/works/{w}/deletion-requests/current")
    ResponseEntity<?> current(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        var result = service.current(actor(request, auth), uuid(w));
        return versioned(result, result.revision());
    }

    @PostMapping(
            value = {
                "/api/v1/works/{w}/deletion-requests/{r}/cancel",
                "/api/v1/platform/works/{w}/interventions/deletion-requests/{r}/cancel"
            },
            consumes = "application/json")
    ResponseEntity<?> cancel(
            @PathVariable String w,
            @PathVariable String r,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, platform(request), "version", "requestVersion", "confirmed");
        return response(
                request,
                service.cancel(
                        actor(request, auth),
                        uuid(w),
                        uuid(r),
                        new WorkDeletionService.Cancel(
                                version(body, "version"),
                                version(body, "requestVersion"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, platform(request))));
    }

    @PutMapping(
            value = "/api/v1/platform/works/{w}/deletion-requests/{r}/hold",
            consumes = "application/json")
    ResponseEntity<?> hold(
            @PathVariable String w,
            @PathVariable String r,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, false, "version", "requestVersion", "held", "reason", "confirmed");
        return response(
                request,
                service.hold(
                        actor(request, auth),
                        uuid(w),
                        uuid(r),
                        new WorkDeletionService.Hold(
                                version(body, "version"),
                                version(body, "requestVersion"),
                                bool(body, "held"),
                                text(body, "reason"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request)));
    }
}
