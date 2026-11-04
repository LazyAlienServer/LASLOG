package org.las.log.identity.session.sdk;

import java.time.Duration;
import org.las.log.identity.session.SecurityStateException;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.sso-backchannel")
public record CustodyBackChannelProperties(boolean enabled, Duration lease, Duration replayRetention,
                                          Duration sidRetention) {
    public CustodyBackChannelProperties {
        if (enabled && (lease == null || lease.compareTo(Duration.ofSeconds(1)) < 0
                || lease.compareTo(Duration.ofMinutes(5)) > 0 || replayRetention == null || sidRetention == null
                || replayRetention.compareTo(Duration.ofMinutes(3)) < 0 || replayRetention.compareTo(lease) <= 0
                || sidRetention.isZero() || sidRetention.isNegative())) throw new SecurityStateException();
    }
}
