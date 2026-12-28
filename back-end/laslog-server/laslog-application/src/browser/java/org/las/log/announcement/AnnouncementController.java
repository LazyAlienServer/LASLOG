package org.las.log.announcement;

import static org.las.log.api.BrowserRequest.bool;
import static org.las.log.api.BrowserRequest.decimal;
import static org.las.log.api.BrowserRequest.fields;
import static org.las.log.api.BrowserRequest.header;
import static org.las.log.api.BrowserRequest.ids;
import static org.las.log.api.BrowserRequest.invalid;
import static org.las.log.api.BrowserRequest.isPlatformRoute;
import static org.las.log.api.BrowserRequest.key;
import static org.las.log.api.BrowserRequest.limit;
import static org.las.log.api.BrowserRequest.match;
import static org.las.log.api.BrowserRequest.nullable;
import static org.las.log.api.BrowserRequest.nullableId;
import static org.las.log.api.BrowserRequest.optionalIds;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.requiredQuery;
import static org.las.log.api.BrowserRequest.text;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserRequest.version;
import static org.las.log.api.BrowserResponse.created;
import static org.las.log.api.BrowserResponse.response;
import static org.las.log.api.RequestIdFilter.requestId;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.las.log.api.*;
import org.las.log.api.ContentFileRangeResponse;
import org.las.log.bulletin.BulletinQuery;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.reference.ReferenceTargetRequest;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.OpenedContentFile;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@ContentFileRangeResponse
@BrowserAuthorityErrors
@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class AnnouncementController {
    private final BrowserSessionAccess browserSession;
    private final AnnouncementService service;
    private final AnnouncementFileService files;

    public AnnouncementController(
            AnnouncementService service,
            AnnouncementFileService files,
            BrowserSessionAccess browserSession) {
        this.browserSession = browserSession;
        this.service = service;
        this.files = files;
    }

    @GetMapping("/api/v1/announcements/{id}")
    ResponseEntity<?> detail(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        var data = service.detail(browserSession.actor(r, a), uuid(id));
        String tag = "\"" + ContentCommandChecks.hash(data) + "\"";
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(tag)
                .body(ApiResponse.versioned(data));
    }

    @GetMapping("/api/v1/announcements/{id}/content")
    ResponseEntity<?> content(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "revision", "view");
        var actor = browserSession.actor(r, a);
        var owner = uuid(id);
        var revision = uuid(requiredQuery(r, "revision"));
        return switch (requiredQuery(r, "view")) {
            case "reader" -> response(r, service.readerBody(actor, owner, revision));
            case "author" -> response(r, service.authorBody(actor, owner, revision));
            default ->
                    throw new org.las.log.api.ApiException(
                            org.las.log.api.ApiErrorCode.INVALID_REQUEST);
        };
    }

    @PostMapping(
            value = "/api/v1/announcements/{id}/reference-targets",
            consumes = "application/json")
    ResponseEntity<?> referenceTargets(
            @PathVariable String id,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                service.referenceTargets(
                        browserSession.actor(request, auth),
                        uuid(id),
                        ReferenceTargetRequest.parse(body)));
    }

    @GetMapping("/api/v1/announcements/{id}/publication-mentions")
    ResponseEntity<?> publicationMentions(
            @PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "version");
        return response(
                r,
                service.publicationMentions(
                        browserSession.actor(r, a),
                        uuid(id),
                        decimal(requiredQuery(r, "version"))));
    }

    @GetMapping("/api/v1/announcements/{id}/authority")
    ResponseEntity<?> authority(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(
                r,
                java.util.Map.of(
                        "canManage", service.management(browserSession.actor(r, a), uuid(id))));
    }

    @GetMapping("/api/v1/announcements/{id}/draft")
    ResponseEntity<?> draft(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.draft(browserSession.actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/announcements")
    ResponseEntity<?> list(HttpServletRequest r, Authentication a) {
        queries(r, "scopeKind", "scopeId", "archived", "limit", "cursor", "view");
        String scope = r.getParameter("scopeId");
        String kind = requiredQuery(r, "scopeKind");
        String view = r.getParameter("view");
        if (view != null) {
            if (!view.equals("SERVER_OVERVIEW")
                    || !kind.equals("SERVER")
                    || scope == null
                    || r.getParameterMap().size() != 3)
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            return response(r, service.serverOverview(browserSession.actor(r, a), uuid(scope)));
        }
        return response(
                r,
                service.list(
                        browserSession.actor(r, a),
                        kind,
                        scope == null ? null : uuid(scope),
                        limit(r),
                        r.getParameter("cursor"),
                        "true".equals(r.getParameter("archived"))));
    }

    @GetMapping("/api/v1/announcements/browse")
    ResponseEntity<?> browse(HttpServletRequest r, Authentication a) {
        if ("RELEVANCE".equals(r.getParameter("sort"))) {
            queries(r, "sort", "q", "page", "limit");
            return response(
                    r,
                    service.search(
                            browserSession.actor(r, a),
                            org.las.log.api.text.SearchTerms.require(requiredQuery(r, "q")),
                            NumberedPageParameters.parse(
                                    r.getParameter("page"), r.getParameter("limit"))));
        }
        var query = bulletinQuery(r);
        return response(r, service.center(browserSession.actor(r, a), query, false));
    }

    @GetMapping("/api/v1/announcements/manageable")
    ResponseEntity<?> manageable(HttpServletRequest r, Authentication a) {
        var query = bulletinQuery(r);
        return response(r, service.center(browserSession.actor(r, a), query, true));
    }

    @GetMapping("/api/v1/announcements/creation-scope")
    ResponseEntity<?> creationScope(HttpServletRequest r, Authentication a) {
        queries(r, "scopeKind", "scopeId");
        String scope = r.getParameter("scopeId");
        return response(
                r,
                java.util.Map.of(
                        "canManage",
                        service.creationScope(
                                browserSession.actor(r, a),
                                requiredQuery(r, "scopeKind"),
                                scope == null ? null : uuid(scope))));
    }

    @GetMapping("/api/v1/announcements/{id}/acknowledgements/summary")
    ResponseEntity<?> confirmation(
            @PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.confirmation(browserSession.actor(r, a), uuid(id)));
    }

    @PostMapping(
            value = {"/api/v1/announcements", "/api/v1/platform/announcement-interventions"},
            consumes = "application/json")
    ResponseEntity<?> create(@RequestBody JsonNode b, HttpServletRequest r, Authentication a) {
        queries(r);
        fields(
                b,
                interventionFields(isPlatformRoute(r)),
                "scopeKind",
                "scopeId",
                "title",
                "body",
                "priority",
                "requiresAck",
                "visitorAdmission",
                "expiresAt",
                "confirmed");
        var command =
                new AnnouncementService.Create(
                        text(b, "scopeKind"),
                        nullableId(b, "scopeId"),
                        text(b, "title"),
                        text(b, "body"),
                        text(b, "priority"),
                        bool(b, "requiresAck"),
                        bool(b, "visitorAdmission"),
                        instant(b, "expiresAt"),
                        bool(b, "confirmed"));
        return created(
                r,
                isPlatformRoute(r)
                        ? service.createIntervention(
                                browserSession.actor(r, a),
                                command,
                                key(r),
                                requestId(r),
                                intervention(b))
                        : service.create(
                                browserSession.actor(r, a), command, key(r), requestId(r), null));
    }

    @PostMapping(
            value = {
                "/api/v1/announcements/{id}/commands",
                "/api/v1/platform/announcements/{id}/interventions/commands"
            },
            consumes = "application/json")
    ResponseEntity<?> change(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        var notify =
                optionalIds(
                        b,
                        "notifyMentions",
                        100,
                        interventionFields(isPlatformRoute(r)),
                        "version",
                        "action",
                        "title",
                        "body",
                        "priority",
                        "requiresAck",
                        "visitorAdmission",
                        "expiresAt",
                        "explanation",
                        "notifyAudience",
                        "revisionId",
                        "confirmed");
        var command =
                new AnnouncementService.Change(
                        version(b, "version"),
                        text(b, "action"),
                        nullable(b, "title"),
                        nullable(b, "body"),
                        nullable(b, "priority"),
                        bool(b, "requiresAck"),
                        bool(b, "visitorAdmission"),
                        instant(b, "expiresAt"),
                        nullable(b, "explanation"),
                        bool(b, "notifyAudience"),
                        nullableId(b, "revisionId"),
                        bool(b, "confirmed"),
                        notify);
        return response(
                r,
                isPlatformRoute(r)
                        ? service.intervene(
                                browserSession.actor(r, a),
                                uuid(id),
                                command,
                                match(r),
                                key(r),
                                requestId(r),
                                intervention(b))
                        : service.change(
                                browserSession.actor(r, a),
                                uuid(id),
                                command,
                                match(r),
                                key(r),
                                requestId(r),
                                null));
    }

    @PostMapping(
            value = "/api/v1/announcements/{id}/acknowledgements",
            consumes = "application/json")
    ResponseEntity<?> ack(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(b, "revisionId", "confirmed");
        return response(
                r,
                service.acknowledge(
                        browserSession.actor(r, a),
                        uuid(id),
                        uuid(text(b, "revisionId")),
                        bool(b, "confirmed"),
                        key(r),
                        requestId(r)));
    }

    @PutMapping(
            value = {
                "/api/v1/announcements/{id}/pin",
                "/api/v1/platform/announcements/{id}/interventions/pin"
            },
            consumes = "application/json")
    ResponseEntity<?> pin(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(b, interventionFields(isPlatformRoute(r)), "version", "position", "confirmed");
        ContentCommandChecks.confirmed(bool(b, "confirmed"));
        String position = nullable(b, "position");
        Integer target = position == null ? null : Math.toIntExact(decimal(position));
        return response(
                r,
                isPlatformRoute(r)
                        ? service.pinIntervention(
                                browserSession.actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                target,
                                match(r),
                                key(r),
                                requestId(r),
                                intervention(b))
                        : service.pin(
                                browserSession.actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                target,
                                match(r),
                                key(r),
                                requestId(r),
                                null));
    }

    @GetMapping("/api/v1/me/announcement-operations/{id}")
    ResponseEntity<?> operation(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.operation(browserSession.actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/me/announcement-operations/by-key")
    ResponseEntity<?> operation(HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.byKey(browserSession.actor(r, a), key(r)));
    }

    @GetMapping("/api/v1/announcements/{id}/acknowledgements/self")
    ResponseEntity<?> ownAck(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.ownAck(browserSession.actor(r, a), uuid(id)));
    }

    @DeleteMapping(
            value = {
                "/api/v1/announcements/{id}/draft",
                "/api/v1/platform/announcements/{id}/interventions/draft"
            },
            consumes = "application/json")
    ResponseEntity<?> deleteDraft(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(b, interventionFields(isPlatformRoute(r)), "version", "confirmed");
        ContentCommandChecks.confirmed(bool(b, "confirmed"));
        return response(
                r,
                isPlatformRoute(r)
                        ? service.deleteDraftIntervention(
                                browserSession.actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                match(r),
                                key(r),
                                requestId(r),
                                intervention(b))
                        : service.deleteDraft(
                                browserSession.actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                match(r),
                                key(r),
                                requestId(r)));
    }

    @PutMapping(
            value = {
                "/api/v1/announcements/{id}/draft/files",
                "/api/v1/platform/announcements/{id}/interventions/draft/files"
            },
            consumes = "application/json")
    ResponseEntity<?> draftFiles(
            @PathVariable String id,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(b, interventionFields(isPlatformRoute(r)), "version", "fileIds", "confirmed");
        ContentCommandChecks.confirmed(bool(b, "confirmed"));
        return response(
                r,
                isPlatformRoute(r)
                        ? service.draftFilesIntervention(
                                browserSession.actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                ids(b, "fileIds"),
                                match(r),
                                key(r),
                                requestId(r),
                                intervention(b))
                        : service.draftFiles(
                                browserSession.actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                ids(b, "fileIds"),
                                match(r),
                                key(r),
                                requestId(r)));
    }

    @GetMapping("/api/v1/announcements/{id}/acknowledgements")
    ResponseEntity<?> acknowledgements(
            @PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "limit", "cursor");
        return response(
                r,
                service.acknowledgements(
                        browserSession.actor(r, a), uuid(id), limit(r), r.getParameter("cursor")));
    }

    @GetMapping("/api/v1/announcements/{id}/files")
    ResponseEntity<?> files(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "draft");
        return response(
                r,
                files.list(
                        browserSession.actor(r, a),
                        uuid(id),
                        "true".equals(r.getParameter("draft"))));
    }

    @PostMapping({
        "/api/v1/announcements/{id}/files",
        "/api/v1/platform/announcements/{id}/interventions/files"
    })
    ResponseEntity<?> upload(@PathVariable String id, HttpServletRequest r, Authentication a)
            throws java.io.IOException {
        if (isPlatformRoute(r))
            queries(r, "fileName", "mediaType", "size", "confirmed", "context", "reason");
        else queries(r, "fileName", "mediaType", "size", "confirmed");
        if (!"application/octet-stream".equals(r.getContentType())
                || !"true".equals(requiredQuery(r, "confirmed"))) invalid();
        long size = decimal(requiredQuery(r, "size"));
        String length = header(r, "Content-Length", false);
        if (length != null && decimal(length) != size) invalid();
        return created(
                r,
                isPlatformRoute(r)
                        ? files.uploadIntervention(
                                browserSession.actor(r, a),
                                uuid(id),
                                requiredQuery(r, "fileName"),
                                requiredQuery(r, "mediaType"),
                                size,
                                r.getInputStream(),
                                key(r),
                                requestId(r),
                                new org.las.log.project.ProjectAuthority.InterventionContext(
                                        requiredQuery(r, "context"), requiredQuery(r, "reason")))
                        : files.upload(
                                browserSession.actor(r, a),
                                uuid(id),
                                requiredQuery(r, "fileName"),
                                requiredQuery(r, "mediaType"),
                                size,
                                r.getInputStream(),
                                key(r),
                                requestId(r)));
    }

    @GetMapping("/api/v1/announcements/{id}/files/{f}/content")
    ResponseEntity<?> content(
            @PathVariable String id,
            @PathVariable String f,
            HttpServletRequest r,
            Authentication a) {
        queries(r, "variant");
        var scope = ContentFileReadScope.current(r);
        var opened =
                files.open(
                        browserSession.actor(r, a),
                        uuid(id),
                        uuid(f),
                        ContentFileStore.Variant.parse(r.getParameter("variant")),
                        scope);
        String tag = "\"" + opened.sha256() + "\"";
        String range = header(r, "If-Range", false);
        if (range != null && !range.equals(tag)) scope.suppressRange(true);
        BinaryResponse.handoff(r);
        return ResponseEntity.ok().headers(fileHeaders(opened)).body(opened.resource());
    }

    @RequestMapping(
            value = "/api/v1/announcements/{id}/files/{f}/content",
            method = RequestMethod.HEAD)
    ResponseEntity<?> head(
            @PathVariable String id,
            @PathVariable String f,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        var opened =
                files.open(
                        browserSession.actor(r, a),
                        uuid(id),
                        uuid(f),
                        null,
                        ContentFileReadScope.current(r));
        var h = fileHeaders(opened);
        h.setContentLength(opened.size());
        BinaryResponse.handoff(r);
        return ResponseEntity.ok().headers(h).build();
    }

    private static HttpHeaders fileHeaders(OpenedContentFile f) {
        var h = new HttpHeaders();
        h.setCacheControl("no-store");
        h.set("X-Content-Type-Options", "nosniff");
        h.setETag("\"" + f.sha256() + "\"");
        h.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        h.setContentType(MediaType.parseMediaType(f.mediaType()));
        if (f.animatedSource()) h.set("X-Image-Animated", "true");
        h.setContentDisposition(
                ContentDisposition.builder(f.mode() == ReadMode.INLINE ? "inline" : "attachment")
                        .filename(f.name(), java.nio.charset.StandardCharsets.UTF_8)
                        .build());
        return h;
    }

    private static Instant instant(JsonNode b, String field) {
        String value = nullable(b, field);
        try {
            return value == null ? null : Instant.parse(value);
        } catch (java.time.DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static BulletinQuery bulletinQuery(HttpServletRequest request) {
        queries(
                request,
                "scopeKind",
                "scopeId",
                "q",
                "sort",
                "archived",
                "state",
                "priority",
                "page",
                "limit");
        String id = request.getParameter("scopeId");
        String archived = request.getParameter("archived");
        if (archived != null && !archived.equals("true") && !archived.equals("false")) invalid();
        return new BulletinQuery(
                request.getParameter("scopeKind"),
                id == null ? null : uuid(id),
                request.getParameter("q"),
                request.getParameter("sort"),
                "true".equals(archived),
                request.getParameter("state"),
                request.getParameter("priority"),
                NumberedPageParameters.parse(
                        request.getParameter("page"), request.getParameter("limit")));
    }

    private static List<String> interventionFields(boolean intervention) {
        return intervention ? List.of("context", "reason") : List.of();
    }

    private static InterventionContext intervention(JsonNode body) {
        return new InterventionContext(text(body, "context"), text(body, "reason"));
    }
}
