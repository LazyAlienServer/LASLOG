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
    @Test void wallAdjustmentsDoNotDisqualifyProofsButRestartDoes() {
        var time = new TimeAuthority(source, nanos::get);
        var proof = time.proof();
        for (long adjustment : new long[]{1003, 2254, -4600}) {
            wall.updateAndGet(value -> value.plusMillis(adjustment));
            assertThat(time.instant()).isEqualTo(wall.get());
            time.require(proof);
        }
        var restarted = new TimeAuthority(source, nanos::get);
        assertThatThrownBy(() -> restarted.require(proof)).isInstanceOf(ApiException.class);
    }

    @Test void absoluteDeadlineUsesWallClockNotAccumulatedElapsedTime() {
        var time = new TimeAuthority(source, nanos::get);
        Instant deadline = time.instant().plusSeconds(900);
        nanos.set(Duration.ofSeconds(901).toNanos());
        wall.set(deadline.minusNanos(1));
        time.before(deadline);
        wall.set(deadline);
        assertThatThrownBy(() -> time.before(deadline)).isInstanceOf(ApiException.class);
        wall.set(deadline.plusNanos(1));
        assertThatThrownBy(() -> time.before(deadline)).isInstanceOf(ApiException.class);
    }

    @Test void elapsedBudgetIgnoresWallClockAdjustments() {
        var time = new TimeAuthority(source, nanos::get);
        long start = time.nanoTime();
        wall.updateAndGet(value -> value.minusSeconds(30));
        nanos.set(Duration.ofSeconds(2).toNanos());
        assertThat(time.nanoTime() - start).isEqualTo(Duration.ofSeconds(2).toNanos());
    }
}
