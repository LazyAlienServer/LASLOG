package org.las.log.identity.session.sdk;

import java.time.Duration;

import org.las.log.identity.session.SecurityStateException;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Explicit session policy supplied by the future reviewed BFF configuration. */
@ConfigurationProperties("laslog.sso-session-adapters")
public record CustodySessionAdapterProperties(boolean enabled, Duration idleLifetime, Duration absoluteLifetime) {
    public CustodySessionAdapterProperties {
        if (enabled && (idleLifetime == null || absoluteLifetime == null || idleLifetime.getSeconds() < 1
                || idleLifetime.getSeconds() > Integer.MAX_VALUE || idleLifetime.getNano() != 0
                || idleLifetime.isNegative() || absoluteLifetime.isNegative()
                || idleLifetime.compareTo(absoluteLifetime) > 0)) throw new SecurityStateException();
    }
}
