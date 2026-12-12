package org.las.log.identity.bff;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import jakarta.servlet.http.HttpSession;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.security.oauth2.client.authentication.OAuth2LoginAuthenticationToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Single owner for per-browser persistent session cookie lifecycle.
 * Captures explicit login opt-in, binds it into the OAuth transaction, and rewrites outgoing
 * session cookies (including fixation and reauthentication rotations) with the remaining Max-Age.
 */
final class BrowserSessionPersistence {
    private static final String COOKIE_NAME = "__Host-laslog_session";
    private static final String PENDING_INTENT = BrowserSessionPersistence.class.getName() + ".pending";
    private static final String AUTH_ATTRIBUTE = BrowserSessionPersistence.class.getName() + ".persist";
    private final CustodyAuthorizedClientRepository clients;
    private final Clock clock;

    BrowserSessionPersistence(CustodyAuthorizedClientRepository clients, Clock clock) {
        this.clients = clients;
        this.clock = clock;
    }

    /** Captures explicit {@code persist=true|false} intent from /api/auth/login or /oauth2/authorization/las-sso. */
    void captureIntent(HttpServletRequest request, boolean persist) {
        HttpSession session = request.getSession(true);
        synchronized (session) {
            if (persist) {
                session.setAttribute(PENDING_INTENT, Boolean.TRUE);
            } else {
                session.removeAttribute(PENDING_INTENT);
            }
        }
    }

    /** Binds the captured persistence intent into the server-owned OAuth2AuthorizationRequest and clears pending state. */
    void customize(OAuth2AuthorizationRequest.Builder builder) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return;
        }
        HttpServletRequest request = attributes.getRequest();
        boolean persist = false;
        HttpSession session = request.getSession(false);
        if (session != null) {
            synchronized (session) {
                persist = Boolean.TRUE.equals(session.getAttribute(PENDING_INTENT));
                session.removeAttribute(PENDING_INTENT);
            }
        }
        if (persist) {
            builder.attributes(attrs -> attrs.put(AUTH_ATTRIBUTE, Boolean.TRUE));
        }
    }

    /** Reads the verified OAuth transaction persistence flag and passes it to custody establishment. */
    void verified(OAuth2LoginAuthenticationToken verified) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return;
        }
        boolean persist = Boolean.TRUE.equals(
                verified.getAuthorizationExchange().getAuthorizationRequest().getAttribute(AUTH_ATTRIBUTE));
        clients.verifiedInitialPersistent(attributes.getRequest(), persist);
    }

    /** Single response-side filter ensuring every issued/rotated session cookie carries remaining Max-Age when persistent. */
    OncePerRequestFilter responseFilter() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                var wrapped = new CookiePersistenceResponse(request, response);
                chain.doFilter(request, wrapped);
                wrapped.applyPersistence();
            }
        };
    }

    static String rewriteSessionCookieHeader(String header, long maxAgeSeconds) {
        if (header == null || !header.startsWith(COOKIE_NAME + "=")) {
            return header;
        }
        String[] parts = header.split(";");
        if (parts[0].trim().equals(COOKIE_NAME + "=")) return header;
        StringBuilder rewritten = new StringBuilder(parts[0].trim());
        for (int i = 1; i < parts.length; i++) {
            String attr = parts[i].trim();
            if (attr.isEmpty()) continue;
            String attrLower = attr.toLowerCase(java.util.Locale.ROOT);
            if (attrLower.equals("max-age=0")) return header;
            if (attrLower.startsWith("max-age=") || attrLower.startsWith("expires=")) continue;
            rewritten.append("; ").append(attr);
        }
        return rewritten.append("; Max-Age=").append(maxAgeSeconds).toString();
    }

    private final class CookiePersistenceResponse extends HttpServletResponseWrapper {
        private final HttpServletRequest request;
        private boolean applied;

        CookiePersistenceResponse(HttpServletRequest request, HttpServletResponse response) {
            super(response);
            this.request = request;
        }

        @Override
        public void sendRedirect(String location) throws IOException {
            applyPersistence();
            super.sendRedirect(location);
        }

        @Override
        public void sendRedirect(String location, int sc, boolean clearBuffer) throws IOException {
            applyPersistence();
            super.sendRedirect(location, sc, clearBuffer);
        }

        @Override
        public void flushBuffer() throws IOException {
            applyPersistence();
            super.flushBuffer();
        }

        void applyPersistence() {
            if (applied || isCommitted()) {
                return;
            }
            Collection<String> existing = getHeaders("Set-Cookie");
            if (existing == null || existing.isEmpty()) {
                return;
            }
            var until = clients.persistentDeadline(request);
            if (until == null) return;
            long maxAge = Math.max(0L, Duration.between(clock.instant(), until).getSeconds());
            boolean changed = false;
            List<String> updated = new ArrayList<>(existing.size());
            for (String header : existing) {
                String next = rewriteSessionCookieHeader(header, maxAge);
                if (!next.equals(header)) {
                    changed = true;
                }
                updated.add(next);
            }
            if (!changed) {
                return;
            }
            applied = true;
            setHeader("Set-Cookie", updated.getFirst());
            for (int i = 1; i < updated.size(); i++) {
                addHeader("Set-Cookie", updated.get(i));
            }
        }
    }
}
