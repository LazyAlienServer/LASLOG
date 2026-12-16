package org.las.log.identity.c2.transport;

import java.io.IOException;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import javax.net.ssl.SSLParameters;
import org.las.log.identity.c2.FormalStreamStore;
import org.las.log.identity.c2.FormalStreamStore.Event;
import org.las.log.identity.c2.FormalStreamStore.Head;
import org.las.log.identity.c2.FormalStreamStore.Kind;
import org.las.log.identity.c2.FormalStreamStore.Scope;
import org.las.log.identity.c2.FormalStreamStore.SnapshotAck;
import org.las.log.identity.c2.FormalStreamStore.SnapshotEntry;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Formal stream wire bound to an exact issuer and recipient over HTTPS. */
final class FormalStreamHttp implements AutoCloseable {
    private static final String PREFIX = "/.well-known/las-revocation-stream/v2/";
    private static final int HEAD_BYTES = 4 * 1024;
    private static final int PAGE_BYTES = 128 * 1024;
    private static final Set<String> HEAD =
            Set.of("issuer", "recipient", "epoch", "oldest", "through");
    private static final Set<String> PAGE =
            Set.of("issuer", "recipient", "epoch", "after", "through", "next", "events");
    private static final Set<String> EVENT =
            Set.of("sequence", "eventId", "kind", "scopeRef", "authoritativeVersion");
    private static final Set<String> SNAPSHOT =
            Set.of(
                    "issuer",
                    "recipient",
                    "epoch",
                    "snapshotId",
                    "cut",
                    "after",
                    "next",
                    "total",
                    "digest",
                    "entries");
    private static final Set<String> SNAPSHOT_ENTRY =
            Set.of("kind", "scopeRef", "authoritativeVersion");
    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");
    private static final JsonMapper JSON =
            JsonMapper.builder(
                            JsonFactory.builder()
                                    .streamReadConstraints(
                                            StreamReadConstraints.builder()
                                                    .maxNestingDepth(5)
                                                    .maxStringLength(2048)
                                                    .maxNumberLength(20)
                                                    .build())
                                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                                    .build())
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();

    enum Failure {
        AUTHENTICATION,
        RATE_LIMITED,
        UNAVAILABLE,
        TIMEOUT,
        INVALID_RESPONSE,
        CONTRADICTION,
        EPOCH_MISMATCH,
        PAGE_RANGE_UNAVAILABLE,
        SNAPSHOT_UNAVAILABLE
    }

    record SnapshotPage(
            UUID id, long cut, int total, String digest, int next, List<SnapshotEntry> entries) {}

    static final class WireFailure extends RuntimeException {
        final Failure kind;
        final Duration retryAfter;

        WireFailure(Failure kind) {
            this(kind, Duration.ZERO);
        }

        WireFailure(Failure kind, Duration retryAfter) {
            super(kind.name(), null, false, false);
            this.kind = kind;
            this.retryAfter = retryAfter;
        }
    }

    private final HttpClient http;
    private final URI endpoint;
    private final FormalTransportProperties properties;
    private final String authorization;
    private final Scope scope;

    FormalStreamHttp(FormalTransportProperties properties, Scope scope) {
        this.properties = properties;
        this.scope = scope;
        this.endpoint = FormalTransportProperties.origin(scope).resolve(PREFIX);
        var tls = new SSLParameters();
        tls.setEndpointIdentificationAlgorithm("HTTPS");
        this.http =
                HttpClient.newBuilder()
                        .sslParameters(tls)
                        .connectTimeout(properties.timeout())
                        .proxy(ProxySelector.of(null))
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .build();
        this.authorization =
                "Basic "
                        + Base64.getEncoder()
                                .encodeToString(
                                        (properties.clientId() + ":" + properties.clientSecret())
                                                .getBytes(StandardCharsets.US_ASCII));
    }

    Head head() {
        JsonNode body = object(exchange("head", Map.of(), 200, HEAD_BYTES), HEAD);
        String epoch = bind(body);
        long oldest = number(body, "oldest", 1);
        long through = number(body, "through", 0);
        if (through == Long.MAX_VALUE || oldest - 1 > through)
            throw new WireFailure(Failure.CONTRADICTION);
        return new Head(epoch, oldest, through);
    }

