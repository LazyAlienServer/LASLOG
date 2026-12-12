package org.las.log.identity.bff;

import java.util.UUID;
import org.las.log.identity.access.SsoAccessObservationService;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.identity.access.SsoStateUnavailableException;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody.IndependentCheckpoint;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.sso.client.LasSsoIndependentSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.authentication.OAuth2LoginAuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** A server-owned authorization request binds the callback to the state before the redirect. */
record InitialAuthorizationFence(
        CustodyAuthorizedClientRepository clients,
        String issuer,
        String recipient,
        ObjectProvider<SsoAccessObservationService> access) {
    private static final String CHECKPOINT = "laslog_initial_login_checkpoint";

    void customize(OAuth2AuthorizationRequest.Builder builder) {
        if (!(RequestContextHolder.getRequestAttributes()
                instanceof ServletRequestAttributes request)) {
            throw new SecurityStateException();
        }
        if (LasSsoIndependentSession.current(request.getRequest()) != null) return;
        var checkpoint = clients.captureIndependentLogin(issuer, recipient);
        builder.attributes(attributes -> attributes.put(CHECKPOINT, checkpoint));
    }

    void verified(OAuth2LoginAuthenticationToken verified) {
        Object saved =
                verified.getAuthorizationExchange()
                        .getAuthorizationRequest()
                        .getAttribute(CHECKPOINT);
        if (saved == null)
            return; // Step-up keeps the original login. Establishment rejects a missing checkpoint.
        if (!(saved instanceof IndependentCheckpoint checkpoint)
                || !(RequestContextHolder.getRequestAttributes()
                        instanceof ServletRequestAttributes request)
                || !(verified.getPrincipal() instanceof OidcUser user)
                || !issuer.equals(user.getIssuer().toString())) {
            throw new SecurityStateException();
        }
        // Only after signature validation, outside the login transaction. An old attempt cannot
        // be rescued by a later restoration; the original subject revision is checked at commit.
        if (checkpoint.eligibility() != null) {
            try {
                var query = access.getIfAvailable();
                if (query == null) throw new SsoStateUnavailableException();
                var subject = UUID.fromString(user.getSubject());
                var observed = query.current(subject);
                if (!issuer.equals(observed.issuer())
                        || !subject.equals(observed.subject())
                        || !checkpoint.epoch().equals(observed.state().stateEpoch())) {
                    throw new SsoStateUnavailableException();
                }
                if (observed.state().decision() != SsoAccessState.Decision.ALLOWED) {
                    throw new OAuth2AuthenticationException(new OAuth2Error("access_denied"));
                }
            } catch (SsoStateUnavailableException unavailable) {
                throw new OAuth2AuthenticationException(new OAuth2Error("temporarily_unavailable"));
            }
        }
        clients.verifiedIndependentCheckpoint(request.getRequest(), checkpoint);
    }
}
