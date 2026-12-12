package org.las.log.identity.bff;

import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.*;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

/** Safe aggregate operations data, never a subject list or business permission claim. */
@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(prefix="laslog.sso-reconciliation",name="enabled",havingValue="true")
public final class SsoReconciliationStatusController {
    private final SsoReconciliationService service;private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;private final CustodyAuthorizedClientRepository clients;private final EntryMapper entry;
    public SsoReconciliationStatusController(SsoReconciliationService service,SsoAccessObservationService access,
            SessionTokenCustody sessions,CustodyAuthorizedClientRepository clients,EntryMapper entry){this.service=service;this.access=access;this.sessions=sessions;this.clients=clients;this.entry=entry;}
    @GetMapping("/api/v1/admin/sso-reconciliation/status")
    public ResponseEntity<ApiResponse<SsoReconciliationService.Status>> status(HttpServletRequest request,Authentication authentication){
        if(!(authentication instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        UUID subject=UUID.fromString(user.getSubject());var observed=access.current(subject);
        if(!observed.issuer().equals(user.getIssuer().toString()))throw new SsoStateUnavailableException();
        if(observed.state().decision()!=SsoAccessState.Decision.ALLOWED)throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var handle=clients.currentLogin(authentication,request);
        var status=access.withCurrent(observed,()->sessions.withCurrentLogin(handle,login->{
            if(!login.subject().equals(subject) || !login.issuer().equals(observed.issuer()))throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
            if(entry.pinLoginEpoch(login.loginId(),login.processGeneration(),observed.state().stateEpoch())!=1)throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
            if(!entry.shareGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var principal=entry.findPrincipal(login.issuer(),subject);if(principal==null || principal.terminal() || !entry.activeAdministrator(principal.id()))throw new ApiException(ApiErrorCode.ACCESS_DENIED);
            if(!entry.shareProfile(principal.id()))throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            org.las.log.authorization.PeopleAdmission.requireCaller(entry.profileWithReadiness(principal.id()).ready());
            return service.status();
        }));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(request,status));
    }
}
