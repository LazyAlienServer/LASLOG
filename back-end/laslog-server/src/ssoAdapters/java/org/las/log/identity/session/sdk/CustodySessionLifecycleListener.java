package org.las.log.identity.session.sdk;

import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionIdListener;
import jakarta.servlet.http.HttpSessionListener;
import org.las.sso.client.LasSsoSessionLifecycleListener;

/** Retains SDK reindex semantics: unregister is index-only, not local login termination. */
public final class CustodySessionLifecycleListener implements HttpSessionListener, HttpSessionIdListener {
    private final CustodyAuthorizedClientRepository clients;
    private final LasSsoSessionLifecycleListener sdk;
    public CustodySessionLifecycleListener(CustodyAuthorizedClientRepository clients, LasSsoSessionLifecycleListener sdk) {
        this.clients = clients;
        this.sdk = sdk;
    }
    @Override public void sessionDestroyed(HttpSessionEvent event) {
        try { clients.destroyed(event.getSession()); }
        catch (RuntimeException ignored) { /* latch preserves local refusal; never stop container destruction */ }
        finally { if (sdk != null) sdk.sessionDestroyed(event); }
    }
    @Override public void sessionIdChanged(HttpSessionEvent event, String oldSessionId) {
        clients.rotated(event.getSession(), oldSessionId);
        if (sdk == null) return; // Independent bindings are owned and rotated by custody above.
        try { sdk.sessionIdChanged(event, oldSessionId); }
        catch (RuntimeException exception) {
            // The SDK may have failed before container attribute unbinding completed.
            try { clients.destroyed(event.getSession()); }
            catch (RuntimeException ignored) { /* original SDK failure remains the reported failure */ }
            throw exception;
        }
    }
}
