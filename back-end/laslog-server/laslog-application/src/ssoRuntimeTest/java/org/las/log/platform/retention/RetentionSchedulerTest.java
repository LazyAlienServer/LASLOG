package org.las.log.platform.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.las.log.platform.entry.PlatformEntryService;

class RetentionSchedulerTest {
    @Test
    void retentionTickIsBoundedAndCannotOverlap() throws Exception {
        var service = mock(SharedRetentionService.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(service.runBatch(10))
                .thenAnswer(
                        call -> {
                            entered.countDown();
                            release.await(5, TimeUnit.SECONDS);
                            return 2;
                        });
        var scheduler =
                new RetentionScheduler(
                        service,
                        Duration.ofSeconds(10),
                        10,
                        batch -> {},
                        mock(PlatformEntryService.class));
        try (var threads = Executors.newSingleThreadExecutor()) {
            var first = threads.submit(scheduler::runBatch);
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(scheduler.runBatch()).isZero();
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(2);
            verify(service, times(1)).runBatch(10);
        } finally {
            release.countDown();
            scheduler.destroy();
        }
    }

    @Test
    void failedCleanupReleasesTickWithoutImmediateLoopOrBusinessRollback() {
        var service = mock(SharedRetentionService.class);
        when(service.runBatch(10))
                .thenThrow(new IllegalStateException("fixture dependency"))
                .thenReturn(1);
        var scheduler =
                new RetentionScheduler(
                        service,
                        Duration.ofSeconds(10),
                        10,
                        batch -> {},
                        mock(PlatformEntryService.class));
        try {
            assertThatThrownBy(scheduler::runBatch).isInstanceOf(IllegalStateException.class);
            assertThat(scheduler.runBatch()).isOne();
            verify(service, times(2)).runBatch(10);
        } finally {
            scheduler.destroy();
        }
    }

    @Test
    void unavailablePollCatchUpPreventsTheRetentionTickAndReleasesItForTheNextRun() {
        var service = mock(SharedRetentionService.class);
        var entry = mock(PlatformEntryService.class);
        var available = new AtomicBoolean();
        when(service.runBatch(10)).thenReturn(2);
        var scheduler =
                new RetentionScheduler(
                        service,
                        Duration.ofSeconds(10),
                        10,
                        batch -> {
                            if (!available.get()) throw new IllegalStateException("poll catch-up");
                        },
                        entry);
        try {
            assertThatThrownBy(scheduler::runBatch).hasMessage("poll catch-up");
            verify(service, never()).runBatch(10);
            verify(entry, never()).closeExpiredBundles();
            available.set(true);
            assertThat(scheduler.runBatch()).isEqualTo(2);
        } finally {
            scheduler.destroy();
        }
    }
}
