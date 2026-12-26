package org.las.log.platform.entry;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ApiResponse;
import org.las.log.api.RequestIdFilter;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.AdminHistoryRequest;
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
public final class EntryController {
    private final PlatformEntryService service;
    private final InvitationHistory history;
    private final BrowserSessionAccess browserSession;
    private final org.las.log.api.ApiErrorWriter errors;

    public EntryController(
            PlatformEntryService service,
            InvitationHistory history,
            BrowserSessionAccess browserSession,
            org.las.log.api.ApiErrorWriter errors) {
        this.service = service;
        this.history = history;
        this.browserSession = browserSession;
        this.errors = errors;
    }

    @GetMapping("/api/v1/entry-state")
    public ResponseEntity<ApiResponse<PlatformEntryService.EntryState>> entry(
            HttpServletRequest request, Authentication authentication) {
        return response(
                request,
                service.entry(actor(request, authentication), RequestIdFilter.requestId(request)));
    }

    @PostMapping(path = "/api/v1/invitations/inspect", consumes = "application/json")
    public ResponseEntity<ApiResponse<PlatformEntryService.Inspect>> inspect(
            HttpServletRequest request, Authentication auth) {
        if (request.getQueryString() != null) invalid();
        var body = org.las.log.api.BoundedBrowserJson.read(request, 1024);
        if (body == null
                || !body.isObject()
                || body.size() != 1
                || !body.has("token")
                || !body.get("token").isString()) invalid();
        return response(
                request,
                service.inspect(
                        actor(request, auth),
                        body.get("token").stringValue(),
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping(path = "/api/v1/invitations/redeem", consumes = "application/json")
    public ResponseEntity<ApiResponse<PlatformEntryService.Redeemed>> redeem(
            HttpServletRequest request, Authentication auth) {
        if (request.getQueryString() != null) invalid();
        JsonNode body = org.las.log.api.BoundedBrowserJson.read(request, 8192);
        if (body == null
                || !body.isObject()
                || !body.has("token")
                || !body.get("token").isString()
                || !body.has("confirmed")
                || !body.get("confirmed").isBoolean()) invalid();
        for (var field : body.properties())
            if (!java.util.Set.of("token", "confirmed", "serverConsents").contains(field.getKey()))
                invalid();
        var consents =
                body.has("serverConsents")
                        ? InvitationRequests.consents(body.get("serverConsents"))
                        : List.<MemberInvitationOwner.Consent>of();
        return response(
                request,
                service.redeem(
                        actor(request, auth),
                        body.get("token").stringValue(),
                        body.get("confirmed").booleanValue(),
                        consents,
                        RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/admin/invitations")
    public ResponseEntity<ApiResponse<PlatformEntryService.Issued>> issue(
            @RequestBody JsonNode body,
            @RequestHeader("Idempotency-Key") String key,
            HttpServletRequest request,
            Authentication auth) {
        var command = InvitationRequests.issue(body);
        return response(
                request,
                service.issue(
                        actor(request, auth), command, key, RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/admin/invitations")
    public ResponseEntity<ApiResponse<AdminHistoryPage<InvitationHistory.Invitation>>> history(
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) UUID issuerPrincipalId,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) Instant createdFrom,
            @RequestParam(required = false) Instant createdBefore,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String cursor,
            HttpServletRequest request,
            Authentication auth) {
        AdminHistoryRequest.only(
                request,
                "kind",
                "issuerPrincipalId",
                "state",
                "createdFrom",
                "createdBefore",
                "limit",
                "cursor");
        return response(
                request,
                history.list(
                        actor(request, auth),
                        new InvitationHistory.Filter(
                                kind, issuerPrincipalId, state, createdFrom, createdBefore),
                        limit,
                        cursor,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/admin/invitations/{id}/redemptions")
    public ResponseEntity<ApiResponse<InvitationHistory.Redemptions>> redemptions(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String cursor,
            HttpServletRequest request,
            Authentication auth) {
        AdminHistoryRequest.only(request, "limit", "cursor");
        return response(
                request,
                history.redemptions(
                        actor(request, auth),
                        id,
                        limit,
                        cursor,
                        RequestIdFilter.requestId(request)));
    }

    @GetMapping("/api/v1/admin/invitations/{id}")
    public ResponseEntity<ApiResponse<PlatformEntryService.Inspect>> detail(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(
                request,
                service.administratorDetail(
                        actor(request, auth), id, RequestIdFilter.requestId(request)));
    }

    @PostMapping("/api/v1/admin/invitations/{id}/revoke")
    public ResponseEntity<Void> revoke(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        service.revoke(actor(request, auth), id, RequestIdFilter.requestId(request));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/api/v1/me/invitation-redemptions/{id}")
    public ResponseEntity<ApiResponse<PlatformEntryService.Bundle>> bundle(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        return response(
                request,
                service.ownBundle(actor(request, auth), id, RequestIdFilter.requestId(request)));
    }

    @PostMapping(
            path = "/api/v1/me/invitation-redemptions/{id}/server-consents",
            consumes = "application/json")
    public ResponseEntity<ApiResponse<PlatformEntryService.Bundle>> consent(
            @PathVariable UUID id, HttpServletRequest request, Authentication auth) {
        if (request.getQueryString() != null) invalid();
        var body = org.las.log.api.BoundedBrowserJson.read(request, 8192);
        if (body == null
                || !body.isObject()
                || body.size() != 3
                || !body.has("revision")
                || !body.has("changes")
                || !body.has("confirmed")
                || !body.get("confirmed").isBoolean()
                || !body.get("confirmed").booleanValue()) invalid();
        return response(
                request,
                service.updateConsents(
                        actor(request, auth),
                        id,
                        InvitationRequests.revision(body),
                        InvitationRequests.consents(body.get("changes")),
                        RequestIdFilter.requestId(request)));
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }

    private EntryActor actor(HttpServletRequest request, Authentication auth) {
        try {
            return browserSession.actor(request, auth);
        } catch (org.las.log.identity.session.SecurityStateException unavailable) {
            throw new ApiException(BrowserSessionAccess.sessionError(request));
        }
    }

    @ExceptionHandler(ApiException.class)
    public void rejected(
            HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response,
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

    @ExceptionHandler(org.las.log.identity.access.SsoStateUnavailableException.class)
    public void ssoUnavailable(
            HttpServletRequest request,
            jakarta.servlet.http.HttpServletResponse response,
            org.las.log.identity.access.SsoStateUnavailableException failure)
            throws java.io.IOException {
        errors.write(request, response, ApiErrorCode.SSO_STATE_UNAVAILABLE);
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(
            HttpServletRequest request, T value) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, value));
    }
}
