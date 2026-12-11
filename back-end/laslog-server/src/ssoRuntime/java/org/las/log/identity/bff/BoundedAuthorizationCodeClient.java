package org.las.log.identity.bff;

import java.util.HashMap;
import org.las.log.identity.session.sdk.BoundedRefreshTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;

/** Code/PKCE has no automatic retry, same finite transport as owned refresh adapter. */
public final class BoundedAuthorizationCodeClient implements OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> {
    private final BoundedRefreshTokenResponseClient transport;
    private final AuthorizationResultCustody custody;
    private final boolean discardCredentials;
    BoundedAuthorizationCodeClient(BoundedRefreshTokenResponseClient transport, AuthorizationResultCustody custody, boolean discardCredentials) {
        this.transport = transport;
        this.custody = custody;
        this.discardCredentials = discardCredentials;
    }
    @Override public OAuth2AccessTokenResponse getTokenResponse(OAuth2AuthorizationCodeGrantRequest grant) {
        var exchange = grant.getAuthorizationExchange();
        var parameters = new HashMap<String,String>();
        parameters.put("grant_type", "authorization_code");
        parameters.put("code", exchange.getAuthorizationResponse().getCode());
        parameters.put("redirect_uri", exchange.getAuthorizationRequest().getRedirectUri());
        Object verifier = exchange.getAuthorizationRequest().getAttribute("code_verifier");
        if (!(verifier instanceof String value) || value.isBlank()) {
            throw new org.springframework.security.oauth2.core.OAuth2AuthorizationException(
                    new org.springframework.security.oauth2.core.OAuth2Error("invalid_request"));
        }
        parameters.put("code_verifier", value);
        return transport.exchange(grant.getClientRegistration(), parameters, grant.getClientRegistration().getScopes(), true, discardCredentials,
                snapshot -> custody.received(grant.getClientRegistration(), snapshot));
    }
}
