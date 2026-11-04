package org.las.log.gateway.admission;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Explicit development/runtime bounds; no implicit production decision lifetime. */
@ConfigurationProperties("laslog.gateway.admission")
public record GatewayAdmissionProperties(boolean enabled,Duration decisionValidity,int maximumOperationsPerConnection) {
    public void validate(){if(decisionValidity==null || decisionValidity.isNegative() || decisionValidity.isZero()
        || decisionValidity.toMillis()<1 || decisionValidity.compareTo(Duration.ofMinutes(1))>0 || decisionValidity.toNanosPart()%1000!=0
        || maximumOperationsPerConnection<1 || maximumOperationsPerConnection>10000)throw new IllegalArgumentException("Explicit valid gateway admission bounds required");}
}
