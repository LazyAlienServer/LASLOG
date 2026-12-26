package org.las.log.announcement;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import org.las.log.api.*;
import org.las.log.api.ContentFileRangeResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.las.log.storage.OpenedContentFile;
import org.las.log.work.*;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@ContentFileRangeResponse
@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class AnnouncementController extends WorkHttp {
    private final AnnouncementService service;
    private final AnnouncementFileService files;

    public AnnouncementController(
            AnnouncementService service,
            AnnouncementFileService files,
            BrowserSessionAccess browserSession) {
        super(browserSession);
        this.service = service;
        this.files = files;
    }

    @GetMapping("/api/v1/announcements/{id}")
    ResponseEntity<?> detail(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        var data = service.detail(actor(r, a), uuid(id));
        String tag = "\"" + ContentCommandChecks.hash(data) + "\"";
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(tag)
                .body(ApiResponse.versioned(data));
    }

    @GetMapping("/api/v1/announcements/{id}/content")
    ResponseEntity<?> content(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "revision", "view");
        var actor = actor(r, a);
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
                service.referenceTargets(actor(request, auth), uuid(id), referenceKeys(body)));
    }

    @GetMapping("/api/v1/announcements/{id}/publication-mentions")
    ResponseEntity<?> publicationMentions(
            @PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "version");
        return response(
                r,
                service.publicationMentions(
                        actor(r, a), uuid(id), decimal(requiredQuery(r, "version"))));
    }

    @GetMapping("/api/v1/announcements/{id}/authority")
    ResponseEntity<?> authority(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(
                r, java.util.Map.of("canManage", service.management(actor(r, a), uuid(id))));
    }

    @GetMapping("/api/v1/announcements/{id}/draft")
    ResponseEntity<?> draft(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.draft(actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/announcements")
    ResponseEntity<?> list(HttpServletRequest r, Authentication a) {
        queries(r, "scopeKind", "scopeId", "archived", "limit", "cursor", "view");
        String scope = query(r, "scopeId");
        String kind = requiredQuery(r, "scopeKind");
        String view = query(r, "view");
        if (view != null) {
            if (!view.equals("SERVER_OVERVIEW")
                    || !kind.equals("SERVER")
                    || scope == null
                    || r.getParameterMap().size() != 3)
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            return response(r, service.serverOverview(actor(r, a), uuid(scope)));
        }
        return response(
                r,
                service.list(
                        actor(r, a),
                        kind,
                        scope == null ? null : uuid(scope),
                        limit(r),
                        query(r, "cursor"),
                        "true".equals(query(r, "archived"))));
    }

    @GetMapping("/api/v1/announcements/browse")
    ResponseEntity<?> browse(HttpServletRequest r, Authentication a) {
        if ("RELEVANCE".equals(query(r, "sort"))) {
            queries(r, "sort", "q", "page", "limit");
            return response(
                    r,
                    service.search(
                            actor(r, a),
                            org.las.log.api.text.SearchTerms.require(requiredQuery(r, "q")),
                            NumberedPageParameters.parse(query(r, "page"), query(r, "limit"))));
        }
        var query = bulletinQuery(r, true);
        return response(r, service.center(actor(r, a), query, false));
    }

    @GetMapping("/api/v1/announcements/manageable")
    ResponseEntity<?> manageable(HttpServletRequest r, Authentication a) {
        var query = bulletinQuery(r, true);
        return response(r, service.center(actor(r, a), query, true));
    }

    @GetMapping("/api/v1/announcements/creation-scope")
    ResponseEntity<?> creationScope(HttpServletRequest r, Authentication a) {
        queries(r, "scopeKind", "scopeId");
        String scope = query(r, "scopeId");
        return response(
                r,
                java.util.Map.of(
                        "canManage",
                        service.creationScope(
                                actor(r, a),
                                requiredQuery(r, "scopeKind"),
                                scope == null ? null : uuid(scope))));
    }

    @GetMapping("/api/v1/announcements/{id}/acknowledgements/summary")
    ResponseEntity<?> confirmation(
            @PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.confirmation(actor(r, a), uuid(id)));
    }

    @PostMapping(
            value = {"/api/v1/announcements", "/api/v1/platform/announcement-interventions"},
            consumes = "application/json")
    ResponseEntity<?> create(@RequestBody JsonNode b, HttpServletRequest r, Authentication a) {
        queries(r);
        fields(
                b,
                platform(r),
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
                platform(r)
                        ? service.createIntervention(
                                actor(r, a), command, key(r), requestId(r), intervention(b, true))
                        : service.create(actor(r, a), command, key(r), requestId(r), null));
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
                        platform(r),
                        "notifyMentions",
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
                platform(r)
                        ? service.intervene(
                                actor(r, a),
                                uuid(id),
                                command,
                                match(r),
                                key(r),
                                requestId(r),
                                intervention(b, true))
                        : service.change(
                                actor(r, a),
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
        fields(b, false, "revisionId", "confirmed");
        return response(
                r,
                service.acknowledge(
                        actor(r, a),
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
        fields(b, platform(r), "version", "position", "confirmed");
        ContentCommandChecks.confirmed(bool(b, "confirmed"));
        String position = nullable(b, "position");
        Integer target = position == null ? null : Math.toIntExact(decimal(position));
        return response(
                r,
                platform(r)
                        ? service.pinIntervention(
                                actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                target,
                                match(r),
                                key(r),
                                requestId(r),
                                intervention(b, true))
                        : service.pin(
                                actor(r, a),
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
        return response(r, service.operation(actor(r, a), uuid(id)));
    }

    @GetMapping("/api/v1/me/announcement-operations/by-key")
    ResponseEntity<?> operation(HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.byKey(actor(r, a), key(r)));
    }

    @GetMapping("/api/v1/announcements/{id}/acknowledgements/self")
    ResponseEntity<?> ownAck(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, service.ownAck(actor(r, a), uuid(id)));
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
        fields(b, platform(r), "version", "confirmed");
        ContentCommandChecks.confirmed(bool(b, "confirmed"));
        return response(
                r,
                platform(r)
                        ? service.deleteDraftIntervention(
                                actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                match(r),
                                key(r),
                                requestId(r),
                                intervention(b, true))
                        : service.deleteDraft(
                                actor(r, a),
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
        fields(b, platform(r), "version", "fileIds", "confirmed");
        ContentCommandChecks.confirmed(bool(b, "confirmed"));
        return response(
                r,
                platform(r)
                        ? service.draftFilesIntervention(
                                actor(r, a),
                                uuid(id),
                                version(b, "version"),
                                ids(b, "fileIds"),
                                match(r),
                                key(r),
                                requestId(r),
                                intervention(b, true))
                        : service.draftFiles(
                                actor(r, a),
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
                r, service.acknowledgements(actor(r, a), uuid(id), limit(r), query(r, "cursor")));
    }

    @GetMapping("/api/v1/announcements/{id}/files")
    ResponseEntity<?> files(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r, "draft");
        return response(r, files.list(actor(r, a), uuid(id), "true".equals(query(r, "draft"))));
    }

    @PostMapping({
        "/api/v1/announcements/{id}/files",
        "/api/v1/platform/announcements/{id}/interventions/files"
    })
    ResponseEntity<?> upload(@PathVariable String id, HttpServletRequest r, Authentication a)
            throws java.io.IOException {
        if (platform(r))
            queries(r, "fileName", "mediaType", "size", "confirmed", "context", "reason");
        else queries(r, "fileName", "mediaType", "size", "confirmed");
        if (!"application/octet-stream".equals(r.getContentType())
                || !"true".equals(requiredQuery(r, "confirmed"))) invalid();
        long size = decimal(requiredQuery(r, "size"));
        String length = header(r, "Content-Length", false);
        if (length != null && decimal(length) != size) invalid();
        return created(
                r,
                platform(r)
                        ? files.uploadIntervention(
                                actor(r, a),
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
                                actor(r, a),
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
                        actor(r, a),
                        uuid(id),
                        uuid(f),
                        ContentFileStore.Variant.parse(query(r, "variant")),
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
        var opened = files.open(actor(r, a), uuid(id), uuid(f), null, ContentFileReadScope.current(r));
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
                ContentDisposition.builder(
                                f.mode() == ReadMode.INLINE
                                        ? "inline"
                                        : "attachment")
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
}
