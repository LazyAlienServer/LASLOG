package org.las.log.platform.entry;

import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/** Opt-in onboarding callback binds the login to current service epoch, without creating entry. */
public final class EntrySessionGuard {
    private final SsoAccessObservationService access;
    private final SessionTokenCustody sessions;
    private final CustodyAuthorizedClientRepository clients;
    private final EntryMapper mapper;
    EntrySessionGuard(SsoAccessObservationService access,SessionTokenCustody sessions,CustodyAuthorizedClientRepository clients,EntryMapper mapper) {
        this.access=access;this.sessions=sessions;this.clients=clients;this.mapper=mapper;
    }
    public void verify(HttpServletRequest request,Authentication auth) {
        if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user)) throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        var observation=access.current(UUID.fromString(user.getSubject()));
        if(!observation.issuer().equals(user.getIssuer().toString())) throw new SsoStateUnavailableException();
        if(observation.state().decision()!=SsoAccessState.Decision.ALLOWED) throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
        var handle=clients.currentLogin(auth,request);
        access.withCurrent(observation,()->sessions.withCurrentLogin(handle,login->{
            if(mapper.pinLoginEpoch(login.loginId(),login.processGeneration(),observation.state().stateEpoch())!=1) throw new ApiException(ApiErrorCode.SESSION_EXPIRED);
            if(!mapper.shareGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var principal=mapper.findPrincipal(login.issuer(),login.subject());
            if(principal!=null) {
                if(principal.terminal())throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                var profile=mapper.profile(principal.id());
                if(profile!=null && profile.suspended())throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
            }
            return null;
        }));
    }
    public org.springframework.web.filter.OncePerRequestFilter browserFilter(org.las.log.api.ApiErrorWriter errors) {
        return new org.springframework.web.filter.OncePerRequestFilter() {
            @Override protected void doFilterInternal(HttpServletRequest request,jakarta.servlet.http.HttpServletResponse response,
                    jakarta.servlet.FilterChain chain) throws java.io.IOException,jakarta.servlet.ServletException {
                String path=request.getRequestURI();
                if(!PROTECTED_AUTH.contains(path)
                        || !(org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() instanceof OAuth2AuthenticationToken auth)) {
                    chain.doFilter(request,response);return;
                }
                try {verify(request,auth);}
                catch(ApiException denied) {
                    if(denied.code()==ApiErrorCode.PLATFORM_ACCESS_SUSPENDED) {errors.write(request,response,denied.code());return;}
                    try{clients.removeAuthorizedClient("las-sso",auth,request,response);}
                    catch(RuntimeException failed){errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return;}
                    finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
                    errors.write(request,response,denied.code());return;
                }
                catch(SsoStateUnavailableException unavailable) {
                    errors.write(request,response,ApiErrorCode.SSO_STATE_UNAVAILABLE);return;
                }
                chain.doFilter(request,response);
            }
        };
    }
    private static final java.util.Set<String> PROTECTED_AUTH=java.util.Set.of("/api/auth/session","/api/auth/reauthenticate","/api/auth/recent-password");
}
