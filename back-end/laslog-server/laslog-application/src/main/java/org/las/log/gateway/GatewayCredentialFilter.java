package org.las.log.gateway;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Collections;
import org.las.log.api.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public final class GatewayCredentialFilter extends OncePerRequestFilter {
    private final GatewayServiceIdentity identities;
    private final GatewayProperties properties;
    private final ApiErrorWriter errors;
    public GatewayCredentialFilter(GatewayServiceIdentity identities,GatewayProperties properties,ApiErrorWriter errors) {
        this.identities=identities;this.properties=properties;this.errors=errors;
    }
    // Deferred poll responses redispatch without a persisted security context. Reauthenticate the
    // original Bearer on ASYNC too;never permit redispatch merely because a request once passed.
    @Override protected boolean shouldNotFilterAsyncDispatch(){return false;}
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws IOException,ServletException {
        try {
            if(!request.isSecure() && !(properties.developmentLoopbackHttp() && java.util.Set.of("127.0.0.1","::1","0:0:0:0:0:0:0:1").contains(request.getRemoteAddr()))) {
                errors.write(request,response,ApiErrorCode.AUTHENTICATION_REQUIRED);return;
            }
            var headers=Collections.list(request.getHeaders("Authorization"));
            if(headers.size()!=1 || !headers.getFirst().matches("(?i:Bearer) [0-9a-f-]{36}\\.[A-Za-z0-9_-]{43}")) {
                errors.write(request,response,ApiErrorCode.AUTHENTICATION_REQUIRED);return;
            }
            final GatewayServiceIdentity.Proof proof;
            try { proof=identities.authenticate(headers.getFirst().substring(7)); }
            catch(ApiException denied) {errors.write(request,response,denied.code());return;}
            catch(RuntimeException unavailable) {errors.write(request,response,ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);return;}
            var context=SecurityContextHolder.createEmptyContext();context.setAuthentication(new GatewayAuthentication(proof));
            SecurityContextHolder.setContext(context);chain.doFilter(request,response);
        } finally {SecurityContextHolder.clearContext();}
    }
}
