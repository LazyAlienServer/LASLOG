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
public final class EntitlementGovernanceController {
    private final EntitlementGovernanceService service;
    private final WhitelistCooldown cooldowns;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public EntitlementGovernanceController(
            EntitlementGovernanceService service,
            WhitelistCooldown cooldowns,
            BrowserSessionAccess browserSession,
            ApiErrorWriter errors) {
        this.service = service;
        this.cooldowns = cooldowns;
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
                        setValue(reference(value));
                    }
                });
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/targets/{principal}")
    public ResponseEntity<?> target(
            @PathVariable UUID server,
            @PathVariable UUID principal,
            HttpServletRequest request,
            Authentication auth) {
        return response(
                request, service.target(browserSession.actor(request, auth), server, principal));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/support/me")
    public ResponseEntity<?> support(
            @PathVariable UUID server, HttpServletRequest request, Authentication auth) {
        return response(request, service.ownSupport(browserSession.actor(request, auth), server));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/{entitlement}")
    public ResponseEntity<?> detail(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            HttpServletRequest request,
            Authentication auth) {
        return detail(service.detail(browserSession.actor(request, auth), server, entitlement));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/{entitlement}/me")
    public ResponseEntity<?> own(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            HttpServletRequest request,
            Authentication auth) {
        return detail(service.own(browserSession.actor(request, auth), server, entitlement));
    }

    @PostMapping("/api/v1/servers/{server}/entitlements")
    public ResponseEntity<?> grant(
            @PathVariable UUID server,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "principalId", "expiresAt", "reason", "confirmed");
        return response(
                request,
                service.grant(
                        browserSession.actor(request, auth),
                        server,
                        reference(text(body, "principalId")),
                        expiry(body.get("expiresAt")),
                        text(body, "reason"),
                        confirmed(body),
                        expected,
                        key,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/{entitlement}/removal-impact")
    public ResponseEntity<?> removalImpact(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            HttpServletRequest request,
            Authentication auth) {
        if (!request.getParameterMap().isEmpty())
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(
                request,
                service.removalImpact(browserSession.actor(request, auth), server, entitlement));
    }

    @PostMapping("/api/v1/servers/{server}/entitlements/{entitlement}/remove")
    public ResponseEntity<?> remove(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "reason", "confirmed");
        return ending(
                request,
                service.removeOutcome(
                        browserSession.actor(request, auth),
                        server,
                        entitlement,
                        text(body, "reason"),
                        confirmed(body),
                        expected,
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/servers/{server}/entitlements/{entitlement}/surrender")
    public ResponseEntity<?> surrender(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "confirmed");
        return ending(
                request,
                service.surrenderOutcome(
                        browserSession.actor(request, auth),
                        server,
                        entitlement,
                        confirmed(body),
                        expected,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/{entitlement}/execution")
    public ResponseEntity<?> execution(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            HttpServletRequest request,
            Authentication auth) {
        return response(
                request,
                service.executionStatus(
                        browserSession.actor(request, auth), server, entitlement, false));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/{entitlement}/execution/me")
    public ResponseEntity<?> ownExecution(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            HttpServletRequest request,
            Authentication auth) {
        return response(
                request,
                service.executionStatus(
                        browserSession.actor(request, auth), server, entitlement, true));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/{entitlement}/extensions")
    public ResponseEntity<?> extensions(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            HttpServletRequest request,
            Authentication auth) {
        return response(
                request,
                service.extensions(
                        browserSession.actor(request, auth), server, entitlement, false));
    }

    @GetMapping("/api/v1/servers/{server}/entitlements/{entitlement}/extensions/me")
    public ResponseEntity<?> ownExtensions(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            HttpServletRequest request,
            Authentication auth) {
        return response(
                request,
                service.extensions(browserSession.actor(request, auth), server, entitlement, true));
    }

    @PostMapping("/api/v1/servers/{server}/entitlements/{entitlement}/extend")
    public ResponseEntity<?> extend(
            @PathVariable UUID server,
            @PathVariable UUID entitlement,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "expiresAt", "reason", "confirmed");
        return response(
                request,
                service.extend(
                        browserSession.actor(request, auth),
                        server,
                        entitlement,
                        expiry(body.get("expiresAt")),
                        text(body, "reason"),
                        confirmed(body),
                        expected,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/admin/servers/{server}/cooldowns/targets/{principal}")
    public ResponseEntity<?> cooldown(
            @PathVariable UUID server,
            @PathVariable UUID principal,
            HttpServletRequest request,
            Authentication auth) {
        return response(
                request, cooldowns.inspect(browserSession.actor(request, auth), server, principal));
    }

    @PostMapping("/api/v1/admin/servers/{server}/cooldowns/targets/{principal}/end")
    public ResponseEntity<?> endCooldown(
            @PathVariable UUID server,
            @PathVariable UUID principal,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest request,
            Authentication auth) {
        shape(body, "reason", "confirmed", "expectedImpactDigest");
        return response(
                request,
                cooldowns.end(
                        browserSession.actor(request, auth),
                        server,
                        principal,
                        text(body, "reason"),
                        confirmed(body),
                        expected,
                        text(body, "expectedImpactDigest"),
                        RequestIdFilter.requestId(request)));
    }

    private static UUID reference(String value) {
        if (value == null
                || !value.matches(
                        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))
            invalid();
        return UUID.fromString(value);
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

    private static boolean confirmed(JsonNode body) {
        if (!body.get("confirmed").isBoolean()) invalid();
        return body.get("confirmed").booleanValue();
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

    private static ResponseEntity<EntitlementGovernanceService.Detail> detail(
            EntitlementGovernanceService.Detail body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .eTag(
                        TextRepresentation.etag(
                                body.revision(),
                                body.expiredTextFields(),
                                TextRepresentation.ENTITLEMENT))
                .body(body);
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(HttpServletRequest request, T body) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, body));
    }

    private static ResponseEntity<?> ending(
            HttpServletRequest request, EntitlementGovernanceService.Ended result) {
        return ResponseEntity.status(
                        result.execution().state().equals("ENFORCEMENT_PENDING") ? 202 : 200)
                .cacheControl(CacheControl.noStore())
                .header("X-Game-Execution", result.execution().state())
                .body(ApiResponse.of(request, result.detail()));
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
