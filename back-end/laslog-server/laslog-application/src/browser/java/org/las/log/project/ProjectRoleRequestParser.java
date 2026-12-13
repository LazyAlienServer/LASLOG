package org.las.log.project;

import jakarta.servlet.http.HttpServletRequest;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import tools.jackson.databind.JsonNode;

/** The controller selects the envelope; a JSON field never selects a more privileged route. */
enum ProjectRoleRequestParser {
    GOVERNANCE,
    INTERVENTION;

    void shape(JsonNode body, String... fields) {
        int base = this == INTERVENTION ? 5 : 3;
        if (body == null
                || !body.isObject()
                || body.size() != base + fields.length
                || !body.has("confirmed")
                || !body.has("managementVersion")
                || !body.has("ownerSetVersion")) invalid();
        if (this == INTERVENTION && (!body.has("context") || !body.has("reason"))) invalid();
        for (String field : fields) if (!body.has(field)) invalid();
    }

    ProjectRoleService.RoleCommand role(JsonNode body) {
        shape(body, "name", "administratorAssignable", "capabilities");
        var guard = guard(body);
        return new ProjectRoleService.RoleCommand(
                guard.confirmed(),
                guard.managementVersion(),
                guard.ownerSetVersion(),
                text(body, "name"),
                bool(body, "administratorAssignable"),
                strings(body, "capabilities"));
    }

    ProjectRoleService.AssignmentCommand assignment(JsonNode body, boolean administrator) {
        if (administrator) shape(body, "principalId", "expiresAt");
        else shape(body, "principalId", "roleId", "expiresAt");
        var guard = guard(body);
        return new ProjectRoleService.AssignmentCommand(
                guard.confirmed(),
                guard.managementVersion(),
                guard.ownerSetVersion(),
                uuid(text(body, "principalId")),
                administrator ? null : uuid(text(body, "roleId")),
                expiry(body.get("expiresAt")));
    }

    static ProjectRoleService.Guard guard(JsonNode body) {
        return new ProjectRoleService.Guard(
                bool(body, "confirmed"),
                text(body, "managementVersion"),
                text(body, "ownerSetVersion"));
    }

    static String header(HttpServletRequest request, String name) {
        var values = request.getHeaders(name);
        if (!values.hasMoreElements()) return null;
        String value = values.nextElement();
        if (values.hasMoreElements()) invalid();
        return value;
    }

    static boolean administrator(String family) {
        return family.equals("administrator-assignments");
    }

    static String text(JsonNode body, String field) {
        if (!body.get(field).isString()) invalid();
        return body.get(field).stringValue();
    }

    private static boolean bool(JsonNode body, String field) {
        if (!body.get(field).isBoolean()) invalid();
        return body.get(field).booleanValue();
    }

    static List<String> strings(JsonNode body, String field) {
        var values = body.get(field);
        if (!values.isArray()) invalid();
        var result = new ArrayList<String>(values.size());
        for (var value : values) {
            if (!value.isString()) invalid();
            result.add(value.stringValue());
        }
        return result;
    }

    static UUID uuid(String value) {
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

    private static Instant expiry(JsonNode value) {
        if (value.isNull()) return null;
        if (!value.isString()
                || !value.stringValue()
                        .matches(
                                "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))
            invalid();
        try {
            return Instant.parse(value.stringValue());
        } catch (DateTimeException invalid) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
