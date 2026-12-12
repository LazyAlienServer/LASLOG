package org.las.log.identity.bff;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import org.las.log.identity.session.TokenSnapshot;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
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

/**
 * One code/PKCE exchange. Received tokens are for Spring validation and disposal, never session
 * renewal.
 */
final class BoundedAuthorizationCodeClient
        implements OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest>,
                AutoCloseable {
    private static final int MAX_BODY_BYTES = 128 * 1024;
    private static final JsonMapper JSON =
            JsonMapper.builder(
                            JsonFactory.builder()
                                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                                    .build())
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();
    private final HttpClient http;
    private final Duration timeout;
    private final AuthorizationResultCustody custody;

    BoundedAuthorizationCodeClient(Duration timeout, AuthorizationResultCustody custody) {
        this.timeout = timeout;
        this.custody = custody;
        this.http =
                HttpClient.newBuilder()
                        .connectTimeout(timeout)
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
    }

    @Override
    public OAuth2AccessTokenResponse getTokenResponse(OAuth2AuthorizationCodeGrantRequest grant) {
        var exchange = grant.getAuthorizationExchange();
        var authorization = exchange.getAuthorizationRequest();
        Object verifier = authorization.getAttribute("code_verifier");
        if (!(verifier instanceof String value) || value.isBlank()) {
            throw new OAuth2AuthorizationException(new OAuth2Error("invalid_request"));
        }
        var registration = grant.getClientRegistration();
        if (!ClientAuthenticationMethod.CLIENT_SECRET_BASIC.equals(
                registration.getClientAuthenticationMethod())) {
            throw unavailable();
        }
        URI endpoint = URI.create(registration.getProviderDetails().getTokenUri());
        if (endpoint.getHost() == null
                || endpoint.getUserInfo() != null
                || endpoint.getRawFragment() != null
                || endpoint.getRawQuery() != null
                || !"https".equalsIgnoreCase(endpoint.getScheme())) throw unavailable();
        String credentials =
                encode(registration.getClientId()) + ":" + encode(registration.getClientSecret());
        String body =
                "code="
                        + encode(exchange.getAuthorizationResponse().getCode())
                        + "&code_verifier="
                        + encode(value)
                        + "&grant_type=authorization_code&redirect_uri="
                        + encode(authorization.getRedirectUri());
        var request =
                HttpRequest.newBuilder(endpoint)
                        .timeout(timeout)
                        .header(
                                "Authorization",
                                "Basic "
                                        + Base64.getEncoder()
                                                .encodeToString(credentials.getBytes(UTF_8)))
                        .header("Accept", "application/json")
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body, UTF_8))
                        .build();
        CompletableFuture<HttpResponse<byte[]>> pending = null;
        try {
            pending = http.sendAsync(request, ignored -> new BoundedBody());
            var response = pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            var type =
                    MediaType.parseMediaType(
                            response.headers().firstValue("Content-Type").orElse(""));
            if (!"application".equalsIgnoreCase(type.getType())
                    || !"json".equalsIgnoreCase(type.getSubtype())
                    || (type.getCharset() != null && !UTF_8.equals(type.getCharset())))
                throw unavailable();
            JsonNode result = JSON.readTree(response.body());
            if (result == null || !result.isObject()) throw unavailable();
            if (response.statusCode() != 200) {
                if (response.statusCode() == 400
                        && result.path("error").isString()
                        && "invalid_grant".equals(result.path("error").stringValue())) {
                    throw new OAuth2AuthorizationException(
                            new OAuth2Error("invalid_grant", "Authorization code refused", null));
                }
                throw unavailable();
            }
            // Register identifiable credentials before any later metadata, signature or nonce
            // failure.
            String access = tokenText(result, "access_token");
            String refresh =
                    result.has("refresh_token") ? tokenText(result, "refresh_token") : null;
            var now = Instant.now();
            custody.received(
                    registration,
                    new TokenSnapshot(
                            new TokenSnapshot.Token(access, now, null),
                            refresh == null ? null : new TokenSnapshot.Token(refresh, now, null),
                            Set.of()));
            if (result.has("error") || !"Bearer".equalsIgnoreCase(text(result, "token_type")))
                throw unavailable();
            var expires = result.get("expires_in");
            if (expires == null
                    || !expires.isIntegralNumber()
                    || !expires.canConvertToLong()
                    || expires.longValue() <= 0
                    || expires.longValue() > Integer.MAX_VALUE) throw unavailable();
            Set<String> scopes = registration.getScopes();
            if (result.has("scope")) {
                scopes = new HashSet<>();
                String scopeText = text(result, "scope");
                if (!scopeText.isEmpty()) {
                    for (String scope : scopeText.split(" ", -1)) {
                        if (scope.isBlank() || scope.length() > 512 || !scopes.add(scope))
                            throw unavailable();
                    }
                }
                if (scopes.size() > 128 || !registration.getScopes().containsAll(scopes))
                    throw unavailable();
            }
            return OAuth2AccessTokenResponse.withToken(access)
                    .tokenType(OAuth2AccessToken.TokenType.BEARER)
                    .expiresIn(expires.longValue())
                    .scopes(scopes)
                    .refreshToken(refresh)
                    .additionalParameters(Map.of("id_token", tokenText(result, "id_token")))
                    .build();
        } catch (OAuth2AuthorizationException exception) {
            throw exception;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (java.util.concurrent.ExecutionException
                | java.util.concurrent.TimeoutException
                | tools.jackson.core.JacksonException
                | IllegalArgumentException exception) {
            throw unavailable();
        } finally {
            if (pending != null && !pending.isDone()) pending.cancel(true);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, UTF_8);
    }

    private static String text(JsonNode body, String field) {
        var value = body.get(field);
        if (value == null || !value.isString()) throw unavailable();
        return value.stringValue();
    }

    private static String tokenText(JsonNode body, String field) {
        String value = text(body, field);
        if (value.isBlank()
                || value.length() > 32768
                || value.chars().anyMatch(Character::isISOControl)) throw unavailable();
        return value;
    }

    private static OAuth2AuthorizationException unavailable() {
        return new OAuth2AuthorizationException(
                new OAuth2Error(
                        "temporarily_unavailable",
                        "Authorization code exchange unavailable",
                        null));
    }

    @Override
    public void close() {
        http.shutdownNow();
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate =
                HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private int received;

        @Override
        public CompletionStage<byte[]> getBody() {
            return delegate.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            delegate.onSubscribe(subscription);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            for (var buffer : buffers) {
                if (buffer.remaining() > MAX_BODY_BYTES - received) {
                    subscription.cancel();
                    delegate.onError(new IOException("Authorization response exceeded limit"));
                    return;
                }
                received += buffer.remaining();
            }
            delegate.onNext(buffers);
        }

        @Override
        public void onError(Throwable error) {
            delegate.onError(error);
        }

        @Override
        public void onComplete() {
            delegate.onComplete();
        }
    }
}
