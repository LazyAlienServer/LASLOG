package org.las.log.identity.bff;

import java.io.IOException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Advances idle once on admitted application API requests, not on authentication or maintenance work. */
final class BrowserSessionActivityFilter extends OncePerRequestFilter {
    private final CustodyAuthorizedClientRepository clients;
    private final ApiErrorWriter errors;

    BrowserSessionActivityFilter(CustodyAuthorizedClientRepository clients, ApiErrorWriter errors) {
        this.clients = clients;
        this.errors = errors;
    }

    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/v1/");
    }

    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
            throws IOException, ServletException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof OAuth2AuthenticationToken auth) {
            try {
                clients.touchBrowserActivity(auth, request);
            } catch (SecurityStateException denied) {
                SecurityContextHolder.clearContext();
                errors.write(request, response, CustodyAuthorizedClientRepository.confirmedEnded(request)
                        ? ApiErrorCode.SESSION_EXPIRED : ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
