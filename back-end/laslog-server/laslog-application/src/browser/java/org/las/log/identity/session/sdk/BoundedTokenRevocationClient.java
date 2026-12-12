package org.las.log.identity.session.sdk;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.TokenRevocationCustody;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

/** No destination/client secret stored in a task; resolve reviewed current registration at execution. */
public final class BoundedTokenRevocationClient implements AutoCloseable {
    public record Result(TokenRevocationCustody.Outcome outcome,String code) { }
    private final HttpClient http;
    private final CustodyRevocationProperties policy;
    public BoundedTokenRevocationClient(HttpClient http,CustodyRevocationProperties policy){
        if(!policy.enabled() || http.followRedirects()!=HttpClient.Redirect.NEVER) throw new SecurityStateException();
        this.http=http;this.policy=policy;
    }
    public Result revoke(ClientRegistration registration,String hint,String token){
        CompletableFuture<HttpResponse<Void>> pending=null;
        try {
            Object metadata=registration.getProviderDetails().getConfigurationMetadata().get("revocation_endpoint");
            if(!(metadata instanceof String value) || !ClientAuthenticationMethod.CLIENT_SECRET_BASIC.equals(registration.getClientAuthenticationMethod())) {
                return new Result(TokenRevocationCustody.Outcome.RETRY,"CONFIG_UNAVAILABLE");
            }
            URI endpoint=URI.create(value);
            if(endpoint.getHost()==null || endpoint.getUserInfo()!=null || endpoint.getRawFragment()!=null || endpoint.getRawQuery()!=null
                    || !("https".equalsIgnoreCase(endpoint.getScheme()) || ("http".equalsIgnoreCase(endpoint.getScheme())
                    && java.util.Set.of("127.0.0.1","localhost","[::1]").contains(endpoint.getHost())))) {
                return new Result(TokenRevocationCustody.Outcome.RETRY,"CONFIG_UNAVAILABLE");
            }
            String credential=encode(registration.getClientId())+":"+encode(registration.getClientSecret());
            var request=HttpRequest.newBuilder(endpoint).timeout(policy.timeout())
                    .header("Authorization","Basic "+Base64.getEncoder().encodeToString(credential.getBytes(StandardCharsets.UTF_8)))
                    .header("Content-Type","application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString("token="+encode(token)+"&token_type_hint="+encode(hint),StandardCharsets.UTF_8)).build();
            pending=http.sendAsync(request,ignored->new BoundedDiscard());
            int status=pending.get(policy.timeout().toNanos(),TimeUnit.NANOSECONDS).statusCode();
            if(status==200) return new Result(TokenRevocationCustody.Outcome.ACKNOWLEDGED,"HTTP_200");
            if(status==408 || status==429 || status>=500 || status>=300 && status<400) {
                return new Result(TokenRevocationCustody.Outcome.RETRY,"HTTP_RETRY");
            }
            return new Result(TokenRevocationCustody.Outcome.FAILED,"HTTP_4XX");
        }catch(InterruptedException failure){Thread.currentThread().interrupt();return new Result(TokenRevocationCustody.Outcome.RETRY,"NETWORK_UNAVAILABLE");}
        catch(Exception failure){return new Result(TokenRevocationCustody.Outcome.RETRY,"NETWORK_UNAVAILABLE");}
        finally{if(pending!=null && !pending.isDone())pending.cancel(true);}
    }
    private static String encode(String value){return URLEncoder.encode(value,StandardCharsets.UTF_8);}
    @Override public void close(){http.shutdownNow();}
    @Override public String toString(){return "BoundedTokenRevocationClient[REDACTED]";}
    private static class BoundedDiscard implements HttpResponse.BodySubscriber<Void>{
        private final HttpResponse.BodySubscriber<Void> delegate=HttpResponse.BodySubscribers.discarding();
        private Flow.Subscription subscription;private int received;
        @Override public CompletionStage<Void> getBody(){return delegate.getBody();}
        @Override public void onSubscribe(Flow.Subscription value){subscription=value;delegate.onSubscribe(value);}
        @Override public void onNext(List<ByteBuffer> buffers){
            for(var buffer:buffers){if(buffer.remaining()>16384-received){subscription.cancel();delegate.onError(new java.io.IOException("Revocation response exceeded limit"));return;}received+=buffer.remaining();}
            delegate.onNext(buffers);
        }
        @Override public void onError(Throwable error){delegate.onError(error);}
        @Override public void onComplete(){delegate.onComplete();}
    }
}
