package org.las.log.identity.c2.transport;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.regex.Pattern;
import org.las.log.identity.c2.FormalStreamStore.Scope;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.sso.revocation-sync")
public record FormalTransportProperties(
        String clientId,
        String clientSecret,
        String securityEpoch,
        Duration timeout,
        Duration pollInterval,
        Integer pageSize,
        Integer pagesPerPoll) {
    static final int MAX_PAGE_SIZE = 200;
    static final Pattern EPOCH = Pattern.compile("[A-Za-z0-9._~-]{1,64}");
    private static final Pattern RECIPIENT = Pattern.compile("[A-Za-z0-9._~-]{1,100}");

    public FormalTransportProperties {
        timeout = timeout == null ? Duration.ofSeconds(3) : timeout;
        pollInterval = pollInterval == null ? Duration.ofSeconds(15) : pollInterval;
        pageSize = pageSize == null ? 64 : pageSize;
        pagesPerPoll = pagesPerPoll == null ? 4 : pagesPerPoll;
        if (clientId == null
                || !EPOCH.matcher(clientId).matches()
                || !visibleAscii(clientSecret, 512)
                || clientSecret.length() < 32
                || securityEpoch == null
                || !EPOCH.matcher(securityEpoch).matches()
                || !between(timeout, Duration.ofMillis(100), Duration.ofSeconds(10))
                || !between(pollInterval, Duration.ofSeconds(1), Duration.ofMinutes(5))
                || pageSize < 1
                || pageSize > MAX_PAGE_SIZE
                || pagesPerPoll < 1
                || pagesPerPoll > 8) {
            throw new IllegalArgumentException(
                    "Invalid laslog.sso.revocation-sync settings; check client-id, client-secret, security-epoch and polling limits");
        }
    }

    static URI origin(Scope scope) {
        URI origin = issuerOrigin(scope.issuer());
        if (origin == null
                || !visibleAscii(scope.issuer(), 512)
                || !RECIPIENT.matcher(scope.recipient()).matches()) {
            throw new IllegalArgumentException(
                    "Invalid laslog.sso issuer or client-id for revocation sync");
        }
        return origin;
    }

    private static URI issuerOrigin(String value) {
        try {
            URI uri = new URI(value);
            int port = uri.getPort();
            if (!"https".equals(uri.getScheme())
                    || uri.getHost() == null
                    || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null
                    || uri.getRawFragment() != null
                    || !uri.normalize().equals(uri)
                    || !uri.toASCIIString().equals(value)
                    || port == 0
                    || port > 65535) return null;
            return URI.create("https://" + uri.getRawAuthority());
        } catch (URISyntaxException invalid) {
            return null;
        }
    }

    static boolean visibleAscii(String value, int maxLength) {
        return value != null
                && !value.isEmpty()
                && value.length() <= maxLength
                && value.chars().allMatch(c -> c >= 0x21 && c <= 0x7e);
    }

    private static boolean between(Duration value, Duration minimum, Duration maximum) {
        return value.compareTo(minimum) >= 0 && value.compareTo(maximum) <= 0;
    }

    @Override
    public String toString() {
        return "FormalTransportProperties[redacted]";
    }
}
