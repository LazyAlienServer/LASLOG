package org.las.log.identity.session.sdk;

import java.time.Duration;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.TokenRevocationCustody.Policy;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.sso.revocation")
public record CustodyRevocationProperties(
        boolean enabled,
        Duration timeout,
        Duration lease,
        int maxAttempts,
        Duration backoff,
        Duration maxBackoff,
        Duration receiptRetention,
        Duration failedSecretRetention,
        int cleanupBatch) {
    public CustodyRevocationProperties {
        if (enabled) {
            if (timeout == null
                    || timeout.compareTo(Duration.ofMillis(100)) < 0
                    || timeout.compareTo(Duration.ofSeconds(30)) > 0
                    || lease == null
                    || lease.compareTo(timeout.plusSeconds(1)) <= 0)
                throw new SecurityStateException();
            new Policy(
                    lease,
                    maxAttempts,
                    backoff,
                    maxBackoff,
                    receiptRetention,
                    failedSecretRetention,
                    cleanupBatch);
        }
    }

    public Policy policy() {
        return new Policy(
                lease,
                maxAttempts,
                backoff,
                maxBackoff,
                receiptRetention,
                failedSecretRetention,
                cleanupBatch);
    }
}
