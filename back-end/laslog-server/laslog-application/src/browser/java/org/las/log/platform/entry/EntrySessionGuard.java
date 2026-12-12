package org.las.log.platform.entry;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.bff.BrowserSessionAccess;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;

/** Opt-in onboarding callback binds the login to current service epoch, without creating entry. */
public final class EntrySessionGuard {
    private final BrowserLoginAuthority browser;
    private final BrowserSessionAccess browserSession;
    private final EntryMapper mapper;
    EntrySessionGuard(SsoAccessObservationService access,SessionTokenCustody sessions,BrowserSessionAccess browserSession,EntryMapper mapper,String issuer) {
        this.browser=new BrowserLoginAuthority(mapper,sessions,access,issuer);this.browserSession=browserSession;this.mapper=mapper;
    }
    public void verify(HttpServletRequest request,Authentication auth) {
        var actor=browserSession.actor(request,auth);
        java.util.function.Supplier<Void> check=()->{
            if(!mapper.shareGate())throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
            var principal=mapper.findPrincipal(actor.issuer(),actor.subject());
            if(principal!=null) {
                if(principal.terminal())throw new ApiException(ApiErrorCode.SSO_ACCESS_DENIED);
                var profile=mapper.profile(principal.id());
                if(profile!=null && profile.suspended())throw new ApiException(ApiErrorCode.PLATFORM_ACCESS_SUSPENDED);
            }
            return null;
        };
        if("/api/auth/session".equals(request.getRequestURI()))browser.ordinary(actor,check);
        else browser.qualified(actor,check);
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
                    try{browserSession.endCurrent(auth,request,response);}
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
