package org.las.log.server;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class ServerDeletionSchedulerTest {
    @Test void irreversibleWorkHasOneFiniteNonoverlappingTick()throws Exception{
        var executor=mock(ServerDeletionExecutor.class);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);when(executor.runBatch(1)).thenAnswer(call->{entered.countDown();release.await(5,TimeUnit.SECONDS);return 1;});var scheduler=new ServerDeletionScheduler(executor,Duration.ofSeconds(10),1);
        try(var threads=Executors.newSingleThreadExecutor()){var first=threads.submit(scheduler::runBatch);assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();assertThat(scheduler.runBatch()).isZero();release.countDown();assertThat(first.get(5,TimeUnit.SECONDS)).isOne();verify(executor,times(1)).runBatch(1);}finally{scheduler.destroy();}
    }
    @Test void failedLedgerAttemptReleasesTickWithoutImmediateRetryLoop(){var executor=mock(ServerDeletionExecutor.class);when(executor.runBatch(1)).thenThrow(new IllegalStateException("ledger unavailable")).thenReturn(1);var scheduler=new ServerDeletionScheduler(executor,Duration.ofSeconds(10),1);try{assertThatThrownBy(scheduler::runBatch).isInstanceOf(IllegalStateException.class);assertThat(scheduler.runBatch()).isOne();verify(executor,times(2)).runBatch(1);}finally{scheduler.destroy();}}
    @Test void onboardingCannotDisableIndependentSuppressionToBypassStartupReplay(){var environment=new org.springframework.mock.env.MockEnvironment().withProperty("laslog.onboarding.enabled","true").withProperty("laslog.server-deletion.enabled","false");assertThatThrownBy(()->new ServerDeletionRuntimeConfiguration.LedgerConnection(environment)).isInstanceOf(IllegalStateException.class).hasMessageContaining("cannot bypass recovery");}
}
