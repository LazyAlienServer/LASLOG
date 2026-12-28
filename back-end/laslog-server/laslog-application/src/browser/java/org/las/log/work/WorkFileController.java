package org.las.log.work;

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
import static org.las.log.api.BrowserRequest.nullableId;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.requiredQuery;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserRequest.version;
import static org.las.log.api.BrowserResponse.created;
import static org.las.log.api.BrowserResponse.response;
import static org.las.log.api.BrowserResponse.versioned;
import static org.las.log.api.RequestIdFilter.requestId;
import static org.las.log.work.WorkInterventionRequest.intervention;
import static org.las.log.work.WorkInterventionRequest.interventionFields;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.las.log.api.BinaryResponse;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.api.ContentFileRangeResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.storage.ContentFileReadScope;
import org.las.log.storage.ContentFileStore;
import org.las.log.storage.OpenedContentFile;
import org.las.log.storage.OpenedContentFile.ReadMode;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@ContentFileRangeResponse
@BrowserAuthorityErrors
@RestController
public final class WorkFileController {
    private final BrowserSessionAccess browserSession;
    private final WorkFileService service;

    public WorkFileController(WorkFileService service, BrowserSessionAccess browserSession) {
        this.browserSession = browserSession;
        this.service = service;
    }

    @GetMapping("/api/v1/works/{w}/files")
    ResponseEntity<?> list(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request, "view", "purpose", "usage", "limit", "cursor");
        return response(
                request,
                service.list(
                        browserSession.actor(request, auth),
                        uuid(w),
                        new WorkFileService.FileQuery(
                                request.getParameter("view"),
                                request.getParameter("purpose"),
                                request.getParameter("usage"),
                                limit(request),
                                request.getParameter("cursor"))));
    }

    @GetMapping("/api/v1/works/{w}/files/summary")
    ResponseEntity<?> summary(
            @PathVariable String w, HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(request, service.summary(browserSession.actor(request, auth), uuid(w)));
    }

    @GetMapping("/api/v1/works/{w}/files/{f}")
    ResponseEntity<?> detail(
            @PathVariable String w,
            @PathVariable String f,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        var result = service.detail(browserSession.actor(request, auth), uuid(w), uuid(f));
        return versioned(result.value(), Long.toString(result.version()));
    }

    @PostMapping(
            value = {"/api/v1/works/{w}/files", "/api/v1/platform/works/{w}/interventions/files"})
    ResponseEntity<?> upload(
            @PathVariable String w, HttpServletRequest request, Authentication auth)
            throws IOException {
        try {
            var media =
                    MediaType.parseMediaType(
                            request.getContentType() == null ? "" : request.getContentType());
            if (!media.getType().equals("application")
                    || !media.getSubtype().equals("octet-stream"))
                throw new org.las.log.api.ApiException(
                        org.las.log.api.ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
        } catch (InvalidMediaTypeException invalid) {
            throw new org.las.log.api.ApiException(
                    org.las.log.api.ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
        }
        if (isPlatformRoute(request))
            queries(request, "fileName", "size", "confirmed", "context", "reason");
        else queries(request, "fileName", "size", "confirmed");
        if (!"true".equals(requiredQuery(request, "confirmed"))) invalid();
        long size = decimal(requiredQuery(request, "size"));
        String length = header(request, "Content-Length", false);
        if (length != null && decimal(length) != size) invalid();
        InterventionContext intervention =
                isPlatformRoute(request)
                        ? new InterventionContext(
                                requiredQuery(request, "context"), requiredQuery(request, "reason"))
                        : null;
        return created(
                request,
                service.upload(
                        browserSession.actor(request, auth),
                        uuid(w),
                        new WorkFileService.Upload(requiredQuery(request, "fileName"), size),
                        request.getInputStream(),
                        key(request),
                        requestId(request),
                        intervention));
    }

    @PostMapping(
            value = {
                "/api/v1/works/{w}/file-uses",
                "/api/v1/platform/works/{w}/interventions/file-uses"
            },
            consumes = "application/json")
    ResponseEntity<?> uses(
            @PathVariable String w,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(
                body,
                interventionFields(isPlatformRoute(request)),
                "version",
                "addDownloadFileIds",
                "removeDownloadFileIds",
                "coverFileId",
                "confirmed");
        return response(
                request,
                service.uses(
                        browserSession.actor(request, auth),
                        uuid(w),
                        new WorkFileService.UseChanges(
                                version(body, "version"),
                                ids(body, "addDownloadFileIds"),
                                ids(body, "removeDownloadFileIds"),
                                nullableId(body, "coverFileId"),
                                bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, isPlatformRoute(request))));
    }

    @DeleteMapping(
            value = {
                "/api/v1/works/{w}/files/{f}",
                "/api/v1/platform/works/{w}/interventions/files/{f}"
            },
            consumes = "application/json")
    ResponseEntity<?> delete(
            @PathVariable String w,
            @PathVariable String f,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, interventionFields(isPlatformRoute(request)), "filesVersion", "confirmed");
        return response(
                request,
                service.delete(
                        browserSession.actor(request, auth),
                        uuid(w),
                        uuid(f),
                        new WorkFileService.Delete(
                                version(body, "filesVersion"), bool(body, "confirmed")),
                        match(request),
                        key(request),
                        requestId(request),
                        intervention(body, isPlatformRoute(request))));
    }

    @GetMapping("/api/v1/works/{w}/files/{f}/content")
    ResponseEntity<Resource> content(
            @PathVariable String w,
            @PathVariable String f,
            HttpServletRequest request,
            Authentication auth) {
        var opened = open(w, f, request, auth, true);
        var scope = ContentFileReadScope.current(request);
        String etag = etag(opened);
        String ifRange = header(request, "If-Range", false);
        if (ifRange != null && !ifRange.equals(etag)) scope.suppressRange(true);
        BinaryResponse.handoff(request);
        return ResponseEntity.ok().headers(headers(opened, request)).body(opened.resource());
    }

    @RequestMapping(value = "/api/v1/works/{w}/files/{f}/content", method = RequestMethod.HEAD)
    ResponseEntity<Void> head(
            @PathVariable String w,
            @PathVariable String f,
            HttpServletRequest request,
            Authentication auth) {
        var opened = open(w, f, request, auth, false);
        var headers = headers(opened, request);
        headers.setContentLength(opened.size());
        BinaryResponse.handoff(request);
        return ResponseEntity.ok().headers(headers).build();
    }

    private OpenedContentFile open(
            String work,
            String file,
            HttpServletRequest request,
            Authentication auth,
            boolean get) {
        if (get) queries(request, "disposition", "variant", "purpose");
        else queries(request, "disposition");
        var variant = get ? ContentFileStore.Variant.parse(request.getParameter("variant")) : null;
        String disposition = request.getParameter("disposition");
        if (disposition != null
                && !disposition.equals("attachment")
                && !disposition.equals("inline")) invalid();
        if (variant != null && "attachment".equals(disposition)) invalid();
        String purpose = request.getParameter("purpose");
        if (purpose != null
                && (!purpose.equals("DOWNLOAD_ATTACHMENT") || !"attachment".equals(disposition)))
            invalid();
        return service.open(
                browserSession.actor(request, auth),
                uuid(work),
                uuid(file),
                variant != null || "inline".equals(disposition)
                        ? ReadMode.INLINE
                        : purpose != null ? ReadMode.DOWNLOAD_ATTACHMENT : ReadMode.ATTACHMENT,
                variant,
                ContentFileReadScope.current(request));
    }

    private static String etag(OpenedContentFile file) {
        return "\"" + file.sha256() + "\"";
    }

    private static HttpHeaders headers(OpenedContentFile file, HttpServletRequest request) {
        var headers = new HttpHeaders();
        headers.setCacheControl("no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("X-Request-Id", requestId(request));
        headers.setETag(etag(file));
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        headers.setContentType(MediaType.parseMediaType(file.mediaType()));
        if (file.animatedSource()) headers.set("X-Image-Animated", "true");
        headers.setContentDisposition(
                ContentDisposition.builder(file.mode() == ReadMode.INLINE ? "inline" : "attachment")
                        .filename(file.name(), StandardCharsets.UTF_8)
                        .build());
        return headers;
    }
}
