package org.las.log.platform.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class NotificationSchedulerTest {
    @Test
    void notificationTickIsFiniteAndDoesNotOverlapAnotherTick() throws Exception {
        var service = mock(PlatformNotificationService.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(service.deliverBatch(10))
                .thenAnswer(
                        call -> {
                            entered.countDown();
                            release.await(5, TimeUnit.SECONDS);
                            return 10;
                        });
        var scheduler =
                new NotificationWorkScheduler(
                        "notifications", service::deliverBatch, Duration.ofSeconds(10), 10);
        try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var first = executor.submit(scheduler::runBatch);
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(scheduler.runBatch()).isZero();
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(10);
        } finally {
            scheduler.destroy();
        }
        verify(service, times(1)).deliverBatch(10);
    }

    @Test
    void failedDeliveryReleasesTickForLaterRetryWithoutImmediateLoop() {
        var service = mock(PlatformNotificationService.class);
        when(service.deliverBatch(10))
                .thenThrow(new IllegalStateException("fixture database down"))
                .thenReturn(2);
        var scheduler =
                new NotificationWorkScheduler(
                        "notifications", service::deliverBatch, Duration.ofSeconds(10), 10);
        try {
            assertThatThrownBy(scheduler::runBatch).isInstanceOf(IllegalStateException.class);
            assertThat(scheduler.runBatch()).isEqualTo(2);
            verify(service, times(2)).deliverBatch(10);
        } finally {
            scheduler.destroy();
        }
    }
}
