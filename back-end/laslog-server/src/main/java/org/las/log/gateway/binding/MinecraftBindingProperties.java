package org.las.log.gateway.binding;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("laslog.gateway.binding")
public record MinecraftBindingProperties(boolean enabled,URI confirmationOrigin,String activeDigestKeyId,Map<String,String> digestKeys,
        Duration minimumReplacementInterval,int maximumChallengesPerConnection) {
    public void validate(){
        if(confirmationOrigin==null || !"https".equals(confirmationOrigin.getScheme()) || confirmationOrigin.getHost()==null || confirmationOrigin.getRawUserInfo()!=null
            || confirmationOrigin.getRawQuery()!=null || confirmationOrigin.getRawFragment()!=null || !(confirmationOrigin.getPath().isEmpty() || confirmationOrigin.getPath().equals("/"))
            || minimumReplacementInterval==null || minimumReplacementInterval.isNegative() || minimumReplacementInterval.toMillis()<1
            || maximumChallengesPerConnection<1 || maximumChallengesPerConnection>100)throw new IllegalArgumentException("Explicit Minecraft binding configuration required");
    }
    @Override public String toString(){return "MinecraftBindingProperties[enabled="+enabled+", keys=REDACTED]";}
}
