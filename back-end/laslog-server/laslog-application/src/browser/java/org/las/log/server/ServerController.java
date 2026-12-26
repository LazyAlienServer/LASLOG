package org.las.log.server;

import jakarta.servlet.http.*;
import java.time.Instant;
import java.util.*;
import org.las.log.api.*;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "laslog.onboarding",
        name = "enabled",
        havingValue = "true")
public final class ServerController {
    private final ServerManagementService service;
    private final ServerLifecycleService lifecycle;
    private final ServerQueueService queues;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public ServerController(
            ServerManagementService service,
            ServerLifecycleService lifecycle,
            ServerQueueService queues,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.lifecycle = lifecycle;
        this.queues = queues;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @InitBinder
    public void canonicalReferences(org.springframework.web.bind.WebDataBinder binder) {
        binder.registerCustomEditor(
                UUID.class,
                new java.beans.PropertyEditorSupport() {
                    @Override
                    public void setAsText(String value) {
                        if (!value.matches(
                                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
                            throw new IllegalArgumentException("Invalid resource reference");
                        setValue(UUID.fromString(value));
                    }
                });
    }

    @GetMapping("/api/v1/manage/servers")
    public ResponseEntity<?> summaries(HttpServletRequest request, Authentication auth) {
        var query = queueFilter(request, Set.of("state", "intake", "q"), "intake");
        return response(request, queues.summary(browserSession.actor(request, auth), query));
    }

    @GetMapping("/api/v1/manage/servers/applications")
    public ResponseEntity<?> applications(HttpServletRequest request, Authentication auth) {
        return records(
                request,
                auth,
                ServerQueueService.View.APPLICATIONS,
                Set.of("principalId", "q", "state", "kind", "from", "to"));
    }

    @GetMapping("/api/v1/manage/servers/appeals")
    public ResponseEntity<?> appeals(HttpServletRequest request, Authentication auth) {
        return records(
                request,
                auth,
                ServerQueueService.View.APPEALS,
                Set.of("principalId", "q", "state", "from", "to"));
    }

    @GetMapping("/api/v1/manage/servers/bans")
    public ResponseEntity<?> bans(HttpServletRequest request, Authentication auth) {
        return records(
                request,
                auth,
                ServerQueueService.View.BANS,
                Set.of("principalId", "q", "state", "from", "to"));
    }

    @GetMapping("/api/v1/manage/servers/administrators")
    public ResponseEntity<?> administrators(HttpServletRequest request, Authentication auth) {
        return records(
                request, auth, ServerQueueService.View.ADMINISTRATORS, Set.of("principalId", "q"));
    }

    @GetMapping("/api/v1/manage/servers/entitlements")
    public ResponseEntity<?> ledger(HttpServletRequest request, Authentication auth) {
        var query = queueFilter(request, Set.of("principalId", "q"), "kind");
        return response(request, queues.ledger(browserSession.actor(request, auth), query));
    }

    private ResponseEntity<?> records(
            HttpServletRequest request,
            Authentication auth,
            ServerQueueService.View view,
            Set<String> allowed) {
        var query = queueFilter(request, allowed, "kind");
        return response(request, queues.records(browserSession.actor(request, auth), view, query));
    }

    private static ServerQueueService.Filter queueFilter(
            HttpServletRequest request, Set<String> allowed, String kind) {
        for (var item : request.getParameterMap().entrySet())
            if ((!Set.of("serverId", "limit", "cursor").contains(item.getKey())
                            && !allowed.contains(item.getKey()))
                    || item.getValue().length != 1) invalid();
        String limit = request.getParameter("limit");
        String cursor = request.getParameter("cursor");
        if (limit != null && !limit.matches("(?:[1-9][0-9]?|100)")) invalid();
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]{1,2048}")) invalid();
        return new ServerQueueService.Filter(
                queueId(request.getParameter("serverId")),
                queueId(request.getParameter("principalId")),
                request.getParameter("q"),
                request.getParameter("state"),
                request.getParameter(kind),
                queueTime(request.getParameter("from")),
                queueTime(request.getParameter("to")),
                PageParameters.of(limit == null ? null : Integer.parseInt(limit), cursor));
    }

    private static UUID queueId(String value) {
        if (value == null) return null;
        return uuidText(value);
    }

    private static Instant queueTime(String value) {
        if (value == null) return null;
        if (!value.matches(
                "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))
            invalid();
        try {
            return Instant.parse(value);
        } catch (java.time.DateTimeException rejected) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    @GetMapping("/api/v1/servers")
    public ResponseEntity<?> list(HttpServletRequest request, Authentication auth) {
        return response(request, service.managed(browserSession.actor(request, auth)));
    }

    @PostMapping("/api/v1/servers")
    public ResponseEntity<?> create(
            @RequestBody JsonNode body,
            @RequestHeader("Idempotency-Key") String key,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "name", "summary", "confirmed");
        return response(
                request,
                service.create(
                        browserSession.actor(request, auth),
                        text(body, "name"),
                        nullable(body, "summary"),
                        confirmed(body),
                        key,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/servers/{id}")
    public ResponseEntity<?> detail(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return detail(service.detail(browserSession.actor(request, auth), id));
    }

    @GetMapping("/api/v1/servers/{id}/lifecycle-history")
    public ResponseEntity<?> lifecycleHistory(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, lifecycle.history(browserSession.actor(request, auth), id));
    }

    @GetMapping("/api/v1/servers/{id}/archive-impact")
    public ResponseEntity<?> archiveImpact(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        if (!request.getParameterMap().isEmpty())
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(request, lifecycle.archiveImpact(browserSession.actor(request, auth), id));
    }

    @PostMapping("/api/v1/servers/{id}/archive")
    public ResponseEntity<?> archive(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "reason", "confirmed");
        return org.las.log.gateway.execution.GameExecutionResponse.of(
                request,
                lifecycle.changeOutcome(
                        browserSession.actor(request, auth),
                        id,
                        "ARCHIVE",
                        text(body, "reason"),
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/servers/{id}/restore")
    public ResponseEntity<?> restore(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "reason", "confirmed");
        return org.las.log.gateway.execution.GameExecutionResponse.of(
                request,
                lifecycle.changeOutcome(
                        browserSession.actor(request, auth),
                        id,
                        "RESTORE",
                        text(body, "reason"),
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/servers/{id}/execution")
    public ResponseEntity<?> execution(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(
                request, lifecycle.executionStatus(browserSession.actor(request, auth), id));
    }

    @PutMapping("/api/v1/servers/{id}")
    public ResponseEntity<?> profile(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "name", "summary", "confirmed");
        return detail(
                service.profile(
                        browserSession.actor(request, auth),
                        id,
                        text(body, "name"),
                        nullable(body, "summary"),
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/api/v1/servers/{id}/presentation")
    public ResponseEntity<?> presentation(
            @PathVariable UUID id,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        JsonNode body = BoundedBrowserJson.read(request, 64 * 1024);
        shape(body, "connectionAddressOverride", "displayFields", "confirmed");
        var fields = body.get("displayFields");
        if (!fields.isArray() || fields.size() > 6) invalid();
        var rows = new ArrayList<ServerPresentation.Field>(fields.size());
        for (var field : fields) {
            shape(field, "label", "value");
            rows.add(new ServerPresentation.Field(text(field, "label"), text(field, "value")));
        }
        return detail(
                service.presentation(
                        browserSession.actor(request, auth),
                        id,
                        nullable(body, "connectionAddressOverride"),
                        rows,
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/servers/{id}/rules")
    public ResponseEntity<?> rules(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "text", "confirmed");
        return detail(
                service.rules(
                        browserSession.actor(request, auth),
                        id,
                        text(body, "text"),
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    @PutMapping("/api/v1/servers/{id}/resources")
    public ResponseEntity<?> resources(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "links", "confirmed");
        var links = body.get("links");
        if (!links.isArray() || links.size() > 20) invalid();
        var rows = new ArrayList<ServerLink>();
        for (var link : links) {
            shape(link, "label", "url");
            rows.add(new ServerLink(text(link, "label"), text(link, "url")));
        }
        return detail(
                service.resources(
                        browserSession.actor(request, auth),
                        id,
                        rows,
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/servers/{id}/administrators")
    public ResponseEntity<?> roles(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(request, service.roles(browserSession.actor(request, auth), id));
    }

    @PutMapping("/api/v1/servers/{id}/intake")
    public ResponseEntity<?> intake(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "intake", "reason", "confirmed");
        return detail(
                service.intake(
                        browserSession.actor(request, auth),
                        id,
                        text(body, "intake"),
                        text(body, "reason"),
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/servers/{id}/administrators")
    public ResponseEntity<?> assign(
            @PathVariable UUID id,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "principalId", "expiresAt", "reason", "confirmed");
        return response(
                request,
                service.assign(
                        browserSession.actor(request, auth),
                        id,
                        uuid(body, "principalId"),
                        expiry(body.get("expiresAt")),
                        text(body, "reason"),
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/servers/{id}/administrators/{assignment}/revoke")
    public ResponseEntity<?> revoke(
            @PathVariable UUID id,
            @PathVariable UUID assignment,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String version,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "reason", "confirmed");
        return response(
                request,
                service.revoke(
                        browserSession.actor(request, auth),
                        id,
                        assignment,
                        text(body, "reason"),
                        confirmed(body),
                        version,
                        RequestIdFilter.requestId(request)));
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(HttpServletRequest request, T body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, body));
    }

    private static ResponseEntity<ServerManagementService.Detail> detail(
            ServerManagementService.Detail body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(body.revision())).etag())
                .body(body);
    }

    private static void shape(JsonNode body, String... fields) {
        if (body == null
                || !body.isObject()
                || body.size() != fields.length
                || Arrays.stream(fields).anyMatch(field -> !body.has(field))) invalid();
    }

    private static String text(JsonNode body, String field) {
        if (!body.get(field).isString()) invalid();
        return body.get(field).stringValue();
    }

    private static String nullable(JsonNode body, String field) {
        return body.get(field).isNull() ? null : text(body, field);
    }

    private static boolean confirmed(JsonNode body) {
        if (!body.get("confirmed").isBoolean()) invalid();
        return body.get("confirmed").booleanValue();
    }

    private static UUID uuid(JsonNode body, String field) {
        return uuidText(text(body, field));
    }

    private static UUID uuidText(String value) {
        if (!value.matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            invalid();
        return UUID.fromString(value);
    }

    private static Instant expiry(JsonNode value) {
        if (value.isNull()) return null;
        if (!value.isString()
                || !value.stringValue()
                        .matches(
                                "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))
            invalid();
        try {
            return Instant.parse(value.stringValue());
        } catch (java.time.DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(ApiException.class)
    public void denied(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication auth,
            ApiException denied)
            throws java.io.IOException {
        if (denied.code() == ApiErrorCode.SSO_ACCESS_DENIED
                || denied.code() == ApiErrorCode.SESSION_EXPIRED) {
            try {
                browserSession.endCurrent(auth, request, response);
            } catch (RuntimeException unavailable) {
                errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return;
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
        errors.write(request, response, denied.code());
    }

    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class)
    public void session(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, BrowserSessionAccess.sessionError(request));
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
}
