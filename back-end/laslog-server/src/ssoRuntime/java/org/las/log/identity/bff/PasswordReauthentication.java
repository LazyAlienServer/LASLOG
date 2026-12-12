package org.las.log.identity.bff;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.las.log.identity.session.PasswordEvidenceCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.authentication.OAuth2LoginAuthenticationToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** One HttpSession-owned transaction. Ordinary login/refresh never populates password evidence. */
public final class PasswordReauthentication {
    private static final String CONTEXT = PasswordReauthentication.class.getName() + ".transaction";
    private static final String CALLBACK = PasswordReauthentication.class.getName() + ".callback";
    private static final String VERIFIED_TIME =
            PasswordReauthentication.class.getName() + ".verifiedTime";
    private static final String ATTEMPT = "laslog_password_transaction";
    private final CustodyAuthorizedClientRepository clients;
    private final PasswordEvidenceCustody evidence;

    public PasswordReauthentication(
            CustodyAuthorizedClientRepository clients, PasswordEvidenceCustody evidence) {
        this.clients = clients;
        this.evidence = evidence;
    }

    public void begin(
            HttpServletRequest request, Authentication authentication, String returnPath) {
        HttpSession session = request.getSession(false);
        if (session == null || !(authentication instanceof OAuth2AuthenticationToken original))
            throw new SecurityStateException();
        synchronized (session) {
            var handle = clients.currentLogin(authentication, request);
            var attempt = evidence.begin(handle, returnPath);
            session.setAttribute(CONTEXT, new Transaction(session, original, attempt));
        }
    }

    public PasswordEvidenceCustody.Status status(
            HttpServletRequest request, Authentication authentication) {
        return evidence.status(clients.currentLogin(authentication, request));
    }

    public void customize(OAuth2AuthorizationRequest.Builder builder) {
        var request = currentRequest();
        HttpSession session = request.getSession(false);
        if (session == null) return;
        synchronized (session) {
            Transaction transaction = context(session);
            if (transaction == null) return;
            if (transaction.state != null || transaction.finished)
                throw new SecurityStateException();
            if (!"/oauth2/authorization/las-sso".equals(request.getRequestURI()))
                throw new SecurityStateException();
            var authorization = builder.build();
            evidence.bind(
                    clients.currentLogin(transaction.original, request),
                    transaction.attempt.id(),
                    authorization.getState());
            transaction.state = authorization.getState();
            builder.attributes(
                    attributes -> attributes.put(ATTEMPT, transaction.attempt.id().toString()));
            builder.additionalParameters(
                    parameters -> {
                        parameters.put("prompt", "login");
                        parameters.put("max_age", 0);
                    });
        }
    }

