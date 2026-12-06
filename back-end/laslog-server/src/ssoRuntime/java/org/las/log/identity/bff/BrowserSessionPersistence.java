package org.las.log.identity.bff;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
import org.las.log.identity.session.sdk.CustodySessionAdapterProperties;
import org.springframework.security.oauth2.client.authentication.OAuth2LoginAuthenticationToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Single owner for per-browser persistent session cookie lifecycle.
 * Captures explicit login opt-in, binds it into the OAuth transaction, records persistence
 * expiry on the HttpSession, and rewrites outgoing {@code __Host-laslog_session} Set-Cookie
 * headers (including session fixation / reauthentication rotations) with the remaining Max-Age.
 */
final class BrowserSessionPersistence {
    private static final String COOKIE_NAME = "__Host-laslog_session";
    private static final String PENDING_INTENT = BrowserSessionPersistence.class.getName() + ".pending";
    private static final String AUTH_ATTRIBUTE = BrowserSessionPersistence.class.getName() + ".persist";
    private static final String PERSIST_UNTIL = BrowserSessionPersistence.class.getName() + ".until";
    private static final String REQUEST_PERSIST = BrowserSessionPersistence.class.getName() + ".requestPersist";

    private final CustodySessionAdapterProperties sessions;
    private final Clock clock;

    BrowserSessionPersistence(CustodySessionAdapterProperties sessions, Clock clock) {
        this.sessions = sessions;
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
    void verified(OAuth2LoginAuthenticationToken verified, CustodyAuthorizedClientRepository clients) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return;
        }
        boolean persist = Boolean.TRUE.equals(
                verified.getAuthorizationExchange().getAuthorizationRequest().getAttribute(AUTH_ATTRIBUTE));
        HttpServletRequest request = attributes.getRequest();
        request.setAttribute(REQUEST_PERSIST, persist);
        clients.verifiedInitialPersistent(request, persist);
    }

    /** Records persistent expiry on the active session once ordinary login succeeds. */
    void activateOnLogin(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return;
        }
        boolean persist = Boolean.TRUE.equals(request.getAttribute(REQUEST_PERSIST));
        synchronized (session) {
            if (persist) {
                Instant until = clock.instant().plus(sessions.absoluteLifetime());
                session.setAttribute(PERSIST_UNTIL, until);
            } else {
                session.removeAttribute(PERSIST_UNTIL);
            }
        }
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

    private long remainingMaxAgeSeconds(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return -1L;
        }
        Object raw;
        try {
            synchronized (session) {
                raw = session.getAttribute(PERSIST_UNTIL);
            }
        } catch (IllegalStateException invalidated) {
            return -1L;
        }
        if (!(raw instanceof Instant until)) {
            return -1L;
        }
        long remaining = Duration.between(clock.instant(), until).getSeconds();
        return remaining > 0 ? remaining : -1L;
    }

    static String rewriteSessionCookieHeader(String header, long maxAgeSeconds) {
        if (header == null || !header.startsWith(COOKIE_NAME + "=")) {
            return header;
        }
        // Never turn logout/clearing cookies (Max-Age=0 or empty value) into persistent cookies.
        String lower = header.toLowerCase(java.util.Locale.ROOT);
        if (header.startsWith(COOKIE_NAME + "=;") || header.equals(COOKIE_NAME + "=")
                || lower.contains("max-age=0")) {
            return header;
        }
        if (maxAgeSeconds <= 0) {
            return header;
        }
        String[] parts = header.split(";");
        StringBuilder rewritten = new StringBuilder(parts[0].trim());
        for (int i = 1; i < parts.length; i++) {
            String attr = parts[i].trim();
            if (attr.isEmpty()) continue;
            String attrLower = attr.toLowerCase(java.util.Locale.ROOT);
            if (attrLower.startsWith("max-age=") || attrLower.startsWith("expires=")) {
                continue;
            }
            rewritten.append("; ").append(attr);
        }
        rewritten.append("; Max-Age=").append(maxAgeSeconds);
        return rewritten.toString();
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
            long maxAge = remainingMaxAgeSeconds(request);
            if (maxAge <= 0) {
                return;
            }
            Collection<String> existing = getHeaders("Set-Cookie");
            if (existing == null || existing.isEmpty()) {
                return;
            }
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
