package org.las.log.gateway.login;

import java.io.ByteArrayOutputStream;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.las.log.api.*;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fresh name lookup only; it is never official session authentication. No gateway credentials leave
 * this client.
 */
public final class OfficialNameProfiles implements AutoCloseable {
    public record Evidence(
            UUID id,
            String name,
            String status,
            UUID profileUuid,
            Instant checkedAt,
            Instant expiresAt) {}

    private final GatewayLoginProperties policy;
    private final Clock clock;
    private final HttpClient client;
    private final Semaphore slots;
    private final JsonMapper json =
            JsonMapper.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();

    public OfficialNameProfiles(GatewayLoginProperties policy, Clock clock) {
        policy.validate();
        this.policy = policy;
        this.clock = clock;
        slots = new Semaphore(policy.maximumProfileConcurrency());
        client =
                HttpClient.newBuilder()
                        .connectTimeout(policy.profileTimeout())
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
    }

    public Evidence lookup(String name) {
        if (!name.matches("[A-Za-z0-9_]{1,16}"))
            throw new ApiException(ApiErrorCode.INVALID_REQUEST);
        if (!slots.tryAcquire()) throw new ApiException(ApiErrorCode.PROFILE_LOOKUP_UNAVAILABLE);
        Instant started = clock.instant();
        CompletableFuture<HttpResponse<String>> pending = null;
        try {
            var request =
                    HttpRequest.newBuilder(policy.profileBaseUri().resolve(name))
                            .timeout(policy.profileTimeout())
                            .header("Accept", "application/json")
                            .GET()
                            .build();
            pending = client.sendAsync(request, info -> new LimitedBody());
            var response = pending.get(policy.profileTimeout().toMillis(), TimeUnit.MILLISECONDS);
            Instant until = started.plus(policy.profileValidity());
            if (!clock.instant().isBefore(until)) unavailable();
            if (response.statusCode() == 204 || response.statusCode() == 404)
                return new Evidence(BusinessIds.at(started), name, "ABSENT", null, started, until);
            if (response.statusCode() != 200
                    || !response.headers()
                            .firstValue("Content-Type")
                            .orElse("")
                            .toLowerCase(Locale.ROOT)
                            .startsWith("application/json")) unavailable();
            var body = json.readTree(response.body());
            if (body == null
                    || !body.isObject()
                    || !body.path("id").isString()
                    || !body.path("id").stringValue().matches("[0-9a-fA-F]{32}")
                    || !body.path("name").isString()
                    || !body.path("name").stringValue().matches("[A-Za-z0-9_]{1,16}")
                    || !body.path("name").stringValue().equalsIgnoreCase(name)) unavailable();
            String value = body.path("id").stringValue();
            UUID uuid =
                    UUID.fromString(
                            value.substring(0, 8)
                                    + "-"
                                    + value.substring(8, 12)
                                    + "-"
                                    + value.substring(12, 16)
                                    + "-"
                                    + value.substring(16, 20)
                                    + "-"
                                    + value.substring(20));
            return new Evidence(BusinessIds.at(started), name, "FOUND", uuid, started, until);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ApiException(ApiErrorCode.PROFILE_LOOKUP_UNAVAILABLE);
        } catch (Exception invalid) {
            throw new ApiException(ApiErrorCode.PROFILE_LOOKUP_UNAVAILABLE);
        } finally {
            if (pending != null && !pending.isDone()) pending.cancel(true);
            slots.release();
        }
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.PROFILE_LOOKUP_UNAVAILABLE);
    }

    @Override
    public void close() {
        client.shutdownNow();
    }

    private static final class LimitedBody implements HttpResponse.BodySubscriber<String> {
        private final CompletableFuture<String> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private Flow.Subscription subscription;

        @Override
        public CompletionStage<String> getBody() {
            return result;
        }

        @Override
        public void onSubscribe(Flow.Subscription value) {
            subscription = value;
            value.request(1);
        }

        @Override
        public void onNext(List<ByteBuffer> chunks) {
            try {
                for (var chunk : chunks) {
                    if (chunk.remaining() > 16384 - bytes.size())
                        throw new IllegalStateException("Profile response exceeds limit");
                    byte[] data = new byte[chunk.remaining()];
                    chunk.get(data);
                    bytes.writeBytes(data);
                }
                subscription.request(1);
            } catch (Exception invalid) {
                subscription.cancel();
                result.completeExceptionally(invalid);
            }
        }

        @Override
        public void onError(Throwable failure) {
            result.completeExceptionally(failure);
        }

        @Override
        public void onComplete() {
            try {
                result.complete(
                        StandardCharsets.UTF_8
                                .newDecoder()
                                .onMalformedInput(CodingErrorAction.REPORT)
                                .onUnmappableCharacter(CodingErrorAction.REPORT)
                                .decode(ByteBuffer.wrap(bytes.toByteArray()))
                                .toString());
            } catch (Exception invalid) {
                result.completeExceptionally(invalid);
            }
        }
    }
}
