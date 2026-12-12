package org.las.log.identity.bff;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

/** Nimbus uses this public RestOperations exchange; finite full-body GET, no redirects. */
public final class BoundedJwksClient extends RestTemplate implements AutoCloseable {
    private final BffProperties policy;
    private final HttpClient http;
    public BoundedJwksClient(BffProperties policy) {
        this.policy = policy;
        http = HttpClient.newBuilder().connectTimeout(policy.httpTimeout()).followRedirects(HttpClient.Redirect.NEVER).build();
    }
    @Override @SuppressWarnings("unchecked")
    public <T> ResponseEntity<T> exchange(RequestEntity<?> request, Class<T> responseType) {
        if (!request.getUrl().equals(policy.jwkSetUri()) || responseType != String.class
                || request.getMethod() != org.springframework.http.HttpMethod.GET) throw unavailable();
        var pending = http.sendAsync(HttpRequest.newBuilder(request.getUrl()).timeout(policy.httpTimeout())
                .header("Accept", "application/json").GET().build(), ignored -> new Body());
        try {
            var response = pending.get(policy.httpTimeout().toNanos(), TimeUnit.NANOSECONDS);
            var type = org.springframework.http.MediaType.parseMediaType(response.headers().firstValue("Content-Type").orElse(""));
            if (response.statusCode() != 200 || !"application".equalsIgnoreCase(type.getType()) || !"json".equalsIgnoreCase(type.getSubtype())
                    || (type.getCharset() != null && !StandardCharsets.UTF_8.equals(type.getCharset()))) {
                throw unavailable();
            }
            return ResponseEntity.ok((T) new String(response.body(), StandardCharsets.UTF_8));
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt(); throw unavailable();
        } catch (Exception failure) { throw unavailable(); }
        finally { if (!pending.isDone()) pending.cancel(true); }
    }
    private static JwksUnavailableException unavailable() { return new JwksUnavailableException(); }
    static final class JwksUnavailableException extends RestClientException {
        JwksUnavailableException() { super("Signing keys unavailable"); }
    }
    @Override public void close() { http.shutdownNow(); }
    private static final class Body implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private int received;
        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        @Override public void onSubscribe(Flow.Subscription value) { subscription = value; delegate.onSubscribe(value); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (var buffer : buffers) {
                if (buffer.remaining() > 128 * 1024 - received) {
                    subscription.cancel(); delegate.onError(new IOException("Signing key response limit")); return;
                }
                received += buffer.remaining();
            }
            delegate.onNext(buffers);
        }
        @Override public void onError(Throwable failure) { delegate.onError(failure); }
        @Override public void onComplete() { delegate.onComplete(); }
    }
}
