package org.las.log.identity.bff;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;

/** Reauth's extra token result goes to code-result revocation, never replaces login tokens. */
final class ReauthenticationClientRepository implements OAuth2AuthorizedClientRepository {
    private final CustodyAuthorizedClientRepository original;
    private final PasswordReauthentication reauth;
    ReauthenticationClientRepository(CustodyAuthorizedClientRepository original, PasswordReauthentication reauth) {
        this.original = original; this.reauth = reauth;
    }
    @Override public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String id, Authentication auth, HttpServletRequest request) {
        return original.loadAuthorizedClient(id, auth, request);
    }
    @Override public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication auth, HttpServletRequest request, HttpServletResponse response) {
        if (!reauth.isCallback(request)) original.saveAuthorizedClient(client, auth, request, response);
        else original.currentLogin(auth, request);
    }
    @Override public void removeAuthorizedClient(String id, Authentication auth, HttpServletRequest request, HttpServletResponse response) {
        original.removeAuthorizedClient(id, auth, request, response);
    }
}
