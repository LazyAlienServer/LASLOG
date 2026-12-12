package org.las.log.identity.bff;

import java.io.IOException;
import java.util.Set;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.springframework.web.filter.OncePerRequestFilter;

/** Origin and route validation precede CSRF/logout/authorization side effects. */
final class BrowserBoundaryFilter extends OncePerRequestFilter {
    private final BffProperties policy;
    private final ApiErrorWriter errors;
    private final BrowserSessionPersistence persistence;
    BrowserBoundaryFilter(BffProperties policy, ApiErrorWriter errors, BrowserSessionPersistence persistence) {
        this.policy = policy; this.errors = errors; this.persistence = persistence;
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        response.setHeader("Referrer-Policy", "no-referrer");
        if (path.startsWith("/api/auth/") || path.startsWith("/oauth2/authorization/")
                || path.startsWith("/login/oauth2/") || path.equals("/logged-out")) {
            response.setHeader("Cache-Control", "no-store");
        }
        boolean browserWrite = !Set.of("GET", "HEAD", "OPTIONS", "TRACE").contains(request.getMethod())
                && !("POST".equals(request.getMethod()) && path.equals("/internal/oidc/backchannel-logout"));
        var origins = java.util.Collections.list(request.getHeaders("Origin"));
        if ((browserWrite || path.equals("/api/auth/csrf")) && (origins.size() > 1
                || (origins.isEmpty() ? browserWrite : !policy.publicOrigin().toString().equals(origins.getFirst()))
                || "cross-site".equals(request.getHeader("Sec-Fetch-Site")))) {
            errors.write(request, response, ApiErrorCode.ORIGIN_INVALID); return;
        }
        if (path.equals("/api/auth/login") || path.equals("/oauth2/authorization/las-sso")) {
            String[] returns = request.getParameterValues("returnTo");
            if (returns != null && (returns.length != 1 || !org.las.log.api.BrowserReturnPaths.login(returns[0]))) {
                errors.write(request, response, ApiErrorCode.INVALID_REQUEST); return;
            }
            String[] persists = request.getParameterValues("persist");
            if (persists != null) {
                if (persists.length != 1 || !Set.of("true", "false").contains(persists[0])) {
                    errors.write(request, response, ApiErrorCode.INVALID_REQUEST); return;
                }
                persistence.captureIntent(request, "true".equals(persists[0]));
            } else if (path.equals("/api/auth/login")) {
                persistence.captureIntent(request, false);
            }
        }
        if (path.equals("/logged-out")) {
            String[] states = request.getParameterValues("state");
            if (!"GET".equals(request.getMethod()) || states == null || states.length != 1
                    || !states[0].matches("[A-Za-z0-9_-]{43}")) {
                errors.write(request, response, ApiErrorCode.INVALID_REQUEST); return;
            }
        }
        try {
            if (path.equals("/logged-out")) {
                var session = request.getSession(false);
                if (session == null) { errors.write(request, response, ApiErrorCode.INVALID_REQUEST); return; }
                synchronized (session) {
                    try { session.getCreationTime(); }
                    catch (IllegalStateException ended) { errors.write(request, response, ApiErrorCode.INVALID_REQUEST); return; }
                    chain.doFilter(request, response);
                }
            } else chain.doFilter(request, response);
        }
        catch (org.las.log.identity.session.SecurityStateException failure) {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
            errors.write(request, response, ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE);
        }
    }
}
