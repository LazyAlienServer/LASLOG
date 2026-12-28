package org.las.log.api;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Strict protocol parsing for browser operations; callers supply the accepted shape. */
public final class BrowserRequest {
    private static final List<String> SINGLETON_HEADERS =
            List.of("If-Match", "Idempotency-Key", "Content-Length", "If-Range");

    private BrowserRequest() {}

    public static void fields(JsonNode body, String... required) {
        fields(body, List.of(), required);
    }

    public static void fields(JsonNode body, List<String> additional, String... required) {
        checkFields(body, additional, required, 0);
    }

    private static void checkFields(
            JsonNode body, List<String> additional, String[] required, int optionalCount) {
        if (body == null
                || !body.isObject()
                || body.size() != required.length + additional.size() + optionalCount) invalid();
        for (String field : required) if (!body.has(field)) invalid();
        for (String field : additional) if (!body.has(field)) invalid();
    }

    public static List<UUID> optionalIds(
            JsonNode body, String optional, int max, List<String> additional, String... required) {
        boolean present = body != null && body.has(optional);
        checkFields(body, additional, required, present ? 1 : 0);
        if (!present) return List.of();
        var values = ids(body, optional);
        if (values.size() > max) invalid();
        return values;
    }

    public static String text(JsonNode body, String field) {
        var node = body.get(field);
        if (node == null || !node.isString()) invalid();
        return node.stringValue();
    }

    public static String nullable(JsonNode body, String field) {
        var node = body.get(field);
        if (node == null) invalid();
        return node.isNull() ? null : text(body, field);
    }

    public static UUID nullableId(JsonNode body, String field) {
        String value = nullable(body, field);
        return value == null ? null : uuid(value);
    }

    public static boolean bool(JsonNode body, String field) {
        var node = body.get(field);
        if (node == null || !node.isBoolean()) invalid();
        return node.booleanValue();
    }

    public static long version(JsonNode body, String field) {
        return decimal(text(body, field));
    }

    public static long decimal(String value) {
        try {
            if (value == null || !value.matches("0|[1-9][0-9]{0,18}")) invalid();
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    public static UUID uuid(String value) {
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

    public static List<UUID> ids(JsonNode body, String field) {
        var node = body.get(field);
        if (node == null || !node.isArray()) invalid();
        var result = new ArrayList<UUID>();
        for (var item : node) {
            if (!item.isString()) invalid();
            result.add(uuid(item.stringValue()));
        }
        return List.copyOf(result);
    }

    public static void queries(HttpServletRequest request, String... allowed) {
        var fields = Set.of(allowed);
        for (var item : request.getParameterMap().entrySet())
            if (!fields.contains(item.getKey()) || item.getValue().length != 1) invalid();
        sensitive(request);
    }

    public static String requiredQuery(HttpServletRequest request, String field) {
        String value = request.getParameter(field);
        if (value == null) invalid();
        return value;
    }

    public static Integer limit(HttpServletRequest request) {
        String value = request.getParameter("limit");
        if (value == null) return null;
        long parsed = decimal(value);
        if (parsed > 100 || parsed < 1) invalid();
        return (int) parsed;
    }

    public static void sensitive(HttpServletRequest request) {
        for (String name : SINGLETON_HEADERS) header(request, name, false);
    }

    public static String header(HttpServletRequest request, String name, boolean required) {
        var values = request.getHeaders(name);
        String value = values.hasMoreElements() ? values.nextElement() : null;
        if (values.hasMoreElements() || required && (value == null || value.isEmpty())) invalid();
        return value;
    }

    /** Selects the route variant, not whether the caller may use it. */
    public static boolean isPlatformRoute(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/v1/platform/");
    }

    public static String key(HttpServletRequest request) {
        String key = header(request, "Idempotency-Key", true);
        ContentCommandChecks.validKey(key);
        return key;
    }

    public static String match(HttpServletRequest request) {
        return header(request, "If-Match", false);
    }

    public static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
