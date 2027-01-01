package org.las.log.identity.bff;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiErrorWriter;
import org.las.log.api.ApiException;
import org.las.log.identity.session.sdk.CustodyAuthorizedClientRepository;
import org.las.log.platform.entry.EntryActor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/** Binds an ordinary SDK-admitted request to its local login. Does not grant domain access. */
public final class BrowserSessionAccess {
    private final CustodyAuthorizedClientRepository clients;

    BrowserSessionAccess(CustodyAuthorizedClientRepository clients) {
        this.clients = clients;
    }

    public EntryActor actor(HttpServletRequest request, Authentication authentication) {
        if (!(authentication instanceof OAuth2AuthenticationToken oauth)
                || !(oauth.getPrincipal() instanceof OidcUser user)) {
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        }
        return new EntryActor(
                user.getIssuer().toString(),
                UUID.fromString(user.getSubject()),
                clients.currentLogin(authentication, request));
    }

    public static ApiErrorCode sessionError(HttpServletRequest request) {
        return CustodyAuthorizedClientRepository.confirmedEnded(request)
                ? ApiErrorCode.SESSION_EXPIRED
                : ApiErrorCode.AUTHENTICATION_STATE_UNAVAILABLE;
    }

    /**
     * Writes a browser denial and ends the current login only for expiry or explicit SSO denial.
     */
    public void writeDenied(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication,
            ApiException denial,
            ApiErrorWriter errors)
            throws IOException {
        var code = denial.code();
        if (code == ApiErrorCode.SSO_ACCESS_DENIED || code == ApiErrorCode.SESSION_EXPIRED) {
            try {
                endCurrent(authentication, request, response);
            } catch (RuntimeException unavailable) {
                errors.write(request, response, ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
                return;
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
        errors.write(request, response, code);
    }

    public void endCurrent(
            Authentication authentication,
            HttpServletRequest request,
            HttpServletResponse response) {
        clients.removeAuthorizedClient("las-sso", authentication, request, response);
    }
}
