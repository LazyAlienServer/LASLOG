package org.las.log.identity.bff;

import org.las.log.identity.session.InitialLoginFence;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody.IndependentCheckpoint;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.sso.client.LasSsoIndependentSession;
import org.springframework.security.oauth2.client.authentication.OAuth2LoginAuthenticationToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** OAuth initiation checkpoint stays in the server-owned request and is consumed after protocol validation. */
final class InitialAuthorizationFence {
    private static final String CHECKPOINT="laslog_initial_login_checkpoint";
    private final CustodyAuthorizedClientRepository clients;
    private final String issuer;
    private final String recipient;
    private final org.springframework.beans.factory.ObjectProvider<org.las.log.identity.access.SsoAccessObservationService> access;
    InitialAuthorizationFence(CustodyAuthorizedClientRepository clients, String issuer, String recipient,
            org.springframework.beans.factory.ObjectProvider<org.las.log.identity.access.SsoAccessObservationService> access) {
        this.clients = clients;
        this.issuer = issuer;
        this.recipient = recipient;
        this.access = access;
    }
    void customize(OAuth2AuthorizationRequest.Builder builder) {
        Object checkpoint;
        if (recipient != null) {
            if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request)) throw new SecurityStateException();
            if (LasSsoIndependentSession.current(request.getRequest()) != null) return; // Existing login / SDK step-up.
            checkpoint = clients.captureIndependentLogin(issuer, recipient);
        } else {
            checkpoint = clients.captureInitialLogin(issuer);
        }
        if (checkpoint != null) builder.attributes(attributes -> attributes.put(CHECKPOINT, checkpoint));
    }
    void verified(OAuth2LoginAuthenticationToken verified) {
        Object checkpoint=verified.getAuthorizationExchange().getAuthorizationRequest().getAttribute(CHECKPOINT);
        if (checkpoint == null) return; // Independent establishment rejects absence; step-up uses the original login.
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) throw new SecurityStateException();
        if (recipient != null) {
            if (!(checkpoint instanceof IndependentCheckpoint independent)) throw new SecurityStateException();
            clients.verifiedIndependentCheckpoint(attributes.getRequest(), independent);
            return;
        }
        if (!(checkpoint instanceof InitialLoginFence.Checkpoint trusted)) throw new SecurityStateException();
        // Query only after verified iss/sub, outside custody locks. A genuinely new
        // flow can observe restoration; the immutable initiation fence still rejects old flows.
        if(!(verified.getPrincipal() instanceof org.springframework.security.oauth2.core.oidc.user.OidcUser user)
                || !issuer.equals(user.getIssuer().toString()))throw new SecurityStateException();
        try {
            var query=access.getIfAvailable();if(query==null)throw new org.las.log.identity.access.SsoStateUnavailableException();
            var observed=query.current(java.util.UUID.fromString(user.getSubject()));
            if(!issuer.equals(observed.issuer()))throw new org.las.log.identity.access.SsoStateUnavailableException();
            if(observed.state().decision()!=org.las.log.identity.access.SsoAccessState.Decision.ALLOWED)
                throw new org.springframework.security.oauth2.core.OAuth2AuthenticationException(new org.springframework.security.oauth2.core.OAuth2Error("access_denied"));
        }catch(org.las.log.identity.access.SsoStateUnavailableException unavailable){
            throw new org.springframework.security.oauth2.core.OAuth2AuthenticationException(new org.springframework.security.oauth2.core.OAuth2Error("temporarily_unavailable"));
        }
        clients.verifiedInitialCheckpoint(attributes.getRequest(),trusted);
    }
}
