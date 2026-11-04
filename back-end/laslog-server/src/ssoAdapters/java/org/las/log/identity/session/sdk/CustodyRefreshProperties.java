package org.las.log.identity.session.sdk;

import java.time.Duration;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Explicit network budget; no runtime TTL/timeout policy is inferred from test fixtures. */
@ConfigurationProperties("laslog.sso-refresh")
public record CustodyRefreshProperties(boolean enabled, Duration timeout) {
    public CustodyRefreshProperties {
        if (enabled && (timeout == null || timeout.compareTo(Duration.ofMillis(100)) < 0
                || timeout.compareTo(Duration.ofSeconds(30)) > 0)) throw new SecurityStateException();
    }
}
