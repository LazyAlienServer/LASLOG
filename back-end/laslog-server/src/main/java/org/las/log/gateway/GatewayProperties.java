package org.las.log.gateway;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.gateway")
public record GatewayProperties(boolean enabled, String activeDigestKeyId, Map<String, String> digestKeys, boolean developmentLoopbackHttp) {
    @Override public String toString() { return "GatewayProperties[enabled=" + enabled + ", keys=REDACTED]"; }
}
