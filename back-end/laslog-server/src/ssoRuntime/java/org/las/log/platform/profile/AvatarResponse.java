package org.las.log.platform.profile;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

final class AvatarResponse {
    private final AvatarBudget budget;
    AvatarResponse(AvatarBudget budget) { this.budget=budget; }

    static UUID subject(Authentication auth) {
        if(!(auth instanceof OAuth2AuthenticationToken oauth) || !(oauth.getPrincipal() instanceof OidcUser user))
            throw new ApiException(ApiErrorCode.AUTHENTICATION_REQUIRED);
        return UUID.fromString(user.getSubject());
    }

    void write(HttpServletRequest request,HttpServletResponse response,UUID actor,boolean thumbnail,
            Function<AvatarBudget.Lease,byte[]> protectedRead) throws IOException {
        var lease=budget.acquireRead(actor,thumbnail);
        AsyncContext async=null;
        boolean handedOff=false;
        try {
            byte[] png=protectedRead.apply(lease);
            if(png==null)throw new ApiException(ApiErrorCode.RESOURCE_NOT_FOUND);
            var transport=AvatarTransportValve.transport(request);
            if(transport==null)throw new ApiException(ApiErrorCode.FILE_TRANSFER_FAILED);
            lease.beginWrite();
            var output=response.getOutputStream();
            async=request.startAsync(request,response);
            async.setTimeout(lease.writeTimeoutMillis());
            var transfer=new Transfer(async,output,lease,png,transport);
            async.addListener(transfer);
            response.setContentType("image/png");response.setContentLength(png.length);
            response.setHeader("Cache-Control","private, no-store");
            response.setHeader("X-Content-Type-Options","nosniff");
            response.setHeader("Cross-Origin-Resource-Policy","same-origin");
            output.setWriteListener(transfer);
            handedOff=true;
        } finally {
            if(!handedOff) {
                lease.close();
                if(async!=null)async.complete();
            }
        }
    }

    private static final class Transfer implements WriteListener, AsyncListener {
        private final AsyncContext async;
        private final ServletOutputStream output;
        private final AvatarBudget.Lease lease;
        private final org.apache.coyote.Response transport;
        private final long deadline;
        private byte[] png;
        private int offset;
        private boolean flushed;
        Transfer(AsyncContext async,ServletOutputStream output,AvatarBudget.Lease lease,byte[] png,org.apache.coyote.Response transport) {
            this.async=async;this.output=output;this.lease=lease;this.png=png;this.transport=transport;
            this.deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(lease.writeTimeoutMillis());
        }
        @Override public synchronized void onWritePossible() {
            if(png==null)return;
            try {
                while(output.isReady()) {
                    if(System.nanoTime()-deadline>=0) { timeout();return; }
                    if(offset==png.length) {
                        if(flushed) { finish(null);return; }
                        flushed=true;output.flush();continue;
                    }
                    int size=Math.min(8192,png.length-offset);
                    output.write(png,offset,size);offset+=size;
                }
            } catch(IOException disconnected) { finish(disconnected); }
        }
        private synchronized void finish(IOException failure) {
            if(png==null)return;
            png=null;
            if(failure!=null) {
                try { AvatarTransportValve.abort(transport,failure); }
                finally { lease.close(); }
            }
            async.complete();
        }
        @Override public void onError(Throwable failure) { finish(new IOException("Avatar transfer aborted",failure)); }
        @Override public synchronized void onComplete(AsyncEvent event) { png=null;lease.close(); }
        @Override public void onError(AsyncEvent event) { onError(event.getThrowable()); }
        @Override public void onTimeout(AsyncEvent event) { timeout(); }
        private void timeout() { finish(new InterruptedIOException("Avatar write deadline exceeded")); }
        @Override public void onStartAsync(AsyncEvent event) { }
    }
}