    List<Event> page(String epoch, long after, long through, int limit) {
        JsonNode body =
                object(
                        exchange(
                                "page",
                                Map.of(
                                        "epoch", epoch, "after", after, "through", through, "limit",
                                        limit),
                                200,
                                PAGE_BYTES),
                        PAGE);
        checkEpoch(body, epoch);
        if (number(body, "after", 0) != after || number(body, "through", 0) != through) {
            throw new WireFailure(Failure.CONTRADICTION);
        }
        JsonNode entries = body.get("events");
        if (!entries.isArray() || entries.size() > limit)
            throw new WireFailure(Failure.INVALID_RESPONSE);
        if (entries.size() != Math.min(through - after, limit))
            throw new WireFailure(Failure.CONTRADICTION);
        var events = new ArrayList<Event>(entries.size());
        long next = after;
        for (JsonNode entry : entries) {
            checkFields(entry, EVENT);
            if (number(entry, "sequence", 1) != ++next)
                throw new WireFailure(Failure.CONTRADICTION);
            var kind = kind(entry);
            if (kind == Kind.PARTICIPATION_ACTIVE) throw new WireFailure(Failure.INVALID_RESPONSE);
            events.add(
                    new Event(
                            next,
                            matching(entry, "eventId", UUID_TEXT, 36),
                            kind,
                            matching(entry, "scopeRef", UUID_TEXT, 36),
                            number(entry, "authoritativeVersion", 1)));
        }
        if (number(body, "next", 0) != next) throw new WireFailure(Failure.CONTRADICTION);
        return events;
    }

    SnapshotPage snapshot(String epoch, UUID id, int after) {
        int limit = FormalTransportProperties.MAX_PAGE_SIZE;
        Map<String, ?> request =
                id == null
                        ? Map.of("epoch", epoch, "limit", limit)
                        : Map.of("epoch", epoch, "snapshotId", id, "after", after, "limit", limit);
        JsonNode body = object(exchange("snapshot", request, 200, PAGE_BYTES), SNAPSHOT);
        checkEpoch(body, epoch);
        UUID returned = UUID.fromString(matching(body, "snapshotId", UUID_TEXT, 36));
        long cut = number(body, "cut", 0);
        long total = number(body, "total", 0);
        long next = number(body, "next", 0);
        String digest = matching(body, "digest", DIGEST, 64);
        JsonNode entries = body.get("entries");
        if ((id != null && !id.equals(returned))
                || cut == Long.MAX_VALUE
                || total > FormalStreamStore.MAX_SNAPSHOT_ENTRIES
                || after > total
                || number(body, "after", 0) != after
                || !entries.isArray()
                || entries.size() != Math.min(total - after, limit)
                || next != after + entries.size()) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
        var facts = new ArrayList<SnapshotEntry>(entries.size());
        for (JsonNode entry : entries) {
            checkFields(entry, SNAPSHOT_ENTRY);
            facts.add(
                    new SnapshotEntry(
                            kind(entry),
                            matching(entry, "scopeRef", UUID_TEXT, 36),
                            number(entry, "authoritativeVersion", 1)));
        }
        return new SnapshotPage(returned, cut, (int) total, digest, (int) next, facts);
    }

    void acknowledge(String epoch, long appliedThrough) {
        exchange("ack", Map.of("epoch", epoch, "appliedThrough", appliedThrough), 204, 0);
    }

    void acknowledgeSnapshot(String epoch, SnapshotAck snapshot) {
        exchange(
                "ack",
                Map.of(
                        "epoch",
                        epoch,
                        "appliedThrough",
                        snapshot.cut(),
                        "snapshotId",
                        snapshot.id()),
                204,
                0);
    }

    private String bind(JsonNode body) {
        if (!scope.issuer().equals(token(body, "issuer", 512))
                || !scope.recipient().equals(token(body, "recipient", 100))) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
        return matching(body, "epoch", FormalTransportProperties.EPOCH, 64);
    }

