package org.las.log.identity.session.sdk;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import org.las.log.identity.session.LocalLoginHandle;
import org.las.log.identity.session.RefreshAttempt;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.TokenSnapshot;
import org.las.sso.client.LasSsoAuthorizedClientRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/** Staged public-SDK adapter. Only a verified Spring OIDC authentication may establish custody. */
public final class CustodyAuthorizedClientRepository implements LasSsoAuthorizedClientRepository {
    private static final String BINDING = CustodyAuthorizedClientRepository.class.getName() + ".binding";
    private static final String INITIAL_CHECKPOINT=CustodyAuthorizedClientRepository.class.getName()+".initialCheckpoint";
    private static final String INITIAL_PERSISTENT=CustodyAuthorizedClientRepository.class.getName()+".initialPersistent";
    private static final String CONFIRMED_ENDED=CustodyAuthorizedClientRepository.class.getName()+".confirmedEnded";
    private final SessionTokenCustody custody;
    private final ClientRegistrationRepository registrations;
    private final String registrationId;
    private final CustodySessionAdapterProperties policy;
    private final Clock clock;
    private final ConcurrentHashMap<UUID, Binding> live = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong inspectionCursor=new java.util.concurrent.atomic.AtomicLong();

    public org.las.log.identity.session.InitialLoginFence.Checkpoint captureInitialLogin(String issuer) { return custody.captureInitialLogin(issuer); }
    /** Supplied only from Spring's verified server-owned authorization request, never HTTP parameters. */
    public void verifiedInitialCheckpoint(HttpServletRequest request,org.las.log.identity.session.InitialLoginFence.Checkpoint checkpoint) {
        if(checkpoint!=null)request.setAttribute(INITIAL_CHECKPOINT,checkpoint);
    }
    public void verifiedInitialPersistent(HttpServletRequest request,boolean persistent) {
        request.setAttribute(INITIAL_PERSISTENT,persistent);
    }
    public static boolean confirmedEnded(HttpServletRequest request){return Boolean.TRUE.equals(request.getAttribute(CONFIRMED_ENDED));}

