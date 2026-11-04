package org.las.log.gateway.login;

import java.time.*;
import java.util.function.LongSupplier;
import org.las.log.api.*;

/** Process-local wall/monotonic disagreement latches refusal; no generic authentication clock skew. */
public final class GatewayLoginClock extends Clock {
    private final Clock wall;private final LongSupplier nanos;private final Instant origin;private final long originNanos;
    private Instant last;private boolean fault;
    public GatewayLoginClock(Clock wall,LongSupplier nanos){this.wall=wall;this.nanos=nanos;origin=wall.instant();last=origin;originNanos=nanos.getAsLong();}
    @Override public synchronized Instant instant(){
        Instant current=wall.instant();long elapsed=nanos.getAsLong()-originNanos;Instant projected=origin.plusNanos(Math.max(0,elapsed));
        if(fault || elapsed<0 || current.isBefore(last) || Duration.between(projected,current).abs().compareTo(Duration.ofSeconds(1))>0){fault=true;throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);}
        last=current;return current.isBefore(projected)?projected:current;
    }
    @Override public ZoneId getZone(){return ZoneOffset.UTC;}
    @Override public Clock withZone(ZoneId zone){return this;}
}
