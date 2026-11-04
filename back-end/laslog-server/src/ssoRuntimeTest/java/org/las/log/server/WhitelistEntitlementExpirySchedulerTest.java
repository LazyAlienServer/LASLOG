package org.las.log.server;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class WhitelistEntitlementExpirySchedulerTest {
    @Test void boundedBatchDoesNotOverlapAndFailureReleasesTick()throws Exception{
        var lifecycle=mock(WhitelistEntitlementLifecycle.class);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);when(lifecycle.expireBatch(2)).thenAnswer(invocation->{entered.countDown();release.await(5,TimeUnit.SECONDS);return 2;});
        var scheduler=new WhitelistEntitlementExpiryScheduler(lifecycle,Duration.ofMinutes(5),2);try(var executor=Executors.newSingleThreadExecutor()){var first=executor.submit(scheduler::runBatch);assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();assertThat(scheduler.runBatch()).isZero();release.countDown();assertThat(first.get(5,TimeUnit.SECONDS)).isEqualTo(2);}
        when(lifecycle.expireBatch(2)).thenThrow(new IllegalStateException("fixture failure")).thenReturn(1);assertThatThrownBy(scheduler::runBatch).isInstanceOf(IllegalStateException.class);assertThat(scheduler.runBatch()).isOne();verify(lifecycle,times(3)).expireBatch(2);scheduler.destroy();
    }
}
