package org.las.log.work;

import static org.las.log.api.BrowserRequest.bool;
import static org.las.log.api.BrowserRequest.decimal;
import static org.las.log.api.BrowserRequest.fields;
import static org.las.log.api.BrowserRequest.header;
import static org.las.log.api.BrowserRequest.invalid;
import static org.las.log.api.BrowserRequest.key;
import static org.las.log.api.BrowserRequest.queries;
import static org.las.log.api.BrowserRequest.requiredQuery;
import static org.las.log.api.BrowserRequest.uuid;
import static org.las.log.api.BrowserResponse.created;
import static org.las.log.api.BrowserResponse.response;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Map;
import org.las.log.api.BrowserAuthorityErrors;
import org.las.log.api.ContentFileRangeResponse;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.project.ProjectActivityService;
import org.las.log.storage.ContentFileStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@ContentFileRangeResponse
@BrowserAuthorityErrors
@RestController
@RequestMapping("/api/v1/projects/{project}/media/post")
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
public final class ProjectPostMediaController {
    private final BrowserSessionAccess browser;
    private final ProjectActivityService posts;
    private final ProjectMediaTransfers transfers;

    public ProjectPostMediaController(
            ProjectActivityService posts, ContentFileStore store, BrowserSessionAccess browser) {
        this.browser = browser;
        this.posts = posts;
        transfers = new ProjectMediaTransfers(store);
    }

    @PostMapping(value = "/attempts", consumes = "application/json")
    ResponseEntity<?> reserve(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest request,
            Authentication auth) {
        queries(request);
        fields(body, "confirmed");
        if (!bool(body, "confirmed")) invalid();
        return created(
                request,
                Map.of("postId", posts.reserveImages(browser.actor(request, auth), uuid(project))));
    }

    @GetMapping("/{post}/uploads")
    ResponseEntity<?> capacity(
            @PathVariable String project,
            @PathVariable String post,
            HttpServletRequest request,
            Authentication auth) {
        queries(request, "staged");
        return response(
                request,
                posts.imageCapacity(
                        browser.actor(request, auth), uuid(project), uuid(post), staged(request)));
    }

    @GetMapping("/{post}/uploads/{upload}")
    ResponseEntity<?> uploaded(
            @PathVariable String project,
            @PathVariable String post,
            @PathVariable String upload,
            HttpServletRequest request,
            Authentication auth) {
        queries(request, "staged");
        return response(
                request,
                posts.uploadedImage(
                        browser.actor(request, auth),
                        uuid(project),
                        uuid(post),
                        staged(request),
                        uuid(upload)));
    }

    @PostMapping(value = "/{post}/uploads", consumes = "application/octet-stream")
    ResponseEntity<?> upload(
            @PathVariable String project,
            @PathVariable String post,
            HttpServletRequest request,
            Authentication auth)
            throws IOException {
        queries(request, "confirmed", "size", "staged");
        if (!"true".equals(requiredQuery(request, "confirmed"))) invalid();
        long size = decimal(requiredQuery(request, "size"));
        String length = header(request, "Content-Length", false);
        if (length != null && decimal(length) != size) invalid();
        boolean staged = staged(request);
        String match = header(request, "If-Match", false);
        if (staged && match != null) invalid();
        return created(
                request,
                posts.uploadImage(
                        browser.actor(request, auth),
                        uuid(project),
                        uuid(post),
                        staged,
                        match,
                        uuid(key(request)),
                        size,
                        request.getInputStream()));
    }

    @RequestMapping(
            value = "/{post}/{image}/content",
            method = {RequestMethod.GET, RequestMethod.HEAD})
    ResponseEntity<?> content(
            @PathVariable String project,
            @PathVariable String post,
            @PathVariable String image,
            HttpServletRequest request,
            Authentication auth) {
        boolean head = "HEAD".equals(request.getMethod());
        if (head) queries(request, "disposition");
        else queries(request, "disposition", "variant");
        var disposition = request.getParameter("disposition");
        var variant = ContentFileStore.Variant.parse(request.getParameter("variant"));
        boolean attachment = "attachment".equals(disposition);
        if ((disposition != null && !"inline".equals(disposition) && !attachment)
                || (variant != null && attachment)) invalid();
        var caller = browser.actor(request, auth);
        var projectId = uuid(project);
        var postId = uuid(post);
        var imageId = uuid(image);
        return transfers.response(
                request,
                use -> posts.readImage(caller, projectId, postId, imageId, use),
                variant,
                head,
                attachment,
                false);
    }

    private static boolean staged(HttpServletRequest request) {
        var value = request.getParameter("staged");
        if (value == null) return false;
        if (!"true".equals(value)) invalid();
        return true;
    }
}
