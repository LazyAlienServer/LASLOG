package org.las.log.work;

import static org.las.log.api.BrowserRequest.bool;
import static org.las.log.api.BrowserRequest.decimal;
import static org.las.log.api.BrowserRequest.fields;
import static org.las.log.api.BrowserRequest.header;
import static org.las.log.api.BrowserRequest.invalid;
import static org.las.log.api.BrowserRequest.key;
import static org.las.log.api.BrowserRequest.match;
import static org.las.log.api.BrowserRequest.nullable;
import static org.las.log.api.BrowserRequest.nullableId;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.requiredQuery;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserRequest.version;
import static org.las.log.api.BrowserResponse.created;
import static org.las.log.api.BrowserResponse.response;
import static org.las.log.api.BrowserResponse.versioned;
import static org.las.log.api.RequestIdFilter.requestId;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.las.log.api.*;
import org.las.log.api.ContentFileRangeResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectMediaDocuments.Key;
import org.las.log.project.ProjectMediaDocuments.Kind;
import org.las.log.project.ProjectMediaService;
import org.las.log.project.ProjectMediaService.Purpose;
import org.las.log.project.ProjectProfileService.Guard;
import org.las.log.project.ProjectTaskMedia;
import org.las.log.storage.ContentFileStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@ContentFileRangeResponse
@BrowserAuthorityErrors
@RestController
@RequestMapping("/api/v1/projects/{project}/media")
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class ProjectMediaController {
    private final BrowserSessionAccess browser;
    private final ProjectMediaService projects;
    private final ProjectTaskMedia tasks;
    private final ProjectMediaTransfers transfers;

    public ProjectMediaController(
            ProjectMediaService projects,
            ProjectTaskMedia tasks,
            ContentFileStore store,
            BrowserSessionAccess browser) {
        this.browser = browser;
        this.projects = projects;
        this.tasks = tasks;
        transfers = new ProjectMediaTransfers(store);
    }

    @GetMapping
    ResponseEntity<?> media(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        queries(request);
        var value = projects.read(browser.actor(request, auth), uuid(project));
        return versioned(value, value.version());
    }

    @GetMapping("/authority")
    ResponseEntity<?> authority(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        queries(request);
        return response(
                request, projects.editAuthority(browser.actor(request, auth), uuid(project)));
    }

    @GetMapping("/{purpose}/uploads")
    ResponseEntity<?> budget(
            @PathVariable String project,
            @PathVariable String purpose,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                projects.capacity(browser.actor(request, auth), uuid(project), purpose(purpose)));
    }

    @GetMapping("/{kind}/{document}/uploads")
    ResponseEntity<?> documentBudget(
            @PathVariable String project,
            @PathVariable String kind,
            @PathVariable String document,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                tasks.capacity(browser.actor(request, auth), document(project, kind, document)));
    }

    @GetMapping("/{kind}/{document}/uploads/{upload}")
    ResponseEntity<?> documentUploaded(
            @PathVariable String project,
            @PathVariable String kind,
            @PathVariable String document,
            @PathVariable String upload,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                tasks.uploaded(
                        browser.actor(request, auth),
                        document(project, kind, document),
                        uuid(upload)));
    }

    @PostMapping(value = "/{kind}/{document}/uploads", consumes = "application/octet-stream")
    ResponseEntity<?> documentUpload(
            @PathVariable String project,
            @PathVariable String kind,
            @PathVariable String document,
            HttpServletRequest request,
            Authentication auth)
            throws IOException {
        long size = uploadSize(request);
        return created(
                request,
                tasks.upload(
                        browser.actor(request, auth),
                        document(project, kind, document),
                        match(request),
                        uuid(key(request)),
                        size,
                        request.getInputStream()));
    }

    @GetMapping("/{purpose}/uploads/{upload}")
    ResponseEntity<?> uploaded(
            @PathVariable String project,
            @PathVariable String purpose,
            @PathVariable String upload,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        return response(
                request,
                projects.uploaded(
                        browser.actor(request, auth),
                        uuid(project),
                        purpose(purpose),
                        uuid(upload)));
    }

    @PostMapping(value = "/{purpose}/uploads", consumes = "application/octet-stream")
    ResponseEntity<?> upload(
            @PathVariable String project,
            @PathVariable String purpose,
            HttpServletRequest request,
            Authentication auth)
            throws IOException {
        long size = uploadSize(request);
        return created(
                request,
                projects.upload(
                        browser.actor(request, auth),
                        uuid(project),
                        purpose(purpose),
                        uuid(key(request)),
                        size,
                        request.getInputStream()));
    }

    @GetMapping("/description")
    ResponseEntity<?> descriptionBody(
            @PathVariable String project, HttpServletRequest request, Authentication auth) {
        queries(request, "view");
        String view = requiredQuery(request, "view");
        if (!"reader".equals(view) && !"author".equals(view)) invalid();
        return response(
                request,
                projects.descriptionBody(
                        browser.actor(request, auth), uuid(project), "author".equals(view)));
    }

    @PutMapping(value = "/description", consumes = "application/json")
    ResponseEntity<?> description(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, "markdown", "managementVersion", "ownerSetVersion", "confirmed");
        return response(
                request,
                projects.describe(
                        browser.actor(request, auth),
                        uuid(project),
                        nullable(body, "markdown"),
                        guard(body),
                        match(request),
                        key(request),
                        requestId(request)));
    }

    @PutMapping(value = "/cover", consumes = "application/json")
    ResponseEntity<?> cover(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, "imageId", "managementVersion", "ownerSetVersion", "confirmed");
        return response(
                request,
                projects.cover(
                        browser.actor(request, auth),
                        uuid(project),
                        nullableId(body, "imageId"),
                        guard(body),
                        match(request),
                        key(request),
                        requestId(request)));
    }

    @RequestMapping(
            value = "/{purpose}/{image}/content",
            method = {RequestMethod.GET, RequestMethod.HEAD})
    ResponseEntity<?> content(
            @PathVariable String project,
            @PathVariable String purpose,
            @PathVariable String image,
            HttpServletRequest request,
            Authentication auth) {
        var caller = browser.actor(request, auth);
        var owner = uuid(project);
        var file = uuid(image);
        var kind = purpose(purpose);
        return content(request, use -> projects.readImage(caller, owner, kind, file, use));
    }

    @RequestMapping(
            value = "/{kind}/{document}/{image}/content",
            method = {RequestMethod.GET, RequestMethod.HEAD})
    ResponseEntity<?> documentContent(
            @PathVariable String project,
            @PathVariable String kind,
            @PathVariable String document,
            @PathVariable String image,
            HttpServletRequest request,
            Authentication auth) {
        var caller = browser.actor(request, auth);
        var key = document(project, kind, document);
        var file = uuid(image);
        return content(request, use -> tasks.readImage(caller, key, file, use));
    }

    @GetMapping("/cover/{image}/thumbnail")
    ResponseEntity<?> coverThumbnail(
            @PathVariable String project,
            @PathVariable String image,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        var caller = browser.actor(request, auth);
        var id = uuid(project);
        var cover = uuid(image);
        return transfers.thumbnail(
                request, use -> projects.readImage(caller, id, Purpose.COVER, cover, use));
    }

    private ResponseEntity<?> content(
            HttpServletRequest request, ProjectMediaTransfers.Reader reader) {
        boolean head = "HEAD".equals(request.getMethod());
        if (head) queries(request, "disposition");
        else queries(request, "disposition", "variant");
        var disposition = request.getParameter("disposition");
        var variant = ContentFileStore.Variant.parse(request.getParameter("variant"));
        if (disposition != null
                        && !"inline".equals(disposition)
                        && !"attachment".equals(disposition)
                || variant != null && "attachment".equals(disposition)) invalid();
        return transfers.response(
                request, reader, variant, head, "attachment".equals(disposition), false);
    }

    private static long uploadSize(HttpServletRequest request) {
        queries(request, "confirmed", "size");
        if (!"true".equals(requiredQuery(request, "confirmed"))) invalid();
        long size = decimal(requiredQuery(request, "size"));
        String length = header(request, "Content-Length", false);
        if (length != null && decimal(length) != size) invalid();
        return size;
    }

    private static Key document(String project, String kind, String document) {
        var purpose =
                switch (kind) {
                    case "task" -> Kind.TASK;
                    case "task-completion" -> Kind.TASK_COMPLETION;
                    case "stage" -> Kind.STAGE;
                    case "milestone" -> Kind.MILESTONE;
                    default -> throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
                };
        return new Key(uuid(project), purpose, uuid(document));
    }

    private static Guard guard(JsonNode body) {
        return new Guard(
                version(body, "managementVersion"),
                version(body, "ownerSetVersion"),
                bool(body, "confirmed"));
    }

    private static Purpose purpose(String value) {
        return switch (value) {
            case "cover" -> Purpose.COVER;
            case "description" -> Purpose.DESCRIPTION;
            default -> throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        };
    }
}
