package org.las.log.identity.session.sdk;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import org.las.log.identity.session.LocalLoginHandle;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.sso.client.LasSsoAuthorizedClientRepository;
import org.las.sso.client.LasSsoIndependentSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/**
 * SDK SPI for independent browser logins. No OAuth authorized client belongs to a browser session.
 */
public final class CustodyAuthorizedClientRepository implements LasSsoAuthorizedClientRepository {
    private static final String BINDING =
            CustodyAuthorizedClientRepository.class.getName() + ".binding";
    private static final String INDEPENDENT_CHECKPOINT =
            CustodyAuthorizedClientRepository.class.getName() + ".independentCheckpoint";
    private static final String INITIAL_PERSISTENT =
            CustodyAuthorizedClientRepository.class.getName() + ".initialPersistent";
    private static final String CONFIRMED_ENDED =
            CustodyAuthorizedClientRepository.class.getName() + ".confirmedEnded";
    private final SessionTokenCustody custody;
    private final ClientRegistrationRepository registrations;
    private final String registrationId;
    private final ConcurrentHashMap<UUID, Binding> live = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong inspectionCursor =
            new java.util.concurrent.atomic.AtomicLong();

    public SessionTokenCustody.IndependentCheckpoint captureIndependentLogin(
            String issuer, String recipient) {
        return custody.captureIndependentLogin(issuer, recipient);
    }

    public void verifiedIndependentCheckpoint(
            HttpServletRequest request, SessionTokenCustody.IndependentCheckpoint checkpoint) {
        request.setAttribute(INDEPENDENT_CHECKPOINT, checkpoint);
    }

    public void verifiedInitialPersistent(HttpServletRequest request, boolean persistent) {
        request.setAttribute(INITIAL_PERSISTENT, persistent);
    }

    public static boolean confirmedEnded(HttpServletRequest request) {
        return Boolean.TRUE.equals(request.getAttribute(CONFIRMED_ENDED));
    }

    public CustodyAuthorizedClientRepository(
            SessionTokenCustody custody,
            ClientRegistrationRepository registrations,
            String registrationId) {
        this.custody = custody;
        this.registrations = registrations;
        this.registrationId = registrationId;
    }

    @Override
    public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(
            String id, Authentication authentication, HttpServletRequest request) {
        return null;
    }

    @Override
    public void saveAuthorizedClient(
            OAuth2AuthorizedClient client,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        throw new SecurityStateException();
    }

