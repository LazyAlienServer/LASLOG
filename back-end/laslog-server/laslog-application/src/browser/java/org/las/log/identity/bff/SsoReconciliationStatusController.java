package org.las.log.identity.bff;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.ApiResponse;
import org.las.log.authorization.PeopleAdmission;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoReconciliationService;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Safe aggregate operations data, never a subject list or business permission claim. */
@RestController
@ConditionalOnProperty(prefix = "laslog.sso-reconciliation", name = "enabled", havingValue = "true")
public final class SsoReconciliationStatusController {
    private final SsoReconciliationService service;
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final BrowserSessionAccess browserSession;
    private final EntryMapper entry;

    public SsoReconciliationStatusController(
            SsoReconciliationService service,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            BrowserSessionAccess browserSession,
            EntryMapper entry) {
        this.service = service;
        this.access = access;
        this.sessions = sessions;
        this.browserSession = browserSession;
        this.entry = entry;
    }

    @GetMapping("/api/v1/admin/sso-reconciliation/status")
    public ResponseEntity<ApiResponse<SsoReconciliationService.Status>> status(
            HttpServletRequest request, Authentication authentication) {
        var actor = browserSession.actor(request, authentication);
        var observed = access.current(actor.subject());
        if (!observed.issuer().equals(actor.issuer())) throw new SsoStateUnavailableException();
        if (observed.state().decision() != SsoAccessState.Decision.ALLOWED) {
            throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        }
        var status =
                access.withCurrent(
                        observed,
                        () ->
                                sessions.withCurrentLogin(
                                        actor.login(),
                                        login -> {
                                            if (!login.subject().equals(actor.subject())
                                                    || !login.issuer().equals(observed.issuer())) {
                                                throw new ApiException(
                                                        ApiErrorCode.AUTHENTICATION_REQUIRED);
                                            }
                                            if (entry.pinLoginEpoch(
                                                            login.loginId(),
                                                            login.processGeneration(),
                                                            observed.state().stateEpoch())
                                                    != 1) {
                                                throw new ApiException(
                                                        ApiErrorCode.SESSION_EXPIRED);
                                            }
                                            if (!entry.shareGate())
                                                throw new ApiException(
                                                        ApiErrorCode
                                                                .AUTHORIZATION_STATE_UNAVAILABLE);
                                            var principal =
                                                    entry.findPrincipal(
                                                            login.issuer(), actor.subject());
                                            if (principal == null
                                                    || principal.terminal()
                                                    || !entry.activeAdministrator(principal.id())) {
                                                throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                                            }
                                            if (!entry.shareProfile(principal.id()))
                                                throw new ApiException(
                                                        ApiErrorCode
                                                                .AUTHORIZATION_STATE_UNAVAILABLE);
                                            PeopleAdmission.requireCaller(
                                                    entry.profileWithReadiness(principal.id())
                                                            .ready());
                                            return service.status();
                                        }));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(request, status));
    }
}
