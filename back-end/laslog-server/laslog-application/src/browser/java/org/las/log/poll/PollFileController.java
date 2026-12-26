package org.las.log.poll;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.BinaryResponse;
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

@ContentFileRangeResponse
@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class PollFileController extends WorkHttp {
    private final PollFileService files;

    public PollFileController(PollFileService files, BrowserSessionAccess browserSession) {
        super(browserSession);
        this.files = files;
    }

    @GetMapping("/api/v1/polls/{id}/files")
    ResponseEntity<?> list(@PathVariable String id, HttpServletRequest r, Authentication a) {
        queries(r);
        return response(r, files.list(actor(r, a), uuid(id)));
    }

    @PostMapping(
            value = {"/api/v1/polls/{id}/files", "/api/v1/platform/polls/{id}/interventions/files"})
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
        var context =
                platform(r)
                        ? new org.las.log.project.ProjectAuthority.InterventionContext(
                                requiredQuery(r, "context"), requiredQuery(r, "reason"))
                        : null;
        return created(
                r,
                files.upload(
                        actor(r, a),
                        uuid(id),
                        requiredQuery(r, "fileName"),
                        requiredQuery(r, "mediaType"),
                        size,
                        r.getInputStream(),
                        key(r),
                        requestId(r),
                        context));
    }

    @GetMapping("/api/v1/polls/{id}/files/{file}/content")
    ResponseEntity<?> content(
            @PathVariable String id,
            @PathVariable String file,
            HttpServletRequest r,
            Authentication a) {
        queries(r, "variant");
        var scope = ContentFileReadScope.current(r);
        var opened =
                files.open(
                        actor(r, a),
                        uuid(id),
                        uuid(file),
                        ContentFileStore.Variant.parse(query(r, "variant")),
                        scope);
        String tag = "\"" + opened.sha256() + "\"";
        String range = header(r, "If-Range", false);
        if (range != null && !range.equals(tag)) scope.suppressRange(true);
        BinaryResponse.handoff(r);
        return ResponseEntity.ok().headers(headers(opened)).body(opened.resource());
    }

    @RequestMapping(value = "/api/v1/polls/{id}/files/{file}/content", method = RequestMethod.HEAD)
    ResponseEntity<?> head(
            @PathVariable String id,
            @PathVariable String file,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        var opened =
                files.open(actor(r, a), uuid(id), uuid(file), null, ContentFileReadScope.current(r));
        var headers = headers(opened);
        headers.setContentLength(opened.size());
        BinaryResponse.handoff(r);
        return ResponseEntity.ok().headers(headers).build();
    }

    @DeleteMapping(
            value = {
                "/api/v1/polls/{id}/files/{file}",
                "/api/v1/platform/polls/{id}/interventions/files/{file}"
            },
            consumes = "application/json")
    ResponseEntity<?> delete(
            @PathVariable String id,
            @PathVariable String file,
            @RequestBody tools.jackson.databind.JsonNode body,
            HttpServletRequest r,
            Authentication a) {
        queries(r);
        fields(body, platform(r), "version", "confirmed");
        return response(
                r,
                files.delete(
                        actor(r, a),
                        uuid(id),
                        uuid(file),
                        version(body, "version"),
                        match(r),
                        bool(body, "confirmed"),
                        key(r),
                        requestId(r),
                        intervention(body, platform(r))));
    }

    private static HttpHeaders headers(OpenedContentFile file) {
        var h = new HttpHeaders();
        h.setCacheControl("no-store");
        h.set("X-Content-Type-Options", "nosniff");
        h.setETag("\"" + file.sha256() + "\"");
        h.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        h.setContentType(MediaType.parseMediaType(file.mediaType()));
        if (file.animatedSource()) h.set("X-Image-Animated", "true");
        h.setContentDisposition(
                ContentDisposition.builder(
                                file.mode() == ReadMode.INLINE
                                        ? "inline"
                                        : "attachment")
                        .filename(file.name(), java.nio.charset.StandardCharsets.UTF_8)
                        .build());
        return h;
    }
}
