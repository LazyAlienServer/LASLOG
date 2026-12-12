package org.las.log.identity.session.sdk;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.function.BooleanSupplier;
import org.las.log.identity.session.LogoutReplayCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.sso.client.LasSsoIndependentSession;
import org.las.sso.client.LasSsoLogoutReplayStore;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Adapts the SDK's verified login to the same custody rows and formal effect locks as LASLOG. */
public final class IndependentBrowserSessionAdapter
        implements LasSsoIndependentSession.AuthenticatedActivityAdapter {
    // No-match BCL cannot know the login's cohort. Cover every supported callback, even after a
    // config reduction.
    private static final Duration SID_GUARD_LIFETIME = Duration.ofDays(90).plusHours(1);
    private final CustodyAuthorizedClientRepository clients;
    private final SessionTokenCustody custody;
    private final LogoutReplayCustody replay;
    private final String issuer;
    private final String recipient;

    public IndependentBrowserSessionAdapter(
            CustodyAuthorizedClientRepository clients,
            SessionTokenCustody custody,
            LogoutReplayCustody replay,
            String issuer,
            String recipient) {
        this.clients = clients;
        this.custody = custody;
        this.replay = replay;
        this.issuer = issuer;
        this.recipient = recipient;
    }

    @Override
    public boolean establish(LasSsoIndependentSession.Login login, BooleanSupplier stillValid) {
        if (!issuer.equals(login.identity().issuer())
                || !recipient.equals(login.identity().clientId())
                || !(RequestContextHolder.getRequestAttributes()
                        instanceof ServletRequestAttributes request)) return false;
        return clients.establishIndependent(request.getRequest(), login, stillValid);
    }

    @Override
    public boolean permits(LasSsoIndependentSession.Login login) {
        return clients.permitsIndependent(login);
    }

    @Override
    public Instant admitAuthenticated(
            LasSsoIndependentSession.Login login,
            HttpServletRequest request,
            Duration idleLifetime) {
        return clients.admitIndependent(login, request, idleLifetime);
    }

    @Override
    public boolean whileActive(LasSsoIndependentSession.Login login, BooleanSupplier work) {
        return clients.whileIndependentActive(login, work);
    }

    @Override
    public void end(LasSsoIndependentSession.Login login) {
        clients.endIndependent(login);
    }

    @Override
    public LasSsoLogoutReplayStore.Result receiveBackChannel(
            LasSsoIndependentSession.BackChannelLogout logout) {
        if (!issuer.equals(logout.issuer()) || !recipient.equals(logout.clientId()))
            throw new SecurityStateException();
        var result =
                custody.receiveIndependentLogout(
                        replay,
                        issuer,
                        recipient,
                        logout.sid(),
                        logout.jwtId(),
                        logout.tokenDigest(),
                        logout.replayUntil(),
                        SID_GUARD_LIFETIME);
        return switch (result) {
            case SUCCESS -> LasSsoLogoutReplayStore.Result.SUCCESS;
            case CONFLICT -> LasSsoLogoutReplayStore.Result.CONFLICT;
        };
    }
}
