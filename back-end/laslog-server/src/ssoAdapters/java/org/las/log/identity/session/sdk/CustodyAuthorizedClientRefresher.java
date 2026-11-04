package org.las.log.identity.session.sdk;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.las.log.identity.session.RefreshAttempt;
import org.las.log.identity.session.TokenSnapshot;
import org.las.sso.client.LasSsoAuthorizedClientRefresher;
import org.las.sso.client.LasSsoClientProperties;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;

/** Single-flight public SDK replacement. External I/O never owns a database/session lock. */
public final class CustodyAuthorizedClientRefresher implements LasSsoAuthorizedClientRefresher {
    private final CustodyAuthorizedClientRepository clients;
    private final OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> tokens;
    private final LasSsoClientProperties sdk;
    private final CustodyRefreshProperties policy;
    private final Clock clock;
    private final ConcurrentHashMap<Key, CompletableFuture<Void>> flights = new ConcurrentHashMap<>();
    private record Key(UUID generation, UUID loginId) { }

    public CustodyAuthorizedClientRefresher(CustodyAuthorizedClientRepository clients,
            OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest> tokens, LasSsoClientProperties sdk,
            CustodyRefreshProperties policy, Clock clock) {
        this.clients = clients;
        this.tokens = tokens;
        this.sdk = sdk;
        this.policy = policy;
        this.clock = clock;
    }

    @Override
    public void refresh(Authentication authentication, HttpServletRequest request, HttpServletResponse response) {
        Key key;
        try {
            var handle = clients.refreshHandle(authentication, request);
            key = new Key(handle.processGeneration(), handle.loginId());
        } catch (RuntimeException exception) { throw BoundedRefreshTokenResponseClient.unavailable(); }
        var mine = new CompletableFuture<Void>();
        var existing = flights.putIfAbsent(key, mine);
        if (existing != null) {
            try {
                existing.get(policy.timeout().toNanos(), TimeUnit.NANOSECONDS);
                requireUsable(authentication, request);
                return;
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw BoundedRefreshTokenResponseClient.unavailable();
            } catch (Exception exception) {
                if (exception.getCause() instanceof OAuth2AuthorizationException failure) throw failure;
                if (exception instanceof OAuth2AuthorizationException failure) throw failure;
                throw BoundedRefreshTokenResponseClient.unavailable();
            }
        }
        RefreshAttempt attempt = null;
        try {
            OAuth2AuthorizedClient client = clients.loadAuthorizedClient(sdk.registrationId(), authentication, request);
            if (client == null) throw terminal();
            Instant started = clock.instant();
            if (client.getAccessToken().getExpiresAt().isAfter(started.plus(sdk.refreshBeforeExpiry()))) {
                mine.complete(null);
                return;
            }
            if (client.getRefreshToken() == null || (client.getRefreshToken().getExpiresAt() != null
                    && !started.isBefore(client.getRefreshToken().getExpiresAt()))) throw terminal();
            attempt = clients.beginRefresh(clients.refreshHandle(authentication, request));
            // The committed intent is authoritative, not the earlier scheduling read.
            var previous = attempt.previous();
            var previousAccess = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, previous.accessToken().value(),
                    previous.accessToken().issuedAt(), previous.accessToken().expiresAt(), previous.scopes());
            var previousRefresh = new OAuth2RefreshToken(previous.refreshToken().value(), previous.refreshToken().issuedAt(),
                    previous.refreshToken().expiresAt());
            var result = tokens.getTokenResponse(new OAuth2RefreshTokenGrantRequest(client.getClientRegistration(),
                    previousAccess, previousRefresh));
            var access = result.getAccessToken();
            var returnedRefresh = result.getRefreshToken();
            Duration lifetime = Duration.between(access.getIssuedAt(), access.getExpiresAt());
            Instant expiry = started.plus(lifetime);
            // Preserve the existing known RT deadline; neither network latency nor rotation extends it.
            var refresh = returnedRefresh == null ? previous.refreshToken() : new TokenSnapshot.Token(
                    returnedRefresh.getTokenValue(), started, previous.refreshToken().expiresAt());
            var snapshot = new TokenSnapshot(new TokenSnapshot.Token(access.getTokenValue(), started, expiry),
                    refresh, access.getScopes(), previous.principalName(), "Bearer");
            if (!clients.completeRefresh(attempt, snapshot)) throw terminal();
            requireUsable(authentication, request);
            mine.complete(null);
        } catch (RuntimeException exception) {
            try { clients.failRefresh(attempt, request); } catch (RuntimeException ignored) { /* latch already refuses use */ }
            var failure = exception instanceof OAuth2AuthorizationException oauth ? oauth : BoundedRefreshTokenResponseClient.unavailable();
            mine.completeExceptionally(failure);
            throw failure;
        } finally {
            flights.remove(key, mine);
        }
    }

    private void requireUsable(Authentication authentication, HttpServletRequest request) {
        OAuth2AuthorizedClient client = clients.loadAuthorizedClient(sdk.registrationId(), authentication, request);
        if (client == null || !clock.instant().isBefore(client.getAccessToken().getExpiresAt())) throw terminal();
    }
    private static OAuth2AuthorizationException terminal() {
        return new OAuth2AuthorizationException(new OAuth2Error("authorized_client_missing", "Local login is no longer usable", null));
    }
}
