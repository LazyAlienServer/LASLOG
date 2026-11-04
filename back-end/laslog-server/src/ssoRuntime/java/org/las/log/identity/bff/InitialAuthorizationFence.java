package org.las.log.identity.bff;

import org.las.log.identity.session.InitialLoginFence;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.security.oauth2.client.authentication.OAuth2LoginAuthenticationToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** OAuth initiation checkpoint stays in the server-owned request and is consumed after protocol validation. */
final class InitialAuthorizationFence {
    private static final String CHECKPOINT="laslog_initial_login_checkpoint";
    private final CustodyAuthorizedClientRepository clients;private final String issuer;
    private final org.springframework.beans.factory.ObjectProvider<org.las.log.identity.access.SsoAccessObservationService> access;
    InitialAuthorizationFence(CustodyAuthorizedClientRepository clients,String issuer,
            org.springframework.beans.factory.ObjectProvider<org.las.log.identity.access.SsoAccessObservationService> access){this.clients=clients;this.issuer=issuer;this.access=access;}
    void customize(OAuth2AuthorizationRequest.Builder builder){var checkpoint=clients.captureInitialLogin(issuer);
        if(checkpoint!=null)builder.attributes(attributes->attributes.put(CHECKPOINT,checkpoint));}
    void verified(OAuth2LoginAuthenticationToken verified) {
        Object checkpoint=verified.getAuthorizationExchange().getAuthorizationRequest().getAttribute(CHECKPOINT);
        if(checkpoint==null)return; // SDK-only BFF has no onboarding fence; custody rejects absence when required.
        if(!(checkpoint instanceof InitialLoginFence.Checkpoint trusted)
                || !(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes))throw new SecurityStateException();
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
