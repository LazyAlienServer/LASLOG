package org.las.log.identity.session.sdk;

import java.time.Clock;
import jakarta.servlet.http.HttpSession;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.sso.client.LasSsoBackChannelSessionStore;

/** One reviewed issuer/registration namespace; SDK unregister is index-only, not logout. */
public final class CustodyBackChannelSessionStore implements LasSsoBackChannelSessionStore {
    private final SessionTokenCustody custody;
    private final CustodyAuthorizedClientRepository clients;
    private final String issuer;
    private final String registrationId;
    private final CustodyBackChannelProperties policy;
    private final Clock clock;
    public CustodyBackChannelSessionStore(SessionTokenCustody custody, CustodyAuthorizedClientRepository clients,
            String issuer, String registrationId, CustodyBackChannelProperties policy, Clock clock) {
        this.custody = custody; this.clients = clients; this.issuer = issuer; this.registrationId = registrationId;
        this.policy = policy; this.clock = clock;
    }
    @Override public void register(String sid, String subject, HttpSession session) {
        clients.registerLogoutIndex(sid, subject, session);
    }
    @Override public int invalidate(String sid, String subject) {
        if (sid == null || sid.isBlank()) throw new SecurityStateException();
        RuntimeException storageFailure = null;
        int durable = 0;
        try { durable = custody.revokeSsoSessions(issuer, registrationId, sid, clock.instant().plus(policy.sidRetention())).size(); }
        catch (RuntimeException exception) { storageFailure = exception; }
        // Physical session destruction runs after the DB transaction even when persistence failed.
        int physical = clients.invalidateLogoutScope(issuer, sid);
        if (storageFailure != null) throw new SecurityStateException();
        return Math.max(durable, physical);
    }
    @Override public void unregister(String sessionId) {
        // Durable ownership already uses stable loginId. Rotation/destruction is handled by
        // the LASLOG lifecycle listener; deleting it here would race SDK success reindex.
    }
}
