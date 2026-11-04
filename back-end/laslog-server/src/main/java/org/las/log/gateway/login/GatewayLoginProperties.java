package org.las.log.gateway.login;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** All operational lifetimes/budgets are explicit inputs, not accepted production defaults. */
@ConfigurationProperties("laslog.gateway.login")
public record GatewayLoginProperties(boolean enabled, URI profileBaseUri, Duration profileTimeout,
        Duration profileValidity, Duration attemptValidity, Duration pendingConnectionValidity,
        int maximumProfileConcurrency, int maximumOpenConnections, boolean developmentLoopbackProfileHttp,
        Duration maintenanceInterval,int maintenanceBatch) {
    public void validate() {
        if(profileBaseUri==null || profileBaseUri.getHost()==null || profileBaseUri.getRawUserInfo()!=null
                || profileBaseUri.getRawQuery()!=null || profileBaseUri.getRawFragment()!=null || !profileBaseUri.getPath().endsWith("/")
                || !(profileBaseUri.getScheme().equals("https") || (developmentLoopbackProfileHttp && profileBaseUri.getScheme().equals("http")
                    && java.util.Set.of("localhost","127.0.0.1","[::1]").contains(profileBaseUri.getHost())))
                || !positive(profileTimeout) || profileTimeout.toMillis()<100 || profileTimeout.compareTo(Duration.ofSeconds(10))>0
                || !positive(profileValidity) || !positive(attemptValidity) || !positive(pendingConnectionValidity)
                || attemptValidity.compareTo(profileValidity)>0 || maximumProfileConcurrency<1 || maximumProfileConcurrency>64
                || maximumOpenConnections<1 || maximumOpenConnections>10000 || !positive(maintenanceInterval)
                || maintenanceInterval.toMillis()<100 || maintenanceInterval.compareTo(Duration.ofHours(1))>0 || maintenanceBatch<1 || maintenanceBatch>100)
            throw new IllegalArgumentException("Explicit valid gateway login policy required");
    }
    private static boolean positive(Duration duration) {return duration!=null && !duration.isNegative() && !duration.isZero() && duration.toMillis()>0 && duration.toNanosPart()%1000==0;}
}
