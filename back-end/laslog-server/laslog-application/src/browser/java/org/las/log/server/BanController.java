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
public final class BanController {
    private final BanService service;
    private final BrowserSessionAccess browserSession;
    private final ApiErrorWriter errors;

    public BanController(
            BanService service, BrowserSessionAccess browserSession, ApiErrorWriter errors) {
        this.service = service;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @InitBinder
    public void canonical(org.springframework.web.bind.WebDataBinder binder) {
        binder.registerCustomEditor(
                UUID.class,
                new java.beans.PropertyEditorSupport() {
                    @Override
                    public void setAsText(String value) {
                        setValue(reference(value));
                    }
                });
    }

    @GetMapping("/api/v1/servers/{server}/bans/targets/{principal}")
    public ResponseEntity<?> target(
            @PathVariable UUID server,
            @PathVariable UUID principal,
            HttpServletRequest req,
            Authentication auth) {
        return response(req, service.target(browserSession.actor(req, auth), server, principal));
    }

    @GetMapping("/api/v1/servers/{server}/bans/targets/{principal}/impact")
    public ResponseEntity<?> createImpact(
            @PathVariable UUID server,
            @PathVariable UUID principal,
            HttpServletRequest req,
            Authentication auth) {
        if (!req.getParameterMap().isEmpty()) throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        return response(
                req, service.createImpact(browserSession.actor(req, auth), server, principal));
    }

    @GetMapping("/api/v1/servers/{server}/bans/me")
    public ResponseEntity<?> own(
            @PathVariable UUID server, HttpServletRequest req, Authentication auth) {
        return response(req, service.own(browserSession.actor(req, auth), server));
    }

    @GetMapping("/api/v1/servers/{server}/bans/{ban}")
    public ResponseEntity<?> detail(
            @PathVariable UUID server,
            @PathVariable UUID ban,
            HttpServletRequest req,
            Authentication auth) {
        var row = service.detail(browserSession.actor(req, auth), server, ban);
        return detail(
                row,
                TextRepresentation.etag(
                        row.revision(), row.expiredTextFields(), TextRepresentation.BAN));
    }

    @PostMapping("/api/v1/servers/{server}/bans")
    public ResponseEntity<?> create(
            @PathVariable UUID server,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            HttpServletRequest req,
            Authentication auth) {
        shape(body, "principalId", "reason", "expiresAt", "confirmed");
        return org.las.log.gateway.execution.GameExecutionResponse.of(
                req,
                service.createOutcome(
                        browserSession.actor(req, auth),
                        server,
                        reference(text(body, "principalId")),
                        text(body, "reason"),
                        expiry(body.get("expiresAt")),
                        confirmed(body),
                        expected,
                        key));
    }

    @GetMapping("/api/v1/servers/{server}/bans/{ban}/execution")
    public ResponseEntity<?> execution(
            @PathVariable UUID server,
            @PathVariable UUID ban,
            HttpServletRequest req,
            Authentication auth) {
        return response(
                req, service.executionStatus(browserSession.actor(req, auth), server, ban, false));
    }

    @GetMapping("/api/v1/servers/{server}/bans/{ban}/execution/me")
    public ResponseEntity<?> ownExecution(
            @PathVariable UUID server,
            @PathVariable UUID ban,
            HttpServletRequest req,
            Authentication auth) {
        return response(
                req, service.executionStatus(browserSession.actor(req, auth), server, ban, true));
    }

    @PostMapping("/api/v1/servers/{server}/bans/{ban}/lift")
    public ResponseEntity<?> lift(
            @PathVariable UUID server,
            @PathVariable UUID ban,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest req,
            Authentication auth) {
        shape(body, "reason", "confirmed");
        return response(
                req,
                service.lift(
                        browserSession.actor(req, auth),
                        server,
                        ban,
                        text(body, "reason"),
                        confirmed(body),
                        expected));
    }

    @GetMapping("/api/v1/servers/{server}/bans/{ban}/appeals/me")
    public ResponseEntity<?> ownAppeals(
            @PathVariable UUID server,
            @PathVariable UUID ban,
            HttpServletRequest req,
            Authentication auth) {
        return response(req, service.ownAppeals(browserSession.actor(req, auth), server, ban));
    }

    @PostMapping("/api/v1/servers/{server}/bans/{ban}/appeals")
    public ResponseEntity<?> appeal(
            @PathVariable UUID server,
            @PathVariable UUID ban,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            HttpServletRequest req,
            Authentication auth) {
        shape(body, "statement", "confirmed");
        return response(
                req,
                service.submitAppeal(
                        browserSession.actor(req, auth),
                        server,
                        ban,
                        text(body, "statement"),
                        confirmed(body),
                        expected,
                        key));
    }

    @GetMapping("/api/v1/servers/{server}/appeals/review-queue")
    public ResponseEntity<?> queue(
            @PathVariable UUID server, HttpServletRequest req, Authentication auth) {
        return response(req, service.queue(browserSession.actor(req, auth), server));
    }

    @GetMapping("/api/v1/servers/{server}/appeals/{appeal}")
    public ResponseEntity<?> appealDetail(
            @PathVariable UUID server,
            @PathVariable UUID appeal,
            HttpServletRequest req,
            Authentication auth) {
        var row = service.appealDetail(browserSession.actor(req, auth), server, appeal, false);
        return detail(
                row,
                TextRepresentation.etag(
                        row.revision(), row.expiredTextFields(), TextRepresentation.APPEAL));
    }

    @GetMapping("/api/v1/servers/{server}/appeals/{appeal}/me")
    public ResponseEntity<?> ownAppeal(
            @PathVariable UUID server,
            @PathVariable UUID appeal,
            HttpServletRequest req,
            Authentication auth) {
        var row = service.appealDetail(browserSession.actor(req, auth), server, appeal, true);
        return detail(
                row,
                TextRepresentation.etag(
                        row.revision(), row.expiredTextFields(), TextRepresentation.APPEAL));
    }

    @PostMapping("/api/v1/servers/{server}/appeals/{appeal}/withdraw")
    public ResponseEntity<?> withdraw(
            @PathVariable UUID server,
            @PathVariable UUID appeal,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest req,
            Authentication auth) {
        shape(body, "confirmed");
        return response(
                req,
                service.withdraw(
                        browserSession.actor(req, auth),
                        server,
                        appeal,
                        confirmed(body),
                        expected));
    }

    @PostMapping("/api/v1/servers/{server}/appeals/{appeal}/review")
    public ResponseEntity<?> review(
            @PathVariable UUID server,
            @PathVariable UUID appeal,
            @RequestBody JsonNode body,
            @RequestHeader(value = "If-Match", required = false) String expected,
            HttpServletRequest req,
            Authentication auth) {
        shape(body, "decision", "note", "expectedBanRevision", "confirmed");
        if (!body.get("note").isNull() && !body.get("note").isString()) invalid();
        return response(
                req,
                service.review(
                        browserSession.actor(req, auth),
                        server,
                        appeal,
                        text(body, "decision"),
                        body.get("note").isNull() ? null : text(body, "note"),
                        text(body, "expectedBanRevision"),
                        confirmed(body),
                        expected));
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
        } catch (java.time.DateTimeException bad) {
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        }
    }

    private static <T> ResponseEntity<T> detail(T row, String etag) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag(etag).body(row);
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(HttpServletRequest req, T row) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(req, row));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    @ExceptionHandler(ApiException.class)
    public void denied(
            HttpServletRequest req,
            HttpServletResponse res,
            Authentication auth,
            ApiException denied)
            throws java.io.IOException {
        if (denied.code() == ApiErrorCode.SSO_ACCESS_DENIED
                || denied.code() == ApiErrorCode.SESSION_EXPIRED) {
            try {
                browserSession.endCurrent(auth, req, res);
            } catch (RuntimeException unavailable) {
                errors.write(req, res, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return;
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
        errors.write(req, res, denied.code());
    }

    @ExceptionHandler(org.las.log.identity.session.SecurityStateException.class)
    public void session(HttpServletRequest req, HttpServletResponse res)
            throws java.io.IOException {
        errors.write(req, res, BrowserSessionAccess.sessionError(req));
    }

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void unavailable(HttpServletRequest req, HttpServletResponse res)
            throws java.io.IOException {
        errors.write(req, res, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }
}
