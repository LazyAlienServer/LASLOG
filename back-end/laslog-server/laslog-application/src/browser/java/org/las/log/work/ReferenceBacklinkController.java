package org.las.log.work;

import static org.las.log.api.BrowserRequest.invalid;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.requiredQuery;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserResponse.response;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.reference.ReferenceKey;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@BrowserAuthorityErrors
@RestController
public final class ReferenceBacklinkController {
    private final BrowserSessionAccess sessions;
    private final ReferenceBacklinkPages pages;

    public ReferenceBacklinkController(
            BrowserSessionAccess sessions, ReferenceBacklinkPages pages) {
        this.sessions = sessions;
        this.pages = pages;
    }

    @GetMapping("/api/v1/works/{id}/referenced-by")
    ResponseEntity<?> work(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        return read(ReferenceKey.Kind.WORK, id, request, auth);
    }

    @GetMapping("/api/v1/announcements/{id}/referenced-by")
    ResponseEntity<?> announcement(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        return read(ReferenceKey.Kind.ANNOUNCEMENT, id, request, auth);
    }

    @GetMapping("/api/v1/polls/{id}/referenced-by")
    ResponseEntity<?> poll(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        return read(ReferenceKey.Kind.POLL, id, request, auth);
    }

    @GetMapping("/api/v1/profiles/{id}/referenced-by")
    ResponseEntity<?> user(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        return read(ReferenceKey.Kind.USER, id, request, auth);
    }

    @GetMapping("/api/v1/projects/{id}/referenced-by")
    ResponseEntity<?> project(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        return read(ReferenceKey.Kind.PROJECT, id, request, auth);
    }

    @GetMapping("/api/v1/servers/{id}/referenced-by")
    ResponseEntity<?> server(
            @PathVariable String id, HttpServletRequest request, Authentication auth) {
        return read(ReferenceKey.Kind.SERVER, id, request, auth);
    }

    @GetMapping("/api/v1/projects/{project}/tasks/{id}/referenced-by")
    ResponseEntity<?> task(
            @PathVariable String project,
            @PathVariable String id,
            HttpServletRequest request,
            Authentication auth) {
        queries(request, "cursor");
        return read(ReferenceKey.Kind.TASK, id, uuid(project), request, auth);
    }

    @GetMapping("/api/v1/projects/{project}/progress/stages/{id}/referenced-by")
    ResponseEntity<?> progress(
            @PathVariable String project,
            @PathVariable String id,
            HttpServletRequest request,
            Authentication auth) {
        queries(request, "cursor", "kind");
        var kind = ReferenceKey.fromDirective(requiredQuery(request, "kind"));
        if (kind != ReferenceKey.Kind.STAGE && kind != ReferenceKey.Kind.MILESTONE) invalid();
        return read(kind, id, uuid(project), request, auth);
    }

    private ResponseEntity<?> read(
            ReferenceKey.Kind kind, String id, HttpServletRequest request, Authentication auth) {
        queries(request, "cursor");
        return read(kind, id, null, request, auth);
    }

    private ResponseEntity<?> read(
            ReferenceKey.Kind kind,
            String id,
            UUID project,
            HttpServletRequest request,
            Authentication auth) {
        return response(
                request,
                pages.read(
                        sessions.actor(request, auth),
                        new ReferenceKey(kind, uuid(id)),
                        project,
                        request.getParameter("cursor")));
    }
}
