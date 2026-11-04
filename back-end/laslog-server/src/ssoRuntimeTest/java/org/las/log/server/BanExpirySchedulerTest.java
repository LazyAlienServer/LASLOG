package org.las.log.server;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class BanExpirySchedulerTest {
    @Test void independentExpiryIsBoundedAndCannotOverlap()throws Exception{
        var lifecycle=mock(BanLifecycle.class);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);when(lifecycle.expireBatch(2)).thenAnswer(invocation->{entered.countDown();release.await(5,TimeUnit.SECONDS);return 2;});var scheduler=new BanExpiryScheduler(lifecycle,Duration.ofMinutes(5),2);try(var executor=Executors.newSingleThreadExecutor()){var first=executor.submit(scheduler::runBatch);assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();assertThat(scheduler.runBatch()).isZero();release.countDown();assertThat(first.get(5,TimeUnit.SECONDS)).isEqualTo(2);}verify(lifecycle,times(1)).expireBatch(2);scheduler.destroy();assertThatThrownBy(()->new BanExpiryScheduler(lifecycle,Duration.ZERO,2)).isInstanceOf(IllegalArgumentException.class);
    }
}
