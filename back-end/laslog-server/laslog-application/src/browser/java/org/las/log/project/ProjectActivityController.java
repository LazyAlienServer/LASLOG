package org.las.log.project;

import static org.las.log.project.ProjectRoleRequestParser.header;
import static org.las.log.project.ProjectRoleRequestParser.uuid;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.api.ApiException;
import org.las.log.api.ApiResponse;
import org.las.log.api.RequestIdFilter;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@RestController
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@RequestMapping("/api/v1")
public final class ProjectActivityController {
    private final ProjectActivityService activity;
    private final BrowserSessionAccess browser;
    private final ApiErrorWriter errors;
    private final JsonMapper json;

    public ProjectActivityController(
            ProjectActivityService activity,
            BrowserSessionAccess browser,
            ApiErrorWriter errors,
            JsonMapper json) {
        this.activity = activity;
        this.browser = browser;
        this.errors = errors;
        this.json = json;
    }

    @GetMapping("/projects/{project}/activity")
    ResponseEntity<?> list(
            @PathVariable String project, HttpServletRequest r, Authentication auth) {
        queries(r, "filter", "limit", "cursor");
        return ok(
                r,
                activity.list(
                        browser.actor(r, auth),
                        uuid(project),
                        r.getParameter("filter"),
                        limit(r),
                        r.getParameter("cursor")));
    }

