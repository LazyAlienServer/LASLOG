package org.las.log.identity.session.sdk;

import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionIdListener;
import jakarta.servlet.http.HttpSessionListener;

/**
 * Ends independent custody on container destruction and moves only its HTTP ownership on rotation.
 */
public final class CustodySessionLifecycleListener
        implements HttpSessionListener, HttpSessionIdListener {
    private final CustodyAuthorizedClientRepository clients;

    public CustodySessionLifecycleListener(CustodyAuthorizedClientRepository clients) {
        this.clients = clients;
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent event) {
        try {
            clients.destroyed(event.getSession());
        } catch (RuntimeException ignored) {
            /* latch preserves local refusal; never stop container destruction */
        }
    }

    @Override
    public void sessionIdChanged(HttpSessionEvent event, String oldSessionId) {
        clients.rotated(event.getSession(), oldSessionId);
    }
}
