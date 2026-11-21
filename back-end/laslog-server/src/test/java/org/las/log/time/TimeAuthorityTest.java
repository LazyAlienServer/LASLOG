package org.las.log.time;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiException;

class TimeAuthorityTest {
    final AtomicReference<Instant> wall = new AtomicReference<>(Instant.parse("2026-11-05T00:00:00Z"));
    final AtomicLong nanos = new AtomicLong();
    final Clock source = new Clock() {
        public Instant instant() { return wall.get(); }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
    };
    @Test void plus1003MillisInvalidatesEveryOldProofAndReadinessUntilAnActualRestart() {
        var time = new TimeAuthority(source, nanos::get);
        var proof = time.proof();
        wall.updateAndGet(value -> value.plusMillis(1003));
        assertThatThrownBy(time::instant).isInstanceOf(ApiException.class);
        assertThat(time.ready()).isFalse();
        assertThatThrownBy(() -> time.require(proof)).isInstanceOf(ApiException.class);
        wall.updateAndGet(value -> value.minusMillis(1003));
        assertThat(time.ready()).isFalse();
        var restarted = new TimeAuthority(source, nanos::get);
        assertThat(restarted.ready()).isTrue();
        assertThatThrownBy(() -> restarted.require(proof)).isInstanceOf(ApiException.class);
    }
    @Test void exactThresholdAndCoherentElapsedDoNotExtendAbsoluteDeadlines() {
        var time = new TimeAuthority(source, nanos::get);
        Instant deadline = time.instant().plusSeconds(900);
        wall.updateAndGet(value -> value.plusSeconds(1));
        assertThat(time.instant()).isEqualTo(wall.get());
        nanos.set(Duration.ofSeconds(900).toNanos());
        wall.set(Instant.parse("2026-11-05T00:15:00Z"));
        assertThat(time.instant()).isEqualTo(deadline);
    }
    @Test void backwardWallMonotonicAndCumulativeDriftLatchWithoutRebase() {
        var time = new TimeAuthority(source, nanos::get);
        wall.updateAndGet(value -> value.minusNanos(1));
        assertThat(time.ready()).isFalse();
        var backwardsMonotonic = new TimeAuthority(source, nanos::get);
        nanos.set(-1);
        assertThat(backwardsMonotonic.ready()).isFalse();
        nanos.set(0);
        var drift = new TimeAuthority(source, nanos::get);
        wall.updateAndGet(value -> value.plusMillis(600));
        assertThat(drift.ready()).isTrue();
        wall.updateAndGet(value -> value.plusMillis(600));
        assertThat(drift.ready()).isFalse();
    }
    @Test void faultedSafetyLanePreservesExistingWorkWithoutClaimingTrustedUtc() {
        var time = new TimeAuthority(source, nanos::get);
        Instant accepted = time.instant();
        wall.updateAndGet(value -> value.plusSeconds(3600));
        assertThat(time.ready()).isFalse();
        nanos.set(Duration.ofSeconds(2).toNanos());
        assertThat(time.safetyClock().instant()).isEqualTo(accepted.plusSeconds(2));
        assertThat(time.ready()).isFalse();
    }
}