    @Override
    public void removeAuthorizedClient(
            String id,
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session == null) return;
        // Ending stable server-owned login is irreversible, even if identity/HTTP ID changed during
        // logout.
        if (!registrationId.equals(id)) throw new SecurityStateException();
        Binding binding = binding(session);
        if (binding != null) {
            if (binding.session != session) throw new SecurityStateException();
            try {
                binding.end();
            } finally {
                invalidate(session);
            }
        }
    }

    void destroyed(HttpSession session) {
        Binding binding = binding(session);
        if (binding != null && binding.session == session) binding.end();
    }

    /** Bounded rotating scan of live bindings; DB refusal precedes physical-container cleanup. */
    public int invalidateEndedBindings(int limit) {
        if (limit < 1 || limit > 100)
            throw new IllegalArgumentException("Invalid session inspection batch");
        var snapshot =
                live.values().stream()
                        .sorted(java.util.Comparator.comparing(binding -> binding.sdkLogin.id()))
                        .toList();
        if (snapshot.isEmpty()) return 0;
        int start = Math.floorMod(inspectionCursor.getAndAdd(limit), snapshot.size());
        int ended = 0;
        for (int i = 0; i < Math.min(limit, snapshot.size()); i++) {
            var binding = snapshot.get((start + i) % snapshot.size());
            synchronized (binding) {
                if (custody.isActive(binding.handle)) continue;
                binding.ended = true;
            }
            invalidate(binding.session);
            live.remove(binding.sdkLogin.id(), binding);
            ended++;
        }
        return ended;
    }

    /** Owning self-management has already committed END; never end the unrelated caller. */
    public void invalidateManagedLogin(UUID loginId) {
        if (loginId == null) return;
        var binding = live.get(loginId);
        if (binding == null) return;
        synchronized (binding) {
            binding.ended = true;
        }
        invalidate(binding.session);
        live.remove(loginId, binding);
    }

    boolean establishIndependent(
            HttpServletRequest request,
            LasSsoIndependentSession.Login login,
            BooleanSupplier stillValid) {
        HttpSession session = request.getSession(false);
        if (session == null || binding(session) != null) return false;
        var signed = login.identity();
        var subject = UUID.fromString(signed.subject());
        if (!subject.toString().equals(signed.subject())) return false;
        var checkpoint =
                (SessionTokenCustody.IndependentCheckpoint)
                        request.getAttribute(INDEPENDENT_CHECKPOINT);
        boolean persistent = Boolean.TRUE.equals(request.getAttribute(INITIAL_PERSISTENT));
        var candidate =
                new SessionTokenCustody.IndependentLogin(
                        login.id(),
                        login.browserBinding(),
                        login.generation(),
                        signed.issuer(),
                        subject,
                        signed.clientId(),
                        signed.sid(),
                        signed.epoch(),
                        login.issuedAt(),
                        login.idleExpiresAt(),
                        login.absoluteExpiresAt());
        var handle =
                custody.establishIndependent(
                                candidate,
                                session.getId(),
                                registrationId,
                                persistent,
                                checkpoint,
                                stillValid)
                        .orElse(null);
        if (handle == null) return false;
        var binding =
                new Binding(
                        session,
                        handle,
                        new Identity(signed.issuer(), subject, signed.sid()),
                        persistent ? login.absoluteExpiresAt() : null,
                        login);
        live.put(handle.loginId(), binding);
        try {
            session.setAttribute(BINDING, binding);
        } catch (RuntimeException failure) {
            live.remove(handle.loginId(), binding);
            binding.end();
            throw failure;
        }
        return true;
    }

    boolean permitsIndependent(LasSsoIndependentSession.Login login) {
        Binding binding = live.get(login.id());
        if (binding == null) return false;
        synchronized (binding) {
            return binding.sdkLogin == login
                    && !binding.ended
                    && custody.permitsIndependent(binding.handle);
        }
    }

    Instant admitIndependent(
            LasSsoIndependentSession.Login login,
            HttpServletRequest request,
            Duration idleLifetime) {
        var session = request.getSession(false);
        if (session == null) return null;
        var binding = binding(session);
        if (binding == null || binding.sdkLogin != login) return null;
        synchronized (binding) {
            if (!ownsBrowser(
                    binding, session, SecurityContextHolder.getContext().getAuthentication()))
                return null;
            var deadline =
                    custody.admitBrowser(
                            binding.handle,
                            login.browserBinding(),
                            login.generation(),
                            idleLifetime);
            if (deadline == null) request.setAttribute(CONFIRMED_ENDED, true);
            return deadline;
        }
    }

    boolean whileIndependentActive(LasSsoIndependentSession.Login login, BooleanSupplier work) {
        Binding binding = live.get(login.id());
        if (binding == null) return false;
        synchronized (binding) {
            return binding.sdkLogin == login
                    && !binding.ended
                    && custody.whileIndependentActive(binding.handle, work);
        }
    }

    void endIndependent(LasSsoIndependentSession.Login login) {
        Binding binding = live.get(login.id());
        if (binding != null && binding.sdkLogin == login) binding.end();
    }

    /**
     * Invoked only by the BFF's correlated password callback precheck, before SDK request
     * admission.
     */
    public LocalLoginHandle passwordCallbackLogin(
            Authentication authentication, HttpServletRequest request) {
        return independentHandle(authentication, request, true);
    }

    public LocalLoginHandle currentLogin(
            Authentication authentication, HttpServletRequest request) {
        return independentHandle(authentication, request, false);
    }

    /**
     * A comparison marker, not a session identifier or proof. Only SDK-admitted requests have it.
     */
    public UUID loginContext(HttpServletRequest request) {
        var login = LasSsoIndependentSession.current(request);
        if (login == null) return null;
        Binding binding = live.get(login.id());
        if (binding == null) return null;
        synchronized (binding) {
            return binding.sdkLogin == login && !binding.ended ? binding.loginContext : null;
        }
    }

    /** Immutable cookie metadata from the issued login, not from the request or current config. */
    public Instant persistentDeadline(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return null;
        try {
            Binding binding = binding(session);
            if (binding == null) return null;
            synchronized (binding) {
                return binding.session == session
                                && !binding.ended
                                && custody.owns(binding.handle, session.getId())
                        ? binding.persistentDeadline
                        : null;
            }
        } catch (IllegalStateException invalidated) {
            return null;
        }
    }

    private LocalLoginHandle independentHandle(
            Authentication authentication, HttpServletRequest request, boolean passwordPrecheck) {
        var session = request.getSession(false);
        if (session == null) throw new SecurityStateException();
        var binding = binding(session);
        if (binding == null) throw new SecurityStateException();
        synchronized (binding) {
            if ((!passwordPrecheck && binding.sdkLogin != LasSsoIndependentSession.current(request))
                    || !ownsIdentity(binding, session, authentication))
                throw new SecurityStateException();
            if (binding.ended) {
                request.setAttribute(CONFIRMED_ENDED, true);
                throw new SecurityStateException();
            }
            return binding.handle;
        }
    }

    private boolean ownsBrowser(
            Binding binding, HttpSession session, Authentication authentication) {
        return !binding.ended && ownsIdentity(binding, session, authentication);
    }

    private boolean ownsIdentity(
            Binding binding, HttpSession session, Authentication authentication) {
        return binding.session == session
                && custody.owns(binding.handle, session.getId())
                && binding.identity.equals(identity(registrationId, authentication));
    }

    void rotated(HttpSession session, String oldId) {
        Binding binding = binding(session);
        if (binding == null) return;
        try {
            synchronized (binding) {
                if (binding.session != session
                        || binding.ended
                        || !custody.owns(binding.handle, oldId)) {
                    throw new SecurityStateException();
                }
                binding.handle =
                        custody.rotate(binding.handle, session.getId())
                                .orElseThrow(SecurityStateException::new);
            }
        } catch (RuntimeException exception) {
            // Container invalidation can acquire its own session monitor: never hold Binding here.
            try {
                binding.end();
            } finally {
                invalidate(session);
            }
            throw new SecurityStateException();
        }
    }

    private ClientRegistration registration(String id) {
        var registration = registrations.findByRegistrationId(id);
        if (!registrationId.equals(id) || registration == null) throw new SecurityStateException();
        return registration;
    }

    private Identity identity(String id, Authentication authentication) {
        var registration = registration(id);
        if (!(authentication instanceof OAuth2AuthenticationToken oauth)
                || !oauth.isAuthenticated()
                || !id.equals(oauth.getAuthorizedClientRegistrationId())
                || !(oauth.getPrincipal() instanceof OidcUser user)) {
            throw new SecurityStateException();
        }
        var token = user.getIdToken();
        String issuer = token.getIssuer().toString();
        UUID subject = UUID.fromString(token.getSubject());
        Object sid = token.getClaims().get("sid");
        if (!issuer.equals(registration.getProviderDetails().getIssuerUri())
                || !subject.toString().equals(token.getSubject())
                || !subject.toString().equals(oauth.getName())
                || !subject.toString().equals(user.getSubject())
                || !(sid instanceof String value)
                || value.isBlank()) {
            throw new SecurityStateException();
        }
        return new Identity(issuer, subject, (String) sid);
    }

    private static Binding binding(HttpSession session) {
        Object value = session.getAttribute(BINDING);
        if (value == null) return null;
        if (!(value instanceof Binding binding)) throw new SecurityStateException();
        return binding;
    }

    private static void invalidate(HttpSession session) {
        try {
            session.invalidate();
        } catch (IllegalStateException failure) {
            try {
                session.getCreationTime();
            } catch (IllegalStateException alreadyEnded) {
                return;
            }
            throw new SecurityStateException();
        }
    }

    private record Identity(String issuer, UUID subject, String sid) {
        @Override
        public String toString() {
            return "Identity[REDACTED]";
        }
    }

    private final class Binding implements HttpSessionBindingListener {
        private final UUID loginContext = UUID.randomUUID();
        private final HttpSession session;
        private final Identity identity;
        private final LasSsoIndependentSession.Login sdkLogin;
        private final Instant persistentDeadline;
        private LocalLoginHandle handle;
        private boolean ended;

        private Binding(
                HttpSession session,
                LocalLoginHandle handle,
                Identity identity,
                Instant persistentDeadline,
                LasSsoIndependentSession.Login sdkLogin) {
            this.session = session;
            this.handle = handle;
            this.identity = identity;
            this.persistentDeadline = persistentDeadline;
            this.sdkLogin = sdkLogin;
        }

        synchronized void end() {
            if (ended) return;
            ended = true;
            custody.end(handle);
        }

        @Override
        public void valueUnbound(HttpSessionBindingEvent event) {
            if (event.getSession() != session) return;
            try {
                end();
            } catch (RuntimeException ignored) {
                /* fail-closed custody recovery is explicit */
            }
            live.remove(sdkLogin.id(), this);
        }

        @Override
        public String toString() {
            return "SessionBinding[REDACTED]";
        }
    }
}
