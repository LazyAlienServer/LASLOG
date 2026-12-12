package org.las.log.identity.session.sdk;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.sso-backchannel")
public record CustodyBackChannelProperties(Duration replayRetention) {}