    void requireStart(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session == null) return;
        synchronized (session) {
            var transaction = context(session);
            if (transaction != null && (transaction.finished || transaction.state != null))
                throw new SecurityStateException();
        }
    }

    /** Before any token exchange; the public SDK still owns OAuth repository/nonce/PKCE. */
    boolean prepareCallback(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session == null) return false;
        synchronized (session) {
            var transaction = context(session);
            if (transaction == null) return false;
            var states = request.getParameterValues("state");
            if (transaction.finished
                    || transaction.state == null
                    || states == null
                    || states.length != 1
                    || !transaction.state.equals(states[0])
                    || transaction.inFlight) throw new SecurityStateException();
            evidence.requireCallback(
                    clients.passwordCallbackLogin(transaction.original, request),
                    transaction.attempt.id(),
                    transaction.state);
            transaction.inFlight = true;
            request.setAttribute(CALLBACK, transaction);
            return true;
        }
    }

    OAuth2AuthenticationToken convert(OAuth2LoginAuthenticationToken verified) {
        var request = currentRequest();
        Transaction transaction = callback(request);
        if (transaction == null) return authentication(verified);
        if (!(verified.getPrincipal() instanceof OidcUser user)
                || !(transaction.original.getPrincipal() instanceof OidcUser original)
                || !"las-sso".equals(verified.getClientRegistration().getRegistrationId())
                || !original.getIssuer().equals(user.getIssuer())
                || !original.getSubject().equals(user.getSubject())
                || !java.util.Objects.equals(
                        original.getClaimAsString("sid"), user.getClaimAsString("sid"))) {
            endMismatch(request, transaction);
            throw new SecurityStateException();
        }
        try {
            // Parse only the already signature/iss/aud/nonce-verified ID Token, keeping
            // strict wire type checks that Spring's general claim coercion cannot supply.
            var raw =
                    com.nimbusds.jwt.SignedJWT.parse(user.getIdToken().getTokenValue())
                            .getPayload()
                            .toJSONObject();
            Object value = raw == null ? null : raw.get("auth_time");
            if (!(value instanceof Long || value instanceof Integer)
                    || ((Number) value).longValue() < 0
                    || !(raw.get("sid") instanceof String)
                    || !(raw.get("sub") instanceof String)
                    || !"urn:las:loa:1".equals(raw.get("acr"))
                    || !(raw.get("amr") instanceof List<?> factors)
                    || factors.isEmpty()
                    || !factors.contains("pwd")
                    || factors.stream().anyMatch(factor -> !(factor instanceof String))) {
                throw new SecurityStateException();
            }
            var requestAttempt =
                    verified.getAuthorizationExchange()
                            .getAuthorizationRequest()
                            .getAttribute(ATTEMPT);
            if (!transaction.attempt.id().toString().equals(requestAttempt)
                    || !transaction.state.equals(
                            verified.getAuthorizationExchange()
                                    .getAuthorizationRequest()
                                    .getState())
                    || !"login"
                            .equals(
                                    verified.getAuthorizationExchange()
                                            .getAuthorizationRequest()
                                            .getAdditionalParameters()
                                            .get("prompt"))
                    || !Integer.valueOf(0)
                            .equals(
                                    verified.getAuthorizationExchange()
                                            .getAuthorizationRequest()
                                            .getAdditionalParameters()
                                            .get("max_age"))) {
                throw new SecurityStateException();
            }
            request.setAttribute(
                    VERIFIED_TIME, Instant.ofEpochSecond(((Number) value).longValue()));
            // The independent SDK checks the freshly signed auth_time and exact participation
            // itself.
            return authentication(verified);
        } catch (java.text.ParseException | java.time.DateTimeException failure) {
            throw new SecurityStateException();
        }
    }

    boolean isCallback(HttpServletRequest request) {
        return callback(request) != null;
    }

    void complete(HttpServletRequest request) {
        var transaction = callback(request);
        if (transaction == null
                || !(request.getAttribute(VERIFIED_TIME) instanceof Instant authTime))
            throw new SecurityStateException();
        var session = request.getSession(false);
        if (session == null || session != transaction.session) throw new SecurityStateException();
        synchronized (session) {
            if (context(session) != transaction || transaction.finished)
                throw new SecurityStateException();
            var original = (OidcUser) transaction.original.getPrincipal();
            evidence.complete(
                    clients.currentLogin(transaction.original, request),
                    transaction.attempt.id(),
                    transaction.state,
                    original.getIssuer().toString(),
                    UUID.fromString(original.getSubject()),
                    original.getClaimAsString("sid"),
                    authTime);
            transaction.finished = true;
        }
    }

    String returnPath(HttpServletRequest request) {
        return callback(request).attempt.returnPath();
    }

    void failed(HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response) {
        var transaction = callback(request);
        if (transaction == null) return;
        try {
            var session = request.getSession(false);
            if (session == null || session != transaction.session)
                throw new SecurityStateException();
            synchronized (session) {
                var handle = clients.passwordCallbackLogin(transaction.original, request);
                evidence.fail(handle, transaction.attempt.id());
                transaction.finished = true;
                var restored = SecurityContextHolder.createEmptyContext();
                restored.setAuthentication(transaction.original);
                SecurityContextHolder.setContext(restored);
                var repository =
                        new org.springframework.security.web.context
                                .HttpSessionSecurityContextRepository();
                repository.setAllowSessionCreation(false);
                repository.saveContext(restored, request, response);
            }
        } catch (RuntimeException ended) {
            SecurityContextHolder.clearContext();
            var session = request.getSession(false);
            if (session != null) {
                try {
                    session.invalidate();
                } catch (IllegalStateException alreadyEnded) {
                    /* no revival */
                }
            }
        }
    }

    private void endMismatch(HttpServletRequest request, Transaction transaction) {
        try {
            clients.removeAuthorizedClient("las-sso", transaction.original, request, null);
        } catch (RuntimeException ended) {
            SecurityContextHolder.clearContext();
        }
    }

    public void requireRecent(HttpServletRequest request, Authentication authentication) {
        evidence.requireRecent(clients.currentLogin(authentication, request));
    }

    private static OAuth2AuthenticationToken authentication(
            OAuth2LoginAuthenticationToken verified) {
        return new OAuth2AuthenticationToken(
                verified.getPrincipal(),
                verified.getAuthorities(),
                verified.getClientRegistration().getRegistrationId());
    }

    private static HttpServletRequest currentRequest() {
        if (!(RequestContextHolder.getRequestAttributes()
                instanceof ServletRequestAttributes attributes)) throw new SecurityStateException();
        return attributes.getRequest();
    }

    private static Transaction context(HttpSession session) {
        var value = session.getAttribute(CONTEXT);
        if (value == null) return null;
        if (!(value instanceof Transaction transaction) || transaction.session != session)
            throw new SecurityStateException();
        return transaction;
    }

    private static Transaction callback(HttpServletRequest request) {
        var value = request.getAttribute(CALLBACK);
        return value instanceof Transaction transaction ? transaction : null;
    }

    private static final class Transaction {
        final HttpSession session;
        final OAuth2AuthenticationToken original;
        final PasswordEvidenceCustody.Attempt attempt;
        String state;
        boolean inFlight;
        volatile boolean finished;

        Transaction(
                HttpSession session,
                OAuth2AuthenticationToken original,
                PasswordEvidenceCustody.Attempt attempt) {
            this.session = session;
            this.original = original;
            this.attempt = attempt;
        }

        @Override
        public String toString() {
            return "PasswordTransaction[REDACTED]";
        }
    }
}
