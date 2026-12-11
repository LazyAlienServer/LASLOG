package org.las.log.identity.session.sdk;

import java.time.Duration;

import org.las.log.identity.session.SecurityStateException;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Explicit local login policy; there are no implicit BFF lifetimes. */
@ConfigurationProperties("laslog.sso-session-adapters")
public record CustodySessionAdapterProperties(boolean enabled, Duration idleLifetime, Duration absoluteLifetime) {
    private static final Duration MAX_ABSOLUTE_LIFETIME = Duration.ofDays(90);

    public CustodySessionAdapterProperties {
        if (enabled && (idleLifetime == null || absoluteLifetime == null || idleLifetime.getSeconds() < 1
                || idleLifetime.getNano() != 0 || absoluteLifetime.compareTo(MAX_ABSOLUTE_LIFETIME) > 0
                || idleLifetime.compareTo(absoluteLifetime) > 0)) throw new SecurityStateException();
    }
}
