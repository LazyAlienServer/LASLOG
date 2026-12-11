package org.las.log.platform.retention;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class RetentionSchedulerTest {
    @Test void retentionTickIsBoundedAndCannotOverlap()throws Exception{var service=mock(SharedRetentionService.class);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);when(service.runBatch(10)).thenAnswer(call->{entered.countDown();release.await(5,TimeUnit.SECONDS);return 2;});var scheduler=new RetentionScheduler(service,Duration.ofSeconds(10),10,mock(org.las.log.poll.PollMaintenance.class),mock(org.las.log.platform.entry.PlatformEntryService.class));try(var threads=Executors.newSingleThreadExecutor()){var first=threads.submit(scheduler::runBatch);assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();assertThat(scheduler.runBatch()).isZero();release.countDown();assertThat(first.get(5,TimeUnit.SECONDS)).isEqualTo(2);verify(service,times(1)).runBatch(10);}finally{scheduler.destroy();}}
    @Test void failedCleanupReleasesTickWithoutImmediateLoopOrBusinessRollback(){var service=mock(SharedRetentionService.class);when(service.runBatch(10)).thenThrow(new IllegalStateException("fixture dependency")).thenReturn(1);var scheduler=new RetentionScheduler(service,Duration.ofSeconds(10),10,mock(org.las.log.poll.PollMaintenance.class),mock(org.las.log.platform.entry.PlatformEntryService.class));try{assertThatThrownBy(scheduler::runBatch).isInstanceOf(IllegalStateException.class);assertThat(scheduler.runBatch()).isOne();verify(service,times(2)).runBatch(10);}finally{scheduler.destroy();}}
}