    @GetMapping(value = "/projects/{project}/posts/{post}", produces = "application/json")
    Object detail(
            @PathVariable String project,
            @PathVariable String post,
            HttpServletRequest r,
            HttpServletResponse response,
            Authentication auth) {
        queries(r, "representation");
        String representation = r.getParameter("representation");
        if (representation != null && !representation.equals("versioned")) invalid();
        var row = activity.post(browser.actor(r, auth), uuid(project), uuid(post));
        if (representation == null) {
            // The legacy header is only an edit token. Do not pass it to MVC's conditional GET.
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.setHeader(HttpHeaders.ETAG, row.etag());
            return ApiResponse.of(r, row);
        }
        byte[] body = json.writeValueAsBytes(ApiResponse.versioned(row));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_JSON)
                .eTag(etag(body))
                .body(body);
    }

    private static String etag(byte[] body) {
        try {
            return '"'
                    + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body))
                    + '"';
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @PostMapping("/projects/{project}/posts")
    ResponseEntity<?> create(
            @PathVariable String project,
            @RequestBody JsonNode body,
            HttpServletRequest r,
            Authentication auth) {
        queries(r);
        var row =
                activity.create(
                        browser.actor(r, auth),
                        uuid(project),
                        bodyText(body, true),
                        imageIds(body),
                        stagedPost(body),
                        header(r, "Idempotency-Key"),
                        RequestIdFilter.requestId(r));
        return ResponseEntity.status(201)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(r, row));
    }

    @PutMapping("/projects/{project}/posts/{post}")
    ResponseEntity<?> edit(
            @PathVariable String project,
            @PathVariable String post,
            @RequestBody JsonNode body,
            HttpServletRequest r,
            Authentication auth) {
        queries(r);
        activity.edit(
                browser.actor(r, auth),
                uuid(project),
                uuid(post),
                bodyText(body, false),
                imageIds(body),
                header(r, "If-Match"),
                RequestIdFilter.requestId(r));
        return ok(r, Map.of());
    }

    @DeleteMapping("/projects/{project}/posts/{post}")
    ResponseEntity<?> remove(
            @PathVariable String project,
            @PathVariable String post,
            @RequestBody JsonNode body,
            HttpServletRequest r,
            Authentication auth) {
        queries(r);
        if (!bool(body, "confirmed")) invalid();
        activity.remove(
                browser.actor(r, auth),
                uuid(project),
                uuid(post),
                header(r, "If-Match"),
                RequestIdFilter.requestId(r));
        return ok(r, Map.of());
    }

    @PutMapping("/projects/{project}/posts/{post}/pin")
    ResponseEntity<?> pin(
            @PathVariable String project,
            @PathVariable String post,
            @RequestBody JsonNode body,
            HttpServletRequest r,
            Authentication auth) {
        queries(r);
        activity.pin(
                browser.actor(r, auth),
                uuid(project),
                uuid(post),
                bool(body, "pinned"),
                header(r, "If-Match"),
                RequestIdFilter.requestId(r));
        return ok(r, Map.of());
    }

    @PutMapping("/projects/{project}/posts/{post}/like")
    ResponseEntity<?> like(
            @PathVariable String project,
            @PathVariable String post,
            @RequestBody JsonNode body,
            HttpServletRequest r,
            Authentication auth) {
        queries(r);
        return ok(
                r,
                activity.like(
                        browser.actor(r, auth),
                        uuid(project),
                        uuid(post),
                        bool(body, "liked"),
                        RequestIdFilter.requestId(r)));
    }

    @GetMapping("/projects/{project}/posts/{post}/likes")
    ResponseEntity<?> people(
            @PathVariable String project,
            @PathVariable String post,
            HttpServletRequest r,
            Authentication auth) {
        queries(r, "limit", "cursor");
        return ok(
                r,
                activity.people(
                        browser.actor(r, auth),
                        uuid(project),
                        uuid(post),
                        limit(r),
                        r.getParameter("cursor")));
    }

    @GetMapping("/me/post-like-notices/{event}")
    ResponseEntity<?> notice(
            @PathVariable String event, HttpServletRequest r, Authentication auth) {
        queries(r);
        return ok(r, activity.notice(browser.actor(r, auth), uuid(event)));
    }

    private static void queries(HttpServletRequest r, String... allowed) {
        var keys = Set.of(allowed);
        if (r.getParameterMap().entrySet().stream()
                .anyMatch(e -> !keys.contains(e.getKey()) || e.getValue().length != 1)) invalid();
    }

    private static Integer limit(HttpServletRequest r) {
        String value = r.getParameter("limit");
        if (value == null) return null;
        if (!value.matches("[1-9][0-9]{0,2}")) invalid();
        return Integer.parseInt(value);
    }

    private static JsonNode property(JsonNode body, String name) {
        if (body == null || !body.isObject() || body.size() != 1 || !body.has(name)) invalid();
        return body.get(name);
    }

    private static String bodyText(JsonNode body, boolean creating) {
        if (body == null
                || !body.isObject()
                || !body.has("body")
                || body.size()
                        != 1
                                + (body.has("imageIds") ? 1 : 0)
                                + (creating && body.has("stagedPostId") ? 1 : 0)) invalid();
        var value = body.get("body");
        if (!value.isString()) invalid();
        return value.stringValue();
    }

    private static List<UUID> imageIds(JsonNode body) {
        var value = body.get("imageIds");
        if (value == null) return null;
        if (!value.isArray()) invalid();
        if (value.size() > 9) throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
        var ids = new ArrayList<UUID>(value.size());
        for (var item : value) {
            if (!item.isString()) invalid();
            ids.add(uuid(item.stringValue()));
        }
        return ids;
    }

    private static UUID stagedPost(JsonNode body) {
        var value = body.get("stagedPostId");
        if (value == null) return null;
        if (!value.isString()) invalid();
        return uuid(value.stringValue());
    }

    private static boolean bool(JsonNode body, String name) {
        var value = property(body, name);
        if (!value.isBoolean()) invalid();
        return value.booleanValue();
    }

    private static ResponseEntity<?> ok(HttpServletRequest r, Object value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(r, value));
    }

    @ExceptionHandler(SecurityStateException.class)
    void session(HttpServletRequest r, HttpServletResponse response) throws IOException {
        errors.write(r, response, BrowserSessionAccess.sessionError(r));
    }

    @ExceptionHandler(SsoStateUnavailableException.class)
    void sso(HttpServletRequest r, HttpServletResponse response) throws IOException {
        errors.write(r, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    @ExceptionHandler(DataAccessException.class)
    void persistence(HttpServletRequest r, HttpServletResponse response) throws IOException {
        errors.write(r, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
