package org.las.log.identity.session.sdk;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

import org.las.log.identity.session.SecurityStateException;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** LASLOG transport using the public Spring grant/response SPI; no redirects or RT retry. */
public final class BoundedRefreshTokenResponseClient
        implements OAuth2AccessTokenResponseClient<OAuth2RefreshTokenGrantRequest>, AutoCloseable {
    private static final int MAX_BODY_BYTES = 128 * 1024;
    private final HttpClient http;
    private final CustodyRefreshProperties policy;
    private final JsonMapper json = JsonMapper.builder(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    public BoundedRefreshTokenResponseClient(HttpClient http, CustodyRefreshProperties policy) {
        if (!policy.enabled() || http.followRedirects() != HttpClient.Redirect.NEVER) throw new SecurityStateException();
        this.http = http;
        this.policy = policy;
    }

    @Override
    public OAuth2AccessTokenResponse getTokenResponse(OAuth2RefreshTokenGrantRequest grant) {
        return exchange(grant.getClientRegistration(), java.util.Map.of("grant_type", "refresh_token",
                "refresh_token", grant.getRefreshToken().getTokenValue()), grant.getAccessToken().getScopes(), false);
    }

    /** Shared LASLOG-owned bounded transport for the public authorization-code SPI. */
    public OAuth2AccessTokenResponse exchange(org.springframework.security.oauth2.client.registration.ClientRegistration registration,
            java.util.Map<String,String> parameters, java.util.Set<String> allowedScopes, boolean initial) {
        return exchange(registration, parameters, allowedScopes, initial, false, ignored -> {});
    }
    public OAuth2AccessTokenResponse exchange(org.springframework.security.oauth2.client.registration.ClientRegistration registration,
            java.util.Map<String,String> parameters, java.util.Set<String> allowedScopes, boolean initial,
            boolean discardCredentials, java.util.function.Consumer<org.las.log.identity.session.TokenSnapshot> received) {
        long started = System.nanoTime();
        CompletableFuture<HttpResponse<byte[]>> pending = null;
        try {
            URI endpoint = URI.create(registration.getProviderDetails().getTokenUri());
            validateEndpoint(endpoint);
            if (!ClientAuthenticationMethod.CLIENT_SECRET_BASIC.equals(registration.getClientAuthenticationMethod())) {
                throw unavailable();
            }
            String credentials = encode(registration.getClientId()) + ":" + encode(registration.getClientSecret());
            String body = parameters.entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
                    .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue())).collect(java.util.stream.Collectors.joining("&"));
            var request = HttpRequest.newBuilder(endpoint).timeout(policy.timeout())
                    .header("Authorization", "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)))
                    .header("Accept", "application/json").header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
            pending = http.sendAsync(request, ignored -> new BoundedBody());
            var response = pending.get(policy.timeout().toNanos(), TimeUnit.NANOSECONDS);
            var type = MediaType.parseMediaType(response.headers().firstValue("Content-Type").orElse(""));
            if (!"application".equalsIgnoreCase(type.getType()) || !"json".equalsIgnoreCase(type.getSubtype())
                    || (type.getCharset() != null && !StandardCharsets.UTF_8.equals(type.getCharset()))) throw unavailable();
            JsonNode result = json.readTree(response.body());
            if (result == null || !result.isObject()) throw unavailable();
            if (response.statusCode() != 200) {
                if (response.statusCode() == 400 && result.has("error") && result.get("error").isString()
                        && "invalid_grant".equals(result.get("error").stringValue())) {
                    throw new OAuth2AuthorizationException(new OAuth2Error("invalid_grant", "Refresh credential refused", null));
                }
                throw unavailable();
            }
            if (initial) {
                // Capture identifiable received credentials before semantic/ID validation,
                // so a missing/bad ID Token or response metadata still queues known work.
                String accessValue = tokenText(result, "access_token");
                String refreshValue = result.has("refresh_token") ? tokenText(result, "refresh_token") : null;
                var now = java.time.Instant.now();
                received.accept(new org.las.log.identity.session.TokenSnapshot(
                        new org.las.log.identity.session.TokenSnapshot.Token(accessValue, now, null),
                        refreshValue == null ? null : new org.las.log.identity.session.TokenSnapshot.Token(refreshValue, now, null), java.util.Set.of()));
            }
            if (result.has("error") || !"Bearer".equalsIgnoreCase(text(result, "token_type"))) throw unavailable();
            String access = tokenText(result, "access_token");
            var expires = result.get("expires_in");
            if (expires == null || !expires.isIntegralNumber() || !expires.canConvertToLong()
                    || expires.longValue() <= 0 || expires.longValue() > Integer.MAX_VALUE) throw unavailable();
            var scopes = new HashSet<>(allowedScopes);
            if (result.has("scope")) {
                scopes.clear();
                String value = text(result, "scope");
                if (!value.isEmpty()) {
                    for (String scope : value.split(" ", -1)) {
                        if (scope.isBlank() || scope.length() > 512 || !scopes.add(scope)) throw unavailable();
                    }
                }
            }
            if (scopes.size() > 128 || !allowedScopes.containsAll(scopes)) throw unavailable();
            String refresh = result.has("refresh_token") ? tokenText(result, "refresh_token") : null;
            // ID Token/additional claims are not used to mutate authentication or password evidence.
            var builder = OAuth2AccessTokenResponse.withToken(access).tokenType(OAuth2AccessToken.TokenType.BEARER)
                    .expiresIn(initial && !discardCredentials ? remainingInitialLifetime(expires.longValue(), started) : expires.longValue())
                    .scopes(scopes).refreshToken(refresh);
            if (initial) builder.additionalParameters(java.util.Map.of("id_token", tokenText(result, "id_token")));
            return builder.build();
        } catch (OAuth2AuthorizationException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (Exception exception) {
            throw unavailable();
        } finally {
            if (pending != null && !pending.isDone()) pending.cancel(true);
        }
    }

    private static void validateEndpoint(URI endpoint) {
        if (endpoint.getHost() == null || endpoint.getUserInfo() != null || endpoint.getRawFragment() != null
                || endpoint.getRawQuery() != null || !("https".equalsIgnoreCase(endpoint.getScheme())
                || ("http".equalsIgnoreCase(endpoint.getScheme()) && java.util.Set.of("127.0.0.1", "localhost", "[::1]")
                .contains(endpoint.getHost())))) throw unavailable();
    }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static long remainingInitialLifetime(long seconds, long started) {
        long elapsed = System.nanoTime() - started;
        long remaining = seconds - (elapsed / 1_000_000_000L + 1);
        if (elapsed < 0 || remaining <= 0) throw unavailable();
        return remaining;
    }
    private static String text(JsonNode body, String field) {
        var value = body.get(field);
        if (value == null || !value.isString()) throw unavailable();
        return value.stringValue();
    }
    private static String tokenText(JsonNode body, String field) {
        String value = text(body, field);
        if (value.isBlank() || value.length() > 32768 || value.chars().anyMatch(Character::isISOControl)) throw unavailable();
        return value;
    }
    static OAuth2AuthorizationException unavailable() {
        return new OAuth2AuthorizationException(new OAuth2Error("temporarily_unavailable", "Refresh dependency unavailable", null));
    }
    @Override public String toString() { return "BoundedRefreshTokenResponseClient[REDACTED]"; }
    @Override public void close() { http.shutdownNow(); }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private int received;
        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        @Override public void onSubscribe(Flow.Subscription subscription) { this.subscription = subscription; delegate.onSubscribe(subscription); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (var buffer : buffers) {
                if (buffer.remaining() > MAX_BODY_BYTES - received) {
                    subscription.cancel();
                    delegate.onError(new IOException("Refresh response exceeded limit"));
                    return;
                }
                received += buffer.remaining();
            }
            delegate.onNext(buffers);
        }
        @Override public void onError(Throwable error) { delegate.onError(error); }
        @Override public void onComplete() { delegate.onComplete(); }
    }
}
