package org.las.log.identity.access;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.sso.access")
public record SsoAccessProperties(
        boolean enabled,
        String issuer,
        URI queryBaseUri,
        String clientId,
        String clientSecret,
        Duration timeout) {

    public SsoAccessProperties {
        timeout = timeout == null ? Duration.ofSeconds(2) : timeout;
        if (enabled) {
            if (issuer == null
                    || issuer.length() > 2048
                    || !safeUri(URI.create(issuer))
                    || !safeUri(queryBaseUri)
                    || clientId == null
                    || clientId.isBlank()
                    || clientId.contains(":")
                    || clientId.length() > 128
                    || clientSecret == null
                    || clientSecret.isBlank()
                    || clientSecret.length() > 512
                    || clientId.chars().anyMatch(Character::isISOControl)
                    || clientSecret.chars().anyMatch(Character::isISOControl)
                    || timeout.compareTo(Duration.ofMillis(100)) < 0
                    || timeout.compareTo(Duration.ofSeconds(10)) > 0) {
                throw new IllegalArgumentException(
                        "Invalid LASLOG SSO service-access configuration");
            }
        }
    }

    private static boolean safeUri(URI uri) {
        if (uri == null
                || !uri.isAbsolute()
                || uri.getHost() == null
                || uri.getUserInfo() != null
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null) return false;
        if ("https".equalsIgnoreCase(uri.getScheme())) return true;
        String host = uri.getHost();
        return "http".equalsIgnoreCase(uri.getScheme())
                && ("127.0.0.1".equals(host)
                        || "localhost".equalsIgnoreCase(host)
                        || "[::1]".equals(host)
                        || "::1".equals(host));
    }

    @Override
    public String toString() {
        return "SsoAccessProperties[enabled=" + enabled + ", credentials=REDACTED]";
    }
}
