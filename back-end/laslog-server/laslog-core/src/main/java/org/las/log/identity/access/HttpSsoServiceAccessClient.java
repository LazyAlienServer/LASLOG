package org.las.log.identity.access;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

public final class HttpSsoServiceAccessClient implements SsoServiceAccessClient {

    private static final int MAX_BODY_BYTES = 16 * 1024;
    private static final Set<String> FIELDS = Set.of("issuer", "subject", "decision", "reason", "stateEpoch", "stateVersion", "changedAt");
    private final HttpClient http;
    private final SsoAccessProperties properties;
    private final String authorization;
    private final JsonMapper json = JsonMapper.builder(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    public HttpSsoServiceAccessClient(HttpClient http, SsoAccessProperties properties) {
        this.http = http;
        this.properties = properties;
        this.authorization = "Basic " + Base64.getEncoder().encodeToString(
                (properties.clientId() + ":" + properties.clientSecret()).getBytes(StandardCharsets.UTF_8));
        if (http.followRedirects() != HttpClient.Redirect.NEVER) {
            throw new IllegalArgumentException("SSO query redirects must be disabled");
        }
    }

    @Override
    public SsoAccessState query(UUID verifiedSubject) {
        String base = properties.queryBaseUri().toASCIIString().replaceFirst("/+$", "");
        var request = HttpRequest.newBuilder(URI.create(base + "/internal/v1/principals/"
                        + verifiedSubject + "/service-access"))
                .timeout(properties.timeout()).header("Authorization", authorization)
                .header("Accept", "application/json").GET().build();
        CompletableFuture<HttpResponse<byte[]>> pending = null;
        try {
            pending = http.sendAsync(request, ignored -> new BoundedBodySubscriber());
            // Bound the entire body, including a stalled body after headers have arrived.
            HttpResponse<byte[]> response = pending.get(properties.timeout().toNanos(), TimeUnit.NANOSECONDS);
            if(response.statusCode()==429)throw new SsoStateUnavailableException(SsoStateUnavailableException.Kind.RATE_LIMITED,retryAfter(response));
            if (response.statusCode() != 200) throw new SsoStateUnavailableException();
            MimeType type = MimeTypeUtils.parseMimeType(response.headers().firstValue("Content-Type").orElse(""));
            if (!"application".equalsIgnoreCase(type.getType()) || !"json".equalsIgnoreCase(type.getSubtype())
                    || (type.getCharset() != null && !StandardCharsets.UTF_8.equals(type.getCharset()))) {
                throw new SsoStateUnavailableException();
            }
            JsonNode body = json.readTree(response.body());
            if (body == null || !body.isObject() || !body.propertyNames().equals(FIELDS)
                    || !properties.issuer().equals(text(body, "issuer"))
                    || !verifiedSubject.toString().equals(text(body, "subject"))
                    || !body.get("stateVersion").isIntegralNumber() || !body.get("stateVersion").canConvertToLong()) {
                throw new SsoStateUnavailableException();
            }
            JsonNode changed = body.get("changedAt");
            OffsetDateTime at = changed.isNull() ? null : OffsetDateTime.parse(text(body, "changedAt"));
            if (at != null && !ZoneOffset.UTC.equals(at.getOffset())) throw new SsoStateUnavailableException();
            return new SsoAccessState(text(body, "stateEpoch"), SsoAccessState.Decision.valueOf(text(body, "decision")),
                    SsoAccessState.Reason.valueOf(text(body, "reason")), body.get("stateVersion").longValue(),
                    at == null ? null : at.toInstant());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new SsoStateUnavailableException();
        } catch(SsoStateUnavailableException unavailable){throw unavailable;}
        catch (ExecutionException | TimeoutException | RuntimeException exception) {
            throw new SsoStateUnavailableException();
        } finally {
            if (pending != null && !pending.isDone()) pending.cancel(true);
        }
    }

    private static java.time.Duration retryAfter(HttpResponse<?> response) {
        try {
            String value=response.headers().firstValue("Retry-After").orElse("1");
            java.time.Duration delay=value.matches("[0-9]{1,6}")?java.time.Duration.ofSeconds(Long.parseLong(value))
                    :java.time.Duration.between(java.time.Instant.now(),java.time.ZonedDateTime.parse(value,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant());
            return delay.isNegative() || delay.isZero()?java.time.Duration.ofSeconds(1):delay.compareTo(java.time.Duration.ofHours(24))>0?java.time.Duration.ofHours(24):delay;
        }catch(RuntimeException invalid){return java.time.Duration.ofSeconds(1);}
    }

    private static String text(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || !value.isString()) throw new SsoStateUnavailableException();
        return value.stringValue();
    }

    private static final class BoundedBodySubscriber implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private int received;

        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        @Override public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            delegate.onSubscribe(subscription);
        }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > MAX_BODY_BYTES - received) {
                    subscription.cancel();
                    delegate.onError(new IOException("SSO query response exceeded limit"));
                    return;
                }
                received += buffer.remaining();
            }
            delegate.onNext(buffers);
        }
        @Override public void onError(Throwable failure) { delegate.onError(failure); }
        @Override public void onComplete() { delegate.onComplete(); }
    }
}
