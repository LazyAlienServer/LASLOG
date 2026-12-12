package org.las.log.server;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class WhitelistReminderSchedulerTest {
    @Test void boundedReminderTickCannotOverlapAndDoesNotLoopImmediately()throws Exception{
        var service=mock(WhitelistReminderService.class);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        when(service.deliverBatch(10)).thenAnswer(call->{entered.countDown();release.await(5,TimeUnit.SECONDS);return 2;});
        var scheduler=new WhitelistReminderScheduler(service,Duration.ofSeconds(10),10);
        try(var executor=Executors.newSingleThreadExecutor()){var first=executor.submit(scheduler::runBatch);assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();assertThat(scheduler.runBatch()).isZero();release.countDown();assertThat(first.get(5,TimeUnit.SECONDS)).isEqualTo(2);verify(service,times(1)).deliverBatch(10);}finally{scheduler.destroy();}
    }
    @Test void failedReminderTickReleasesGateForNextScheduledAttempt(){
        var service=mock(WhitelistReminderService.class);when(service.deliverBatch(10)).thenThrow(new IllegalStateException("fixture database down")).thenReturn(1);var scheduler=new WhitelistReminderScheduler(service,Duration.ofSeconds(10),10);
        try{assertThatThrownBy(scheduler::runBatch).isInstanceOf(IllegalStateException.class);assertThat(scheduler.runBatch()).isOne();verify(service,times(2)).deliverBatch(10);}finally{scheduler.destroy();}
    }
}
