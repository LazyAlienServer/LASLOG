package org.las.log.project;

import jakarta.servlet.http.*;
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
public final class ProjectMembershipController {
    private final ProjectMembershipService service;
    private final BrowserSessionAccess browserSession;

    public ProjectMembershipController(
            ProjectMembershipService service, BrowserSessionAccess browserSession) {
        this.service = service;
        this.browserSession = browserSession;
    }

    @GetMapping("/api/v1/projects/{project}/member-invitations")
    ResponseEntity<?> invitations(
            @PathVariable String project, HttpServletRequest r, Authentication a) {
        var p = query(r, true);
        return out(
                r, service.list(browserSession.actor(r, a), uuid(project), p.limit(), p.cursor()));
    }

    @GetMapping("/api/v1/me/project-invitations")
    ResponseEntity<?> inbox(HttpServletRequest r, Authentication a) {
        var p = query(r, true);
        return out(r, service.list(browserSession.actor(r, a), null, p.limit(), p.cursor()));
    }

    @GetMapping("/api/v1/projects/{project}/member-invitations/{invitation}")
    ResponseEntity<?> inspect(
            @PathVariable String project,
            @PathVariable String invitation,
            HttpServletRequest r,
            Authentication a) {
        query(r, false);
        return out(r, service.inspect(browserSession.actor(r, a), uuid(project), uuid(invitation)));
    }

    @GetMapping("/api/v1/me/project-invitations/{invitation}")
    ResponseEntity<?> own(@PathVariable String invitation, HttpServletRequest r, Authentication a) {
        query(r, false);
        return out(r, service.inspect(browserSession.actor(r, a), null, uuid(invitation)));
    }

    @PostMapping("/api/v1/projects/{project}/member-invitations")
    ResponseEntity<?> issue(
            @PathVariable String project,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        query(r, false);
        shape(
                b,
                "principalId",
                "expectedManagementVersion",
                "expectedOwnerSetVersion",
                "confirmed");
        return out(
                r,
                service.issue(
                        browserSession.actor(r, a),
                        uuid(project),
                        uuid(text(b, "principalId")),
                        text(b, "expectedManagementVersion"),
                        text(b, "expectedOwnerSetVersion"),
                        header(r, "If-Match"),
                        confirmed(b),
                        header(r, "Idempotency-Key"),
                        RequestIdFilter.requestId(r)));
    }

    @PostMapping("/api/v1/me/project-invitations/{invitation}/response")
    ResponseEntity<?> respond(
            @PathVariable String invitation,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        query(r, false);
        if (b != null && b.isObject() && !b.has("expectedInvitationVersion"))
            throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        shape(b, "response", "expectedInvitationVersion", "confirmed");
        return out(
                r,
                service.respond(
                        browserSession.actor(r, a),
                        uuid(invitation),
                        text(b, "response"),
                        text(b, "expectedInvitationVersion"),
                        confirmed(b),
                        header(r, "Idempotency-Key"),
                        RequestIdFilter.requestId(r)));
    }

    @DeleteMapping("/api/v1/projects/{project}/member-invitations/{invitation}")
    ResponseEntity<?> revoke(
            @PathVariable String project,
            @PathVariable String invitation,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        query(r, false);
        if (b != null && b.isObject() && !b.has("expectedInvitationVersion"))
            throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        shape(b, "expectedInvitationVersion", "confirmed");
        return out(
                r,
                service.revoke(
                        browserSession.actor(r, a),
                        uuid(project),
                        uuid(invitation),
                        text(b, "expectedInvitationVersion"),
                        confirmed(b),
                        header(r, "Idempotency-Key"),
                        RequestIdFilter.requestId(r)));
    }

    @GetMapping("/api/v1/projects/{project}/members/{principal}/removal-impact")
    ResponseEntity<?> impact(
            @PathVariable String project,
            @PathVariable String principal,
            HttpServletRequest r,
            Authentication a) {
        query(r, false);
        return out(r, service.impact(browserSession.actor(r, a), uuid(project), uuid(principal)));
    }

    @GetMapping("/api/v1/projects/{project}/membership-exit-impact")
    ResponseEntity<?> exitImpact(
            @PathVariable String project, HttpServletRequest r, Authentication a) {
        query(r, false);
        return out(r, service.exitImpact(browserSession.actor(r, a), uuid(project)));
    }

    @PostMapping("/api/v1/projects/{project}/membership-exit")
    ResponseEntity<?> leave(
            @PathVariable String project,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        query(r, false);
        shape(b, "expectedManagementVersion", "expectedOwnerSetVersion", "confirmed");
        return out(
                r,
                service.leave(
                        browserSession.actor(r, a),
                        uuid(project),
                        text(b, "expectedManagementVersion"),
                        text(b, "expectedOwnerSetVersion"),
                        null,
                        confirmed(b),
                        header(r, "Idempotency-Key"),
                        RequestIdFilter.requestId(r)));
    }

