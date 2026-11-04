package org.las.log.gateway.login;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.las.log.api.*;

class GatewayLoginClockTest {
    @Test void coherentTimeAdvancesButARewindLatchesRefusalEvenAfterWallClockIsRestored() {
        var wall=new AtomicReference<>(Instant.parse("2026-10-27T00:00:00Z"));var nanos=new AtomicLong();var clock=new GatewayLoginClock(source(wall),nanos::get);
        wall.set(wall.get().plusSeconds(1));nanos.set(1_000_000_000L);assertThat(clock.instant()).isEqualTo(wall.get());
        wall.set(wall.get().minusMillis(1));assertUnavailable(clock);wall.set(wall.get().plusMillis(1));assertUnavailable(clock);
    }
    @Test void largeWallDriftOrBackwardsMonotonicTimeNeverProduceAFreshInstant() {
        var wall=new AtomicReference<>(Instant.parse("2026-10-27T00:00:00Z"));var nanos=new AtomicLong();var drift=new GatewayLoginClock(source(wall),nanos::get);
        wall.set(wall.get().plusSeconds(2));assertUnavailable(drift);
        var monotonic=new GatewayLoginClock(source(wall),nanos::get);nanos.set(-1);assertUnavailable(monotonic);
    }
    private static Clock source(AtomicReference<Instant> wall){return new Clock(){public Instant instant(){return wall.get();}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}};}
    private static void assertUnavailable(Clock clock){assertThatThrownBy(clock::instant).isInstanceOf(ApiException.class).satisfies(failure->assertThat(((ApiException)failure).code()).isEqualTo(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE));}
}
