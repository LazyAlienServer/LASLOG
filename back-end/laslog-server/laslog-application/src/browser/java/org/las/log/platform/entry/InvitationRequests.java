package org.las.log.platform.entry;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import tools.jackson.databind.JsonNode;

/** Strict invitation wire shapes. Missing arrays are optional; explicit null arrays are invalid. */
final class InvitationRequests {
    private static final Set<String> ISSUE_FIELDS =
            Set.of(
                    "kind",
                    "targetPrincipalId",
                    "maxRedemptions",
                    "lifetimeDays",
                    "grants",
                    "confirmed",
                    "serverEntitlements",
                    "reason");

    private InvitationRequests() {}

    static PlatformEntryService.IssueCommand issue(JsonNode body) {
        if (body == null || !body.isObject() || !body.has("kind") || !body.get("kind").isString())
            invalid();
        for (var field : body.properties()) if (!ISSUE_FIELDS.contains(field.getKey())) invalid();
        String kind = body.get("kind").stringValue();
        if (body.has("confirmed") && !body.get("confirmed").isBoolean()) invalid();
        boolean confirmed = body.has("confirmed") && body.get("confirmed").booleanValue();
        if (kind.equals("SCOPED_VISITOR") && !confirmed) invalid();
        var configured =
                body.has("grants") ? grants(body.get("grants")) : List.<InvitationGrant>of();
        UUID target =
                body.has("targetPrincipalId") && !body.get("targetPrincipalId").isNull()
                        ? uuid(body.get("targetPrincipalId"))
                        : null;
        var serverGrants =
                body.has("serverEntitlements")
                        ? serverEntitlements(body.get("serverEntitlements"))
                        : List.<MemberInvitationOwner.Grant>of();
        String reason = null;
        if (body.has("reason")) {
            if (!body.get("reason").isString() || body.get("reason").stringValue().length() > 512)
                invalid();
            reason = body.get("reason").stringValue();
        }
        if (!serverGrants.isEmpty() && (!confirmed || reason == null)) invalid();
        if (serverGrants.isEmpty() && reason != null) invalid();
        return new PlatformEntryService.IssueCommand(
                kind,
                target,
                integer(body, "maxRedemptions", 1),
                integer(body, "lifetimeDays", 7),
                configured,
                serverGrants,
                reason);
    }

    private static List<InvitationGrant> grants(JsonNode rows) {
        requireRows(rows);
        var configured = new ArrayList<InvitationGrant>(rows.size());
        for (var row : rows) {
            if (!row.isObject()
                    || row.size() != 3
                    || !row.has("capability")
                    || !row.get("capability").isString()
                    || !row.has("scopeId")
                    || !row.has("expiresAt")) invalid();
            configured.add(
                    new InvitationGrant(
                            row.get("capability").stringValue(),
                            uuid(row.get("scopeId")),
                            expiry(row.get("expiresAt"))));
        }
        return List.copyOf(configured);
    }

    private static List<MemberInvitationOwner.Grant> serverEntitlements(JsonNode rows) {
        requireRows(rows);
        var serverGrants = new ArrayList<MemberInvitationOwner.Grant>(rows.size());
        for (var row : rows) {
            if (!row.isObject()
                    || row.size() != 3
                    || !row.has("serverId")
                    || !row.has("expiresAt")
                    || !row.has("expectedServerRevision")) invalid();
            serverGrants.add(
                    new MemberInvitationOwner.Grant(
                            uuid(row.get("serverId")),
                            expiry(row.get("expiresAt")),
                            version(row.get("expectedServerRevision"), false)));
        }
        return List.copyOf(serverGrants);
    }

    private static void requireRows(JsonNode rows) {
        if (!rows.isArray() || rows.size() > 10) invalid();
    }

    static List<MemberInvitationOwner.Consent> consents(JsonNode rows) {
        requireRows(rows);
        var result = new ArrayList<MemberInvitationOwner.Consent>(rows.size());
        var seen = new HashSet<UUID>();
        for (var row : rows) {
            if (!row.isObject()
                    || row.size() != 4
                    || !row.has("serverId")
                    || !row.has("rulesId")
                    || !row.has("rulesVersion")
                    || !row.has("serverRevision")) invalid();
            UUID server = uuid(row.get("serverId"));
            if (!seen.add(server)) invalid();
            result.add(
                    new MemberInvitationOwner.Consent(
                            server,
                            uuid(row.get("rulesId")),
                            version(row.get("rulesVersion"), true),
                            version(row.get("serverRevision"), false)));
        }
        return List.copyOf(result);
    }

    static long revision(JsonNode body) {
        return Long.parseLong(version(body.get("revision"), false));
    }

    private static int integer(JsonNode body, String field, int fallback) {
        if (!body.has(field) || body.get(field).isNull()) return fallback;
        var value = body.get(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt()) invalid();
        return value.intValue();
    }

    private static UUID uuid(JsonNode node) {
        if (node == null
                || !node.isString()
                || !node.stringValue()
                        .matches(
                                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            invalid();
        return UUID.fromString(node.stringValue());
    }

    private static Instant expiry(JsonNode node) {
        if (node.isNull()) return null;
        if (!node.isString()
                || !node.stringValue()
                        .matches(
                                "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,6})?Z"))
            invalid();
        try {
            return Instant.parse(node.stringValue());
        } catch (java.time.DateTimeException bad) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private static String version(JsonNode node, boolean positive) {
        if (node == null
                || !node.isString()
                || !node.stringValue()
                        .matches(positive ? "[1-9][0-9]{0,18}" : "0|[1-9][0-9]{0,18}")) invalid();
        try {
            Long.parseLong(node.stringValue());
            return node.stringValue();
        } catch (NumberFormatException bad) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }
}
