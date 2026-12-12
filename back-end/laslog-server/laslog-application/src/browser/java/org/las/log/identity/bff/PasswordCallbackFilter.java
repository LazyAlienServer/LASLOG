package org.las.log.identity.bff;

import java.io.IOException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

final class PasswordCallbackFilter extends OncePerRequestFilter {
    private final PasswordReauthentication reauth;
    private final ApiErrorWriter errors;
    private final BrowserAuthFailureHandler authFailures;
    PasswordCallbackFilter(PasswordReauthentication reauth, ApiErrorWriter errors, BrowserAuthFailureHandler authFailures) {
        this.reauth = reauth; this.errors = errors; this.authFailures = authFailures;
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var previous = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(request, response));
        try {
            if ("/oauth2/authorization/las-sso".equals(request.getRequestURI())) reauth.requireStart(request);
            if ("/login/oauth2/code/las-sso".equals(request.getRequestURI())) {
                boolean callback = reauth.prepareCallback(request);
                if (!callback && SecurityContextHolder.getContext().getAuthentication() instanceof OAuth2AuthenticationToken) {
                    authFailures.handleCallbackStageError(request, response, BrowserAuthFailureHandler.Stage.CALLBACK_PRECHECK,
                            "ALREADY_AUTHENTICATED_CALLBACK", ApiErrorCode.AUTHENTICATION_FAILED, false);
                    return;
                }
            }
            chain.doFilter(request, response);
        } catch (SecurityStateException rejected) {
            boolean passwordCallback = reauth.isCallback(request);
            if (passwordCallback) reauth.failed(request, response);
            if (!passwordCallback && authFailures.isAuthNavigationPath(request)) {
                authFailures.handleCallbackStageError(request, response, BrowserAuthFailureHandler.Stage.CALLBACK_PRECHECK,
                        "SECURITY_STATE_UNAVAILABLE", ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE, false);
            } else {
                errors.write(request, response, passwordCallback ? ApiErrorCode.RECENT_AUTHENTICATION_REQUIRED
                        : ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
            }
        } finally { org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(previous); }
    }
}