    public CustodyAuthorizedClientRepository(SessionTokenCustody custody, ClientRegistrationRepository registrations,
            String registrationId, CustodySessionAdapterProperties policy, Clock clock) {
        this.custody = custody;
        this.registrations = registrations;
        this.registrationId = registrationId;
        this.policy = policy;
        this.clock = clock;
        if (!policy.enabled()) throw new SecurityStateException();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String id, Authentication authentication,
            HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) return null;
        try {
            Identity identity = identity(id, authentication);
            Binding binding = binding(session);
            if (binding == null) return null;
            synchronized (binding) {
                requireCurrent(binding, session, identity,request);
                var snapshot = custody.load(binding.handle, id).orElse(null);
                if (snapshot == null) return null;
                if (!identity.subject().toString().equals(snapshot.principalName())) throw new SecurityStateException();
                var access = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                        snapshot.accessToken().value(), snapshot.accessToken().issuedAt(),
                        snapshot.accessToken().expiresAt(), snapshot.scopes());
                var refresh = snapshot.refreshToken() == null ? null : new OAuth2RefreshToken(
                        snapshot.refreshToken().value(), snapshot.refreshToken().issuedAt(), snapshot.refreshToken().expiresAt());
                return (T) new OAuth2AuthorizedClient(registration(id), snapshot.principalName(), access, refresh);
            }
        } catch (RuntimeException exception) {
            refuse(session);
            throw new SecurityStateException();
        }
    }

    @Override
    public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication authentication,
            HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        Binding receivedBinding = null;
        TokenSnapshot receivedSnapshot = null;
        try {
            Identity identity = identity(client.getClientRegistration().getRegistrationId(), authentication);
            if (!identity.subject().toString().equals(client.getPrincipalName())
                    || !registration(registrationId).equals(client.getClientRegistration())) throw new SecurityStateException();
            // A verified authorization callback already owns its state/nonce session. Never
            // manufacture a new session from a delayed save after logout/destruction.
            if (session == null) throw new SecurityStateException();
            Binding binding;
            // Only first establishment uses the session monitor; never invert it inside binding operations.
            synchronized (session) {
                binding = binding(session);
                if (binding == null) {
                    var time = clock.instant();
                    TokenSnapshot initial = snapshot(client);
                    var handle = custody.establishInitial(session.getId(), identity.issuer(), identity.subject(), identity.sid(),
                            time.plus(policy.idleLifetime()), time.plus(policy.absoluteLifetime()), registrationId,
                            client.getClientRegistration().getClientId(), initial,
                            request.getAttribute(INITIAL_CHECKPOINT) instanceof org.las.log.identity.session.InitialLoginFence.Checkpoint checkpoint?checkpoint:null,
                            Boolean.TRUE.equals(request.getAttribute(INITIAL_PERSISTENT)));
                    binding = new Binding(session, handle, identity);
                    live.put(handle.loginId(), binding);
                    receivedBinding = binding;
                    receivedSnapshot = initial;
                    session.setAttribute(BINDING, binding);
                    // Container idle expiration is supplementary; authoritative deadlines are in PostgreSQL.
                    session.setMaxInactiveInterval(Math.toIntExact(policy.idleLifetime().toSeconds()));
                }
            }
            synchronized (binding) {
                if (binding.session != session || !binding.identity.equals(identity)) throw new SecurityStateException();
                receivedBinding = binding;
                receivedSnapshot = snapshot(client);
                requireCurrent(binding, session, identity);
                var existing = custody.load(binding.handle, registrationId);
                if (existing.isEmpty()) {
                    custody.saveInitial(binding.handle, registrationId, receivedSnapshot);
                }
                else if (!existing.get().equals(receivedSnapshot)) {
                    // Refresh replacements must pass the separately committed V5/V6 intent/CAS flow.
                    throw new SecurityStateException();
                }
            }
        } catch (RuntimeException exception) {
            if (receivedSnapshot != null && receivedBinding != null) {
                try { custody.retainFailedInitial(receivedBinding.handle, registrationId, receivedSnapshot); }
                catch (RuntimeException ignored) { /* local refusal still precedes further use */ }
            }
            if (session != null) refuse(session);
            throw new SecurityStateException();
        }
    }

    @Override
    public void removeAuthorizedClient(String id, Authentication authentication, HttpServletRequest request,
            HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session == null) return;
        // Ending stable server-owned login is irreversible, even if identity/HTTP ID changed during logout.
        if (!registrationId.equals(id)) throw new SecurityStateException();
        Binding binding = binding(session);
        if (binding != null) {
            if (binding.session != session) throw new SecurityStateException();
            try { binding.end(); }
            finally { refuse(session); }
        }
    }

    void destroyed(HttpSession session) {
        Binding binding = binding(session);
        if (binding != null && binding.session == session) binding.end();
    }

    void registerLogoutIndex(String sid, String subject, HttpSession session) {
        try {
            Binding binding = binding(session);
            if (binding == null) throw new SecurityStateException();
            synchronized (binding) {
                if (!binding.identity.sid().equals(sid) || !binding.identity.subject().toString().equals(subject)) {
                    throw new SecurityStateException();
                }
                requireCurrent(binding, session, binding.identity);
            }
        } catch (RuntimeException exception) {
            refuse(session);
            throw new SecurityStateException();
        }
    }

    int invalidateLogoutScope(String issuer, String sid) {
        int ended = 0;
        RuntimeException failure = null;
        for (var binding : java.util.List.copyOf(live.values())) {
            if (!binding.identity.issuer().equals(issuer) || !binding.identity.sid().equals(sid)) continue;
            try {
                try { binding.end(); }
                finally { binding.session.invalidate(); }
                live.remove(binding.handle.loginId(), binding);
                ended++;
            } catch (IllegalStateException exception) {
                // Already invalid containers are harmless; an active failing container is not success.
                try { binding.session.getCreationTime(); failure = exception; }
                catch (IllegalStateException ignored) { live.remove(binding.handle.loginId(), binding); ended++; }
            } catch (RuntimeException exception) { failure = exception; }
        }
        if (failure != null) throw new SecurityStateException();
        return ended;
    }

    /** Bounded rotating scan of live bindings; DB refusal precedes optional physical-container cleanup. */
    public int invalidateEndedBindings(int limit) {
        if(limit<1 || limit>100)throw new IllegalArgumentException("Invalid session inspection batch");
        var snapshot=live.values().stream().sorted(java.util.Comparator.comparing(binding->binding.handle.loginId())).toList();if(snapshot.isEmpty())return 0;
        int start=(int)Math.floorMod(inspectionCursor.getAndAdd(limit),(long)snapshot.size());int ended=0;
        for(int i=0;i<Math.min(limit,snapshot.size());i++) {
            var binding=snapshot.get((start+i)%snapshot.size());
            synchronized(binding){if(custody.isActive(binding.handle))continue;binding.ended=true;}
            try {binding.session.invalidate();live.remove(binding.handle.loginId(),binding);ended++;}
            catch(IllegalStateException failed){boolean invalid=false;try{binding.session.getCreationTime();}
                catch(IllegalStateException alreadyEnded){invalid=true;}
                if(!invalid)throw new SecurityStateException();live.remove(binding.handle.loginId(),binding);ended++;}
        }
        return ended;
    }

    /** Owning self-management has already committed END; never end the unrelated caller. */
    public void invalidateManagedLogin(UUID loginId){
        if(loginId==null)return;var binding=live.get(loginId);if(binding==null)return;
        synchronized(binding){binding.ended=true;}
        try{binding.session.invalidate();}catch(IllegalStateException alreadyEnded){/* idempotent container END */}
        live.remove(loginId,binding);
    }

    public LocalLoginHandle currentLogin(Authentication authentication, HttpServletRequest request) {
        return refreshHandle(authentication, request);
    }

    LocalLoginHandle refreshHandle(Authentication authentication, HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) throw new SecurityStateException();
        try {
            Identity identity = identity(registrationId, authentication);
            Binding binding = binding(session);
            if (binding == null) throw new SecurityStateException();
            synchronized (binding) {
                requireCurrent(binding, session, identity,request);
                return binding.handle;
            }
        } catch (RuntimeException exception) {
            refuse(session);
            throw new SecurityStateException();
        }
    }

    RefreshAttempt beginRefresh(LocalLoginHandle handle) {
        return custody.beginRefresh(handle, registrationId).orElseThrow(SecurityStateException::new);
    }

    boolean completeRefresh(RefreshAttempt attempt, TokenSnapshot result) {
        return custody.completeRefresh(attempt, result);
    }

    void failRefresh(RefreshAttempt attempt, HttpServletRequest request) {
        try { if (attempt != null) custody.abandonRefresh(attempt); }
        finally {
            HttpSession session = request.getSession(false);
            if (session != null) refuse(session);
        }
    }

    void rotated(HttpSession session, String oldId) {
        Binding binding = binding(session);
        if (binding == null) return;
        try {
            synchronized (binding) {
                if (binding.session != session || binding.ended || !custody.owns(binding.handle, oldId)) {
                    throw new SecurityStateException();
                }
                binding.handle = custody.rotate(binding.handle, session.getId()).orElseThrow(SecurityStateException::new);
            }
        } catch (RuntimeException exception) {
            // Container invalidation can acquire its own session monitor: never hold Binding here.
            refuse(session);
            throw new SecurityStateException();
        }
    }

    private void requireCurrent(Binding binding, HttpSession session, Identity identity) {
        requireCurrent(binding,session,identity,null);
    }
    private void requireCurrent(Binding binding,HttpSession session,Identity identity,HttpServletRequest request) {
        if (binding.session != session || binding.ended || !binding.identity.equals(identity)
                || !custody.owns(binding.handle, session.getId())) {
            throw new SecurityStateException();
        }
        if(!custody.touch(binding.handle,identity.issuer(),identity.subject(),identity.sid(),policy.idleLifetime())) {
            if(request!=null)request.setAttribute(CONFIRMED_ENDED,true);throw new SecurityStateException();
        }
    }

    private ClientRegistration registration(String id) {
        var registration = registrations.findByRegistrationId(id);
        if (!registrationId.equals(id) || registration == null) throw new SecurityStateException();
        return registration;
    }

    private Identity identity(String id, Authentication authentication) {
        var registration = registration(id);
        if (!(authentication instanceof OAuth2AuthenticationToken oauth) || !oauth.isAuthenticated()
                || !id.equals(oauth.getAuthorizedClientRegistrationId()) || !(oauth.getPrincipal() instanceof OidcUser user)) {
            throw new SecurityStateException();
        }
        var token = user.getIdToken();
        String issuer = token.getIssuer().toString();
        UUID subject = UUID.fromString(token.getSubject());
        Object sid = token.getClaims().get("sid");
        if (!issuer.equals(registration.getProviderDetails().getIssuerUri())
                || !subject.toString().equals(token.getSubject()) || !subject.toString().equals(oauth.getName())
                || !subject.toString().equals(user.getSubject()) || !(sid instanceof String value) || value.isBlank()) {
            throw new SecurityStateException();
        }
        return new Identity(issuer, subject, (String) sid);
    }

    private static TokenSnapshot snapshot(OAuth2AuthorizedClient client) {
        var access = client.getAccessToken();
        var refresh = client.getRefreshToken();
        if (!OAuth2AccessToken.TokenType.BEARER.equals(access.getTokenType()) || access.getExpiresAt() == null) {
            throw new SecurityStateException();
        }
        return new TokenSnapshot(new TokenSnapshot.Token(access.getTokenValue(), access.getIssuedAt(), access.getExpiresAt()),
                refresh == null ? null : new TokenSnapshot.Token(refresh.getTokenValue(), refresh.getIssuedAt(), refresh.getExpiresAt()),
                access.getScopes(), client.getPrincipalName(), "Bearer");
    }

    private static Binding binding(HttpSession session) {
        Object value = session.getAttribute(BINDING);
        if (value == null) return null;
        if (!(value instanceof Binding binding)) throw new SecurityStateException();
        return binding;
    }

    private void refuse(HttpSession session) {
        try { destroyed(session); } catch (RuntimeException ignored) { /* custody latch retains repair work */ }
        try { session.invalidate(); } catch (IllegalStateException ignored) { /* already ended */ }
    }

    private record Identity(String issuer, UUID subject, String sid) {
        @Override public String toString() { return "Identity[REDACTED]"; }
    }

    private final class Binding implements HttpSessionBindingListener {
        private final HttpSession session;
        private final Identity identity;
        private LocalLoginHandle handle;
        private boolean ended;
        private Binding(HttpSession session, LocalLoginHandle handle, Identity identity) {
            this.session = session;
            this.handle = handle;
            this.identity = identity;
        }
        synchronized void end() {
            ended = true;
            custody.end(handle);
        }
        @Override public void valueUnbound(HttpSessionBindingEvent event) {
            if (event.getSession() != session) return;
            try { end(); } catch (RuntimeException ignored) { /* fail-closed custody recovery is explicit */ }
            live.remove(handle.loginId(), this);
        }
        @Override public String toString() { return "SessionBinding[REDACTED]"; }
    }
}