    private void checkEpoch(JsonNode body, String epoch) {
        if (!epoch.equals(bind(body))) throw new WireFailure(Failure.EPOCH_MISMATCH);
    }

    private static Kind kind(JsonNode node) {
        try {
            return Kind.valueOf(token(node, "kind", 21));
        } catch (IllegalArgumentException invalid) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
    }

    private byte[] exchange(
            String operation, Map<String, ?> payload, int expectedStatus, int maxBytes) {
        var request =
                HttpRequest.newBuilder(endpoint.resolve(operation))
                        .timeout(properties.timeout())
                        .header("Authorization", authorization)
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json, application/problem+json")
                        .POST(
                                HttpRequest.BodyPublishers.ofByteArray(
                                        JSON.writeValueAsBytes(payload)))
                        .build();
        var pending =
                http.sendAsync(
                        request,
                        info ->
                                new BoundedBody(
                                        info.statusCode() == expectedStatus
                                                ? maxBytes
                                                : HEAD_BYTES));
        try {
            // A request timeout alone does not bound a peer that stalls after sending headers.
            HttpResponse<byte[]> response =
                    pending.get(properties.timeout().toNanos(), TimeUnit.NANOSECONDS);
            int status = response.statusCode();
            if (status == 401 || status == 403) throw new WireFailure(Failure.AUTHENTICATION);
            if (status == 429
                    || (status == 503
                            && response.headers().firstValue("Retry-After").isPresent())) {
                throw new WireFailure(Failure.RATE_LIMITED, retryAfter(response));
            }
            if (status >= 500) throw new WireFailure(Failure.UNAVAILABLE);
            if (status == 409) throw conflict(operation, response);
            if (status != expectedStatus) throw new WireFailure(Failure.INVALID_RESPONSE);
            if (expectedStatus == 200) {
                checkJsonHeaders(response, "json");
            } else if (!response.headers().allValues("Transfer-Encoding").isEmpty()
                    || response.headers().allValues("Content-Length").stream()
                            .anyMatch(length -> !"0".equals(length))) {
                throw new WireFailure(Failure.INVALID_RESPONSE);
            }
            return response.body();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new WireFailure(Failure.UNAVAILABLE);
        } catch (TimeoutException timeout) {
            throw new WireFailure(Failure.TIMEOUT);
        } catch (ExecutionException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof OversizedBody) throw new WireFailure(Failure.INVALID_RESPONSE);
            if (cause instanceof java.net.http.HttpTimeoutException)
                throw new WireFailure(Failure.TIMEOUT);
            throw new WireFailure(Failure.UNAVAILABLE);
        } finally {
            if (!pending.isDone()) pending.cancel(true);
        }
    }

    private static WireFailure conflict(String operation, HttpResponse<byte[]> response) {
        checkJsonHeaders(response, "problem+json");
        JsonNode body = json(response.body());
        if (body == null
                || !body.isObject()
                || !body.has("code")
                || !body.has("status")
                || !body.path("type").isString()
                || !body.path("title").isString()
                || !body.has("requestId")
                || number(body, "status", 409) != 409) {
            return new WireFailure(Failure.INVALID_RESPONSE);
        }
        matching(body, "requestId", UUID_TEXT, 36);
        String code = token(body, "code", 64);
        return new WireFailure(
                switch (operation) {
                    case "page" ->
                            switch (code) {
                                case "EPOCH_MISMATCH" -> Failure.EPOCH_MISMATCH;
                                case "PAGE_RANGE_UNAVAILABLE" -> Failure.PAGE_RANGE_UNAVAILABLE;
                                case "LEDGER_NOT_CONTIGUOUS" -> Failure.CONTRADICTION;
                                default -> Failure.INVALID_RESPONSE;
                            };
                    case "snapshot", "ack" ->
                            switch (code) {
                                case "EPOCH_MISMATCH" -> Failure.EPOCH_MISMATCH;
                                case "ACK_PREFIX_NOT_DELIVERED" ->
                                        operation.equals("ack")
                                                ? Failure.CONTRADICTION
                                                : Failure.INVALID_RESPONSE;
                                case "SNAPSHOT_UNAVAILABLE",
                                        "SNAPSHOT_NOT_VERIFIED",
                                        "SNAPSHOT_RANGE_UNAVAILABLE" ->
                                        Failure.SNAPSHOT_UNAVAILABLE;
                                default -> Failure.INVALID_RESPONSE;
                            };
                    default -> Failure.INVALID_RESPONSE;
                });
    }

    private static Duration retryAfter(HttpResponse<?> response) {
        try {
            String value = response.headers().firstValue("Retry-After").orElse("1");
            Duration delay =
                    value.matches("[0-9]{1,9}")
                            ? Duration.ofSeconds(Long.parseLong(value))
                            : Duration.between(
                                    Instant.now(),
                                    ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                                            .toInstant());
            if (delay.compareTo(Duration.ofSeconds(1)) < 0) return Duration.ofSeconds(1);
            return delay.compareTo(Duration.ofHours(24)) > 0 ? Duration.ofHours(24) : delay;
        } catch (IllegalArgumentException | java.time.DateTimeException invalid) {
            return Duration.ofSeconds(1);
        }
    }

    private static void checkJsonHeaders(HttpResponse<?> response, String subtype) {
        try {
            var headers = response.headers().allValues("Content-Type");
            if (headers.size() != 1
                    || !response.headers().allValues("Content-Encoding").isEmpty()) {
                throw new WireFailure(Failure.INVALID_RESPONSE);
            }
            MimeType type = MimeTypeUtils.parseMimeType(headers.getFirst());
            if (!"application".equalsIgnoreCase(type.getType())
                    || !subtype.equalsIgnoreCase(type.getSubtype())
                    || type.getParameters().keySet().stream()
                            .anyMatch(p -> !"charset".equalsIgnoreCase(p))
                    || (type.getCharset() != null
                            && !StandardCharsets.UTF_8.equals(type.getCharset()))) {
                throw new WireFailure(Failure.INVALID_RESPONSE);
            }
        } catch (IllegalArgumentException invalid) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
    }

    private static JsonNode object(byte[] body, Set<String> fields) {
        JsonNode value = json(body);
        checkFields(value, fields);
        return value;
    }

    private static JsonNode json(byte[] body) {
        try {
            return JSON.readTree(
                    StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString());
        } catch (CharacterCodingException | JacksonException invalid) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
    }

    private static void checkFields(JsonNode node, Set<String> fields) {
        if (node == null || !node.isObject() || !node.propertyNames().equals(fields)) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
    }

    private static String token(JsonNode node, String field, int maximumLength) {
        JsonNode value = node.get(field);
        if (!value.isString()
                || !FormalTransportProperties.visibleAscii(value.stringValue(), maximumLength)) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
        return value.stringValue();
    }

    private static String matching(JsonNode node, String field, Pattern pattern, int maxLength) {
        String value = token(node, field, maxLength);
        if (!pattern.matcher(value).matches()) throw new WireFailure(Failure.INVALID_RESPONSE);
        return value;
    }

    private static long number(JsonNode node, String field, long minimum) {
        JsonNode value = node.get(field);
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < minimum) {
            throw new WireFailure(Failure.INVALID_RESPONSE);
        }
        return value.longValue();
    }

    @Override
    public void close() {
        http.shutdownNow();
    }

    private static final class OversizedBody extends IOException {}

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate =
                HttpResponse.BodySubscribers.ofByteArray();
        private final int maxBytes;
        private Flow.Subscription subscription;
        private int received;

        BoundedBody(int maxBytes) {
            this.maxBytes = maxBytes;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return delegate.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription incoming) {
            subscription = incoming;
            delegate.onSubscribe(incoming);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > maxBytes - received) {
                    subscription.cancel();
                    delegate.onError(new OversizedBody());
                    return;
                }
                received += buffer.remaining();
            }
            delegate.onNext(buffers);
        }

        @Override
        public void onError(Throwable failure) {
            delegate.onError(failure);
        }

        @Override
        public void onComplete() {
            delegate.onComplete();
        }
    }
}
