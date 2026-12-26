package org.las.log.work;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.las.log.api.*;
import org.las.log.bulletin.BulletinQuery;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.reference.ReferenceKey;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import tools.jackson.databind.JsonNode;

public abstract class WorkHttp {
    private final BrowserSessionAccess browserSession;

    protected WorkHttp(BrowserSessionAccess browserSession) {
        this.browserSession = browserSession;
    }

    protected EntryActor actor(HttpServletRequest request, Authentication auth) {
        return browserSession.actor(request, auth);
    }

    protected static void fields(JsonNode body, boolean intervention, String... names) {
        if (body == null
                || !body.isObject()
                || body.size() != names.length + (intervention ? 2 : 0)) invalid();
        for (String field : names) if (!body.has(field)) invalid();
        if (intervention && (!body.has("context") || !body.has("reason"))) invalid();
    }

    protected static List<UUID> optionalIds(
            JsonNode body, boolean intervention, String optional, String... requiredFields) {
        if (body == null || !body.has(optional)) {
            fields(body, intervention, requiredFields);
            return List.of();
        }
        var allowed = java.util.Arrays.copyOf(requiredFields, requiredFields.length + 1);
        allowed[requiredFields.length] = optional;
        fields(body, intervention, allowed);
        var values = ids(body, optional);
        if (values.size() > 100) invalid();
        return values;
    }

    protected static String text(JsonNode body, String field) {
        var node = body.get(field);
        if (node == null || !node.isString()) invalid();
        return node.stringValue();
    }

    protected static String nullable(JsonNode body, String field) {
        var node = body.get(field);
        if (node == null) invalid();
        return node.isNull() ? null : text(body, field);
    }

    protected static UUID nullableId(JsonNode body, String field) {
        String value = nullable(body, field);
        return value == null ? null : uuid(value);
    }

    protected static boolean bool(JsonNode body, String field) {
        var node = body.get(field);
        if (node == null || !node.isBoolean()) invalid();
        return node.booleanValue();
    }

    protected static long version(JsonNode body, String field) {
        return decimal(text(body, field));
    }

    protected static long decimal(String value) {
        try {
            if (value == null || !value.matches("0|[1-9][0-9]{0,18}")) invalid();
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    protected static UUID uuid(String value) {
        try {
            if (value == null
                    || !value.matches(
                            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
                invalid();
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    protected static List<UUID> ids(JsonNode body, String field) {
        var node = body.get(field);
        if (node == null || !node.isArray()) invalid();
        var result = new ArrayList<UUID>();
        for (var item : node) {
            if (!item.isString()) invalid();
            result.add(uuid(item.stringValue()));
        }
        return List.copyOf(result);
    }

    protected static List<ReferenceKey> referenceKeys(JsonNode body) {
        fields(body, false, "targets");
        var items = body.get("targets");
        if (!items.isArray() || items.size() < 1 || items.size() > 100) invalid();
        var keys = new ArrayList<ReferenceKey>(items.size());
        for (var item : items) {
            fields(item, false, "kind", "id");
            keys.add(
                    new ReferenceKey(
                            ReferenceKey.fromDirective(text(item, "kind")),
                            uuid(text(item, "id"))));
        }
        return keys;
    }

    protected static void queries(HttpServletRequest request, String... allowed) {
        var fields = Set.of(allowed);
        for (var item : request.getParameterMap().entrySet())
            if (!fields.contains(item.getKey()) || item.getValue().length != 1) invalid();
        sensitive(request);
    }

    protected static String query(HttpServletRequest request, String field) {
        return request.getParameter(field);
    }

    protected static String requiredQuery(HttpServletRequest request, String field) {
        String value = query(request, field);
        if (value == null) invalid();
        return value;
    }

    protected static BulletinQuery bulletinQuery(
            HttpServletRequest request, boolean announcements) {
        if (announcements) {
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
        } else {
            queries(
                    request,
                    "scopeKind",
                    "scopeId",
                    "q",
                    "sort",
                    "archived",
                    "state",
                    "page",
                    "limit");
        }
        String id = query(request, "scopeId");
        String archived = query(request, "archived");
        if (archived != null && !Set.of("true", "false").contains(archived)) invalid();
        return new BulletinQuery(
                query(request, "scopeKind"),
                id == null ? null : uuid(id),
                query(request, "q"),
                query(request, "sort"),
                "true".equals(archived),
                query(request, "state"),
                query(request, "priority"),
                NumberedPageParameters.parse(query(request, "page"), query(request, "limit")));
    }

    protected static Integer limit(HttpServletRequest request) {
        String value = query(request, "limit");
        if (value == null) return null;
        long parsed = decimal(value);
        if (parsed > 100 || parsed < 1) invalid();
        return (int) parsed;
    }

    protected static void sensitive(HttpServletRequest request) {
        for (String name : List.of("If-Match", "Idempotency-Key", "Content-Length", "If-Range"))
            header(request, name, false);
    }

    protected static String header(HttpServletRequest request, String name, boolean required) {
        var values = Collections.list(request.getHeaders(name));
        if (values.size() > 1 || required && values.size() != 1) invalid();
        String value = values.isEmpty() ? null : values.getFirst();
        if (required && (value == null || value.isEmpty())) invalid();
        return value;
    }

    protected static InterventionContext intervention(JsonNode body, boolean platform) {
        return platform
                ? new InterventionContext(text(body, "context"), text(body, "reason"))
                : null;
    }

    protected static boolean platform(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/v1/platform/");
    }

    protected static String key(HttpServletRequest request) {
        String key = header(request, "Idempotency-Key", true);
        ContentCommandChecks.validKey(key);
        return key;
    }

    protected static String match(HttpServletRequest request) {
        return header(request, "If-Match", false);
    }

    protected static String requestId(HttpServletRequest request) {
        return RequestIdFilter.requestId(request);
    }

    protected static ResponseEntity<?> response(HttpServletRequest request, Object data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, data));
    }

    protected static ResponseEntity<?> created(HttpServletRequest request, Object data) {
        return ResponseEntity.status(201)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, data));
    }

    protected static ResponseEntity<?> versioned(Object data, String version) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(new ResourceVersion(Long.parseLong(version)).etag())
                .body(ApiResponse.versioned(data));
    }

    @ExceptionHandler(SecurityStateException.class)
    ResponseEntity<?> session(SecurityStateException failure, HttpServletRequest request)
            throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return error(request, BrowserSessionAccess.sessionError(request));
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    ResponseEntity<?> persistence(Exception failure, HttpServletRequest request) throws Exception {
        BinaryResponse.rethrowIfHandedOff(request, failure);
        return error(request, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }

    protected static ResponseEntity<?> error(HttpServletRequest request, ApiErrorCode code) {
        return ResponseEntity.status(code.status())
                .cacheControl(CacheControl.noStore())
                .body(ApiErrorResponse.of(requestId(request), code));
    }

    protected static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