    @DeleteMapping("/api/v1/projects/{project}/members/{principal}")
    ResponseEntity<?> remove(
            @PathVariable String project,
            @PathVariable String principal,
            @RequestBody JsonNode b,
            HttpServletRequest r,
            Authentication a) {
        query(r, false);
        shape(
                b,
                "expectedManagementVersion",
                "expectedOwnerSetVersion",
                "revokeAdministrator",
                "reason",
                "confirmed");
        return out(
                r,
                service.remove(
                        browserSession.actor(r, a),
                        uuid(project),
                        uuid(principal),
                        text(b, "expectedManagementVersion"),
                        text(b, "expectedOwnerSetVersion"),
                        header(r, "If-Match"),
                        bool(b, "revokeAdministrator"),
                        b.get("reason").isNull() ? null : text(b, "reason"),
                        confirmed(b),
                        header(r, "Idempotency-Key"),
                        RequestIdFilter.requestId(r)));
    }

    @GetMapping("/api/v1/projects/{project}/member-targets")
    ResponseEntity<?> targets(
            @PathVariable String project, HttpServletRequest r, Authentication a) {
        var exact = r.getParameterMap().get("principals");
        if (exact != null) {
            if (r.getParameterMap().size() != 1 || exact.length != 1 || exact[0].length() > 739)
                invalid();
            return out(
                    r,
                    service.qualifyTargets(
                            browserSession.actor(r, a),
                            uuid(project),
                            Arrays.stream(exact[0].split(",", -1))
                                    .map(ProjectMembershipController::uuid)
                                    .toList()));
        }
        var p = query(r, true, true);
        return out(
                r,
                service.targets(
                        browserSession.actor(r, a),
                        uuid(project),
                        p.limit(),
                        p.cursor(),
                        r.getParameter("q")));
    }

    @GetMapping("/api/v1/me/project-operations/by-key")
    ResponseEntity<?> byKey(HttpServletRequest r, Authentication a) {
        query(r, false);
        return out(
                r, service.status(browserSession.actor(r, a), null, header(r, "Idempotency-Key")));
    }

    @GetMapping("/api/v1/me/project-operations/{operation}")
    ResponseEntity<?> status(
            @PathVariable String operation, HttpServletRequest r, Authentication a) {
        query(r, false);
        return out(r, service.status(browserSession.actor(r, a), uuid(operation), null));
    }

    private record Page(Integer limit, String cursor) {}

    private static Page query(HttpServletRequest r, boolean paged) {
        return query(r, paged, false);
    }

    private static Page query(HttpServletRequest r, boolean paged, boolean candidate) {
        var values = r.getParameterMap();
        Set<String> allowed =
                paged
                        ? (candidate ? Set.of("limit", "cursor", "q") : Set.of("limit", "cursor"))
                        : Set.of();
        if (values.keySet().stream().anyMatch(k -> !allowed.contains(k))
                || values.values().stream().anyMatch(v -> v.length != 1)) invalid();
        Integer limit = null;
        String cursor = r.getParameter("cursor");
        try {
            String raw = r.getParameter("limit");
            if (raw != null) {
                if (!raw.matches("-?[0-9]{1,10}")) invalid();
                limit = Integer.valueOf(raw);
            }
        } catch (NumberFormatException bad) {
            invalid();
        }
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]{1,2048}")) invalid();
        return new Page(limit, cursor);
    }

    private static String header(HttpServletRequest r, String name) {
        var values = Collections.list(r.getHeaders(name));
        if (values.size() > 1) invalid();
        return values.isEmpty() ? null : values.getFirst();
    }

    private static void shape(JsonNode b, String... names) {
        if (b == null
                || !b.isObject()
                || b.size() != names.length
                || Arrays.stream(names).anyMatch(n -> !b.has(n))) invalid();
    }

    private static String text(JsonNode b, String name) {
        if (!b.get(name).isString()) invalid();
        return b.get(name).stringValue();
    }

    private static boolean bool(JsonNode b, String name) {
        if (!b.get(name).isBoolean()) invalid();
        return b.get(name).booleanValue();
    }

    private static boolean confirmed(JsonNode b) {
        return bool(b, "confirmed");
    }

    private static UUID uuid(String s) {
        try {
            if (s == null
                    || !s.matches(
                            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
                invalid();
            return UUID.fromString(s);
        } catch (IllegalArgumentException bad) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static ResponseEntity<?> out(HttpServletRequest r, Object data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(r, data));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
