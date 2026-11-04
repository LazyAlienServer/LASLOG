package org.las.log.gateway.execution;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.gateway.execution")
public record GatewayExecutionProperties(boolean enabled,Duration maximumWait,Duration checkInterval,int maximumConcurrentPolls,int maximumBatch) {
    public void validate(){if(maximumWait==null || maximumWait.toMillis()<1 || maximumWait.compareTo(Duration.ofSeconds(20))>0
        || checkInterval==null || checkInterval.toMillis()<1 || checkInterval.compareTo(maximumWait)>0
        || maximumConcurrentPolls<1 || maximumConcurrentPolls>64 || maximumBatch<1 || maximumBatch>100)throw new IllegalArgumentException("Explicit valid gateway execution bounds required");}
}
