package org.las.log.identity.session.sdk;

import org.las.log.identity.session.LogoutReplayCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.sso.client.LasSsoLogoutReplayStore;
import java.time.Instant;

public final class CustodyLogoutReplayStore implements LasSsoLogoutReplayStore {
    private final LogoutReplayCustody custody;
    private final String issuer;
    private final String registration;
    public CustodyLogoutReplayStore(LogoutReplayCustody custody, String issuer, String registration) {
        this.custody = custody; this.issuer = issuer; this.registration = registration;
    }
    @Override public boolean accept(String issuer, String jti, String digest, Instant retainUntil) {
        // Accept-only cannot establish execution success; require the supported process SPI.
        throw new SecurityStateException();
    }
    @Override public Result process(String issuer, String jti, String digest, Instant retainUntil, Runnable execution) {
        if (!this.issuer.equals(issuer) || execution == null) throw new SecurityStateException();
        var claim = custody.claim(issuer, registration, jti, digest, retainUntil);
        if (claim.state() == LogoutReplayCustody.State.CONFLICT) return Result.CONFLICT;
        if (claim.state() == LogoutReplayCustody.State.SUCCESS) return Result.SUCCESS;
        if (claim.state() == LogoutReplayCustody.State.IN_PROGRESS) return Result.IN_PROGRESS;
        try {
            execution.run();
        } catch (RuntimeException exception) {
            try { custody.finish(issuer, registration, jti, claim.leaseId(), false); }
            catch (RuntimeException ignored) { /* crash/DB-failure lease expiry permits a later retry */ }
            throw new SecurityStateException();
        }
        return custody.finish(issuer, registration, jti, claim.leaseId(), true) ? Result.SUCCESS : Result.IN_PROGRESS;
    }
}
