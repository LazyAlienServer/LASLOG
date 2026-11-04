package org.las.log.server;

import java.time.Duration;
import org.springframework.core.env.Environment;

/** Domain expiry may be tuned independently of unrelated BFF background work;no new daemon. */
public final class AccessExpiryScheduling {
    private AccessExpiryScheduling(){ }
    public record Bounds(Duration interval,int batch){
        public Bounds { if(interval==null || interval.compareTo(Duration.ofMillis(100))<0 || interval.compareTo(Duration.ofMinutes(5))>0 || batch<1 || batch>100)throw new IllegalArgumentException("Invalid access expiry scheduling bounds"); }
    }
    public static Bounds resolve(Environment environment,String domain,Duration fallbackInterval,int fallbackBatch){
        if(!java.util.Set.of("entitlement","visitor").contains(domain))throw new IllegalArgumentException("Unknown expiry owner");
        String prefix="laslog.access-expiry."+domain+".";
        String interval=environment.getProperty(prefix+"interval");
        return new Bounds(interval==null?fallbackInterval:org.springframework.boot.convert.DurationStyle.detectAndParse(interval),environment.getProperty(prefix+"batch",Integer.class,fallbackBatch));
    }
}
