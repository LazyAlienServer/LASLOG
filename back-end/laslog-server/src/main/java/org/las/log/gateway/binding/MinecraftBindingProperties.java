package org.las.log.gateway.binding;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.gateway.binding")
public record MinecraftBindingProperties(boolean enabled,String activeDigestKeyId,Map<String,String> digestKeys,
        Duration minimumReplacementInterval,int maximumChallengesPerConnection) {
    public void validate(){
        if(minimumReplacementInterval==null || minimumReplacementInterval.isNegative() || minimumReplacementInterval.toMillis()<1
            || maximumChallengesPerConnection<1 || maximumChallengesPerConnection>100)throw new IllegalArgumentException("Explicit Minecraft binding configuration required");
    }
    @Override public String toString(){return "MinecraftBindingProperties[enabled="+enabled+", keys=REDACTED]";}
}
