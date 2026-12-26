package org.las.log.platform.notification;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.las.log.identity.bff.BffProperties;
import org.las.log.project.ProjectTaskDeadlineReminders;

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

    @Test
    void blockedAndFailingReminderTickDoesNotDelayOutboxOrPreventLaterReminderWork()
            throws Exception {
        var inbox = mock(PlatformNotificationService.class);
        var reminders = mock(ProjectTaskDeadlineReminders.class);
        var policy = mock(BffProperties.class);
        when(policy.workerInterval()).thenReturn(Duration.ofSeconds(10));
        when(policy.workerBatch()).thenReturn(10);
        var config = new NotificationRuntimeConfiguration(null);
        var delivery = config.notificationWorkScheduler(inbox, policy);
        var maintenance = config.projectTaskReminderScheduler(reminders, policy);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var failure = new IllegalStateException("Reminder transaction rejected");
        when(reminders.runBatch(10))
                .thenAnswer(
                        call -> {
                            entered.countDown();
                            assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
                            throw failure;
                        })
                .thenReturn(1);
        when(inbox.deliverBatch(10)).thenReturn(2, 3);
        try (var executor = Executors.newFixedThreadPool(2)) {
            try {
                var blocked = executor.submit(maintenance::runBatch);
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(executor.submit(delivery::runBatch).get(5, TimeUnit.SECONDS))
                        .isEqualTo(2);
                release.countDown();
                assertThatThrownBy(() -> blocked.get(5, TimeUnit.SECONDS)).hasCause(failure);
                assertThat(delivery.runBatch()).isEqualTo(3);
                assertThat(maintenance.runBatch()).isOne();
            } finally {
                release.countDown();
            }
        } finally {
            maintenance.destroy();
            delivery.destroy();
        }
    }
}
