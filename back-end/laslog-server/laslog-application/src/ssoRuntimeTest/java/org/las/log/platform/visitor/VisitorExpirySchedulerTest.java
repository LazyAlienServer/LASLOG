package org.las.log.platform.visitor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class VisitorExpirySchedulerTest {
    @Test void finiteExpiryTickDoesNotOverlapAndFailedTickCanRetryLater() throws Exception {
        var service=mock(VisitorAssignmentService.class);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        when(service.reconcileExpiredBatch(2)).thenAnswer(call->{entered.countDown();release.await(5,TimeUnit.SECONDS);return 2;});var scheduler=new VisitorExpiryScheduler(service,Duration.ofSeconds(10),2);
        try(var executor=Executors.newSingleThreadExecutor()){var first=executor.submit(scheduler::runBatch);assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();assertThat(scheduler.runBatch()).isZero();release.countDown();assertThat(first.get(5,TimeUnit.SECONDS)).isEqualTo(2);}
        when(service.reconcileExpiredBatch(2)).thenThrow(new IllegalStateException("fixture down")).thenReturn(0);
        try{assertThatThrownBy(scheduler::runBatch).isInstanceOf(IllegalStateException.class);assertThat(scheduler.runBatch()).isZero();}finally{scheduler.destroy();}
    }
}
