package org.las.log.platform.profile;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.UUID;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class ProfileController {
    private final PlatformProfileService service;
    private final ProfileDirectory directory;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;
    private static final java.util.Set<String> INITIALIZATION_FIELDS =
            java.util.Set.of("confirmed", "handle", "displayName", "qq");

    @PutMapping(path = "/api/v1/me/profile/initialization", consumes = "application/json")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> initialize(
            HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var body = BoundedBrowserJson.read(request, 8192);
        if (body == null || !body.isObject()) throw invalid();
        for (var property : body.properties())
            if (!INITIALIZATION_FIELDS.contains(property.getKey())) throw invalid();
        if (!body.has("confirmed") || !body.get("confirmed").isBoolean()) throw invalid();
        var command =
                new PlatformProfileService.Initialization(
                        body.get("confirmed").booleanValue(),
                        field(body, "handle"),
                        field(body, "displayName"),
                        field(body, "qq"));
        return response(
                service.initialize(
                        browserSession.actor(request, auth),
                        command,
                        header(request, "If-Match"),
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping(path = "/api/v1/me/profile/handle", consumes = "application/json")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> changeHandle(
            HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var body = BoundedBrowserJson.read(request, 4096);
        fields(body, "handle", "confirmed");
        var handle = body.get("handle");
        if (!handle.isNull() && !handle.isString()) throw invalid();
        return response(
                service.changeHandle(
                        browserSession.actor(request, auth),
                        handle.isNull() ? null : handle.stringValue(),
                        confirmed(body),
                        header(request, "If-Match"),
                        RequestIdFilter.requestId(request)));
    }

    private final AvatarResponse avatars;
    private final AvatarBudget avatarBudget;

    public ProfileController(
            PlatformProfileService service,
            ProfileDirectory directory,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors,
            AvatarResponse avatars,
            AvatarBudget avatarBudget) {
        this.service = service;
        this.directory = directory;
        this.browserSession = browserSession;
        this.errors = errors;
        this.avatars = avatars;
        this.avatarBudget = avatarBudget;
    }

    @GetMapping("/api/v1/me/profile")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> read(
            HttpServletRequest request, Authentication auth) {
        return response(service.read(browserSession.actor(request, auth)));
    }

    @PutMapping("/api/v1/me/profile")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> edit(
            @RequestBody JsonNode raw,
            @RequestHeader(name = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        if (raw == null
                || !raw.isObject()
                || raw.size() != 3
                || !raw.has("displayName")
                || !raw.has("bio")
                || !raw.has("confirmed")
                || (!raw.get("displayName").isNull() && !raw.get("displayName").isString())
                || (!raw.get("bio").isNull() && !raw.get("bio").isString())
                || !raw.get("confirmed").isBoolean())
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(
                service.update(
                        browserSession.actor(request, auth),
                        raw.get("displayName").isNull()
                                ? null
                                : raw.get("displayName").stringValue(),
                        raw.get("bio").isNull() ? null : raw.get("bio").stringValue(),
                        raw.get("confirmed").booleanValue(),
                        expected,
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping(path = "/api/v1/me/profile/contact", consumes = "application/json")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> contact(
            HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var body = BoundedBrowserJson.read(request, 2048);
        fields(body, "qq", "confirmed");
        var qq = body.get("qq");
        if (!qq.isNull() && !qq.isString()) throw invalid();
        return response(
                service.updateContact(
                        browserSession.actor(request, auth),
                        qq.isNull() ? null : qq.stringValue(),
                        confirmed(body),
                        header(request, "If-Match"),
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/me/profile/avatar")
    public void ownAvatar(
            HttpServletRequest request, HttpServletResponse response, Authentication auth)
            throws IOException {
        noQuery(request);
        avatars.write(
                request,
                response,
                AvatarResponse.subject(auth),
                false,
                lease ->
                        service.ownAvatar(
                                lease.database(() -> browserSession.actor(request, auth)),
                                lease,
                                false));
    }

    @GetMapping("/api/v1/me/profile/thumbnail")
    public void ownThumbnail(
            HttpServletRequest request, HttpServletResponse response, Authentication auth)
            throws IOException {
        noQuery(request);
        avatars.write(
                request,
                response,
                AvatarResponse.subject(auth),
                true,
                lease ->
                        service.ownAvatar(
                                lease.database(() -> browserSession.actor(request, auth)),
                                lease,
                                true));
    }

    @PutMapping(path = "/api/v1/me/profile/avatar", consumes = "application/octet-stream")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> upload(
            HttpServletRequest request, Authentication auth) throws IOException {
        var query = request.getParameterMap();
        var sizes = query.get("size");
        var confirmations = query.get("confirmed");
        if (query.size() != 2
                || sizes == null
                || sizes.length != 1
                || confirmations == null
                || confirmations.length != 1
                || !"true".equals(confirmations[0])
                || !sizes[0].matches("0|[1-9][0-9]{0,18}")) throw invalid();
        if (!"application/octet-stream".equals(request.getContentType())
                || request.getHeader("Content-Encoding") != null)
            throw new ApiException(ApiErrorCode.UNSUPPORTED_MEDIA_TYPE);
        long size;
        try {
            size = Long.parseLong(sizes[0]);
        } catch (NumberFormatException overflow) {
            throw invalid();
        }
        if (size > ProfileAvatar.MAX_INPUT
                || request.getContentLengthLong() > ProfileAvatar.MAX_INPUT)
            throw new ApiException(ApiErrorCode.FILE_LIMIT_EXCEEDED);
        header(request, "Content-Length");
        if (request.getContentLengthLong() >= 0 && request.getContentLengthLong() != size)
            throw new ApiException(ApiErrorCode.FILE_CONTENT_INVALID);
        try (var lease = avatarBudget.acquireUpload(AvatarResponse.subject(auth))) {
            var caller = lease.database(() -> browserSession.actor(request, auth));
            return response(
                    service.upload(
                            caller,
                            request.getInputStream(),
                            (int) size,
                            header(request, "If-Match"),
                            RequestIdFilter.requestId(request),
                            lease));
        }
    }

    @DeleteMapping(path = "/api/v1/me/profile/avatar", consumes = "application/json")
    public ResponseEntity<ApiResponse<PlatformProfileService.View>> clearAvatar(
            HttpServletRequest request, Authentication auth) {
        noQuery(request);
        try (var lease = avatarBudget.acquireCommand(AvatarResponse.subject(auth))) {
            var body = BoundedBrowserJson.read(request, 2048);
            fields(body, "confirmed");
            var caller = lease.database(() -> browserSession.actor(request, auth));
            return response(
                    service.clearAvatar(
                            caller,
                            confirmed(body),
                            header(request, "If-Match"),
                            RequestIdFilter.requestId(request),
                            lease));
        }
    }

    @PostMapping("/api/v1/me/foreground-visit")
    public ResponseEntity<Void> foregroundVisit(HttpServletRequest request, Authentication auth)
            throws IOException {
        noQuery(request);
        if (request.getContentLengthLong() > 0 || request.getInputStream().read() != -1)
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        service.foregroundVisit(browserSession.actor(request, auth));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/api/v1/people")
    public ResponseEntity<?> people(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String relationship,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String cursor,
            HttpServletRequest request,
            Authentication auth) {
        if ("RELEVANCE".equals(request.getParameter("sort"))) {
            directoryQuery(request, "q", "relationship", "limit", "page", "sort");
            if (relationship != null && !relationship.equals("MEMBER"))
                throw new ApiException(ApiErrorCode.INVALID_REQUEST);
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(
                            ApiResponse.versioned(
                                    directory.searchMembers(
                                            browserSession.actor(request, auth),
                                            org.las.log.api.text.SearchTerms.require(q),
                                            NumberedPageParameters.parse(
                                                    request.getParameter("page"),
                                                    request.getParameter("limit")))));
        }
        if (request.getParameter("page") != null) {
            directoryQuery(request, "page", "limit", "sort", "q", "relationship");
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(
                            ApiResponse.versioned(
                                    directory.numberedDirectory(
                                            browserSession.actor(request, auth),
                                            q,
                                            relationship,
                                            request.getParameter("sort"),
                                            NumberedPageParameters.parse(
                                                    request.getParameter("page"),
                                                    request.getParameter("limit")))));
        }
        directoryQuery(request, "q", "relationship", "limit", "cursor");
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.versioned(
                                directory.directory(
                                        browserSession.actor(request, auth),
                                        q,
                                        relationship,
                                        limit,
                                        cursor)));
    }

    @GetMapping("/api/v1/profiles/{selector}")
    public ResponseEntity<ApiResponse<ProfileDirectory.Detail>> detail(
            @PathVariable String selector, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.versioned(
                                directory.communityDetail(
                                        browserSession.actor(request, auth), selector)));
    }

    @GetMapping("/api/v1/admin/people")
    public ResponseEntity<
                    ApiResponse<
                            ProfileDirectory.DirectoryPage<
                                    ProfileDirectory.GovernancePerson>>>
            adminPeople(
                    @RequestParam(required = false) String q,
                    @RequestParam(required = false) String state,
                    @RequestParam(required = false) String relationship,
                    @RequestParam(required = false) String principalId,
                    @RequestParam(required = false) Integer limit,
                    @RequestParam(required = false) String cursor,
                    HttpServletRequest request,
                    Authentication auth) {
        directoryQuery(request, "q", "state", "relationship", "principalId", "limit", "cursor");
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.versioned(
                                directory.governanceDirectory(
                                        browserSession.actor(request, auth),
                                        q,
                                        state,
                                        relationship,
                                        principalId,
                                        limit,
                                        cursor)));
    }

    @GetMapping("/api/v1/admin/people/{selector}")
    public ResponseEntity<ApiResponse<ProfileDirectory.ManagedPerson>> managedPerson(
            @PathVariable String selector, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        ApiResponse.versioned(
                                directory.managedPerson(
                                        browserSession.actor(request, auth), selector)));
    }

    @GetMapping("/api/v1/admin/people/{selector}/thumbnail")
    public void managedThumbnail(
            @PathVariable String selector,
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication auth)
            throws IOException {
        noQuery(request);
        avatars.write(
                request,
                response,
                AvatarResponse.subject(auth),
                true,
                lease ->
                        directory.managedThumbnail(
                                lease.database(() -> browserSession.actor(request, auth)),
                                selector,
                                lease));
    }

    private static void directoryQuery(HttpServletRequest request, String... fields) {
        var allowed = java.util.Set.of(fields);
        for (var entry : request.getParameterMap().entrySet())
            if (!allowed.contains(entry.getKey()) || entry.getValue().length != 1) throw invalid();
    }

    @GetMapping("/api/v1/profiles/{principalId}/avatar")
    public void otherAvatar(
            @PathVariable String principalId,
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication auth)
            throws IOException {
        noQuery(request);
        avatars.write(
                request,
                response,
                AvatarResponse.subject(auth),
                false,
                lease ->
                        directory.otherAvatar(
                                lease.database(() -> browserSession.actor(request, auth)),
                                () -> principal(principalId),
                                lease,
                                false));
    }

    @GetMapping("/api/v1/profiles/{principalId}/thumbnail")
    public void otherThumbnail(
            @PathVariable String principalId,
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication auth)
            throws IOException {
        noQuery(request);
        avatars.write(
                request,
                response,
                AvatarResponse.subject(auth),
                true,
                lease ->
                        directory.otherAvatar(
                                lease.database(() -> browserSession.actor(request, auth)),
                                () -> principal(principalId),
                                lease,
                                true));
    }

    @PostMapping(
            path = "/api/v1/admin/members/{principalId}/contact",
            consumes = "application/json")
    public ResponseEntity<ApiResponse<PlatformProfileService.Contact>> memberContact(
            @PathVariable String principalId, HttpServletRequest request, Authentication auth) {
        noQuery(request);
        var body = BoundedBrowserJson.read(request, 4096);
        fields(body, "reason", "confirmed");
        if (!body.get("reason").isString()) throw invalid();
        var data =
                service.memberContact(
                        browserSession.actor(request, auth),
                        principal(principalId),
                        body.get("reason").stringValue(),
                        confirmed(body),
                        RequestIdFilter.requestId(request));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.versioned(data));
    }

    private static UUID principal(String id) {
        if (!id.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
        return UUID.fromString(id);
    }

    private static void noQuery(HttpServletRequest request) {
        if (request.getQueryString() != null) throw invalid();
    }

    private static String header(HttpServletRequest request, String name) {
        var values = Collections.list(request.getHeaders(name));
        if (values.size() > 1) throw invalid();
        return values.isEmpty() ? null : values.getFirst();
    }

    private static void fields(JsonNode body, String... names) {
        if (body == null || !body.isObject() || body.size() != names.length) throw invalid();
        for (String name : names) if (!body.has(name)) throw invalid();
    }

    private static PlatformProfileService.Field<String> field(JsonNode body, String name) {
        if (!body.has(name)) return new PlatformProfileService.Field<>(false, null);
        JsonNode value = body.get(name);
        if (!value.isNull() && !value.isString()) throw invalid();
        return new PlatformProfileService.Field<>(
                true, value.isNull() ? null : value.stringValue());
    }

    private static boolean confirmed(JsonNode body) {
        if (!body.get("confirmed").isBoolean()) throw invalid();
        return body.get("confirmed").booleanValue();
    }

    private static ApiException invalid() {
        return new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static ResponseEntity<ApiResponse<PlatformProfileService.View>> response(
            PlatformProfileService.View value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(value.revision())).etag())
                .body(ApiResponse.versioned(value));
    }

    @ExceptionHandler(ApiException.class)
    public void denied(
            HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response,
            Authentication auth,
            ApiException failure)
            throws java.io.IOException {
        if (failure.code() == ApiErrorCode.SSO_ACCESS_DENIED
                || failure.code() == ApiErrorCode.SESSION_EXPIRED) {
            try {
                browserSession.endCurrent(auth, request, response);
            } catch (RuntimeException unavailable) {
                errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return;
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
        errors.write(request, response, failure.code());
    }

    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class)
    public void session(
            HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SESSION_EXPIRED);
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(
            HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
}
