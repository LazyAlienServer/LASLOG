package org.las.log.identity.bff;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Duration;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.las.log.identity.access.*;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SsoReconciliationSchedulerTest {
    @Test void disabledReconciliationRegistersNoWorkerOrStatusRoute(){new ApplicationContextRunner().withUserConfiguration(SsoReconciliationConfiguration.class)
        .run(context->assertThat(context).hasNotFailed().doesNotHaveBean(SsoReconciliationService.class).doesNotHaveBean(SsoReconciliationStatusController.class));}
    @Test void blockedActivePoolDoesNotStarveReservedInactiveLaneAndSourceTicksDoNotOverlap() throws Exception {
        var service=mock(SsoReconciliationService.class);var activeEntered=new CountDownLatch(1);var activeRelease=new CountDownLatch(1);var inactiveEntered=new CountDownLatch(1);
        when(service.runOne(true)).thenAnswer(call->{activeEntered.countDown();activeRelease.await(5,TimeUnit.SECONDS);return true;});when(service.runOne(false)).thenAnswer(call->{inactiveEntered.countDown();return true;});
        var policy=new SsoReconciliationProperties(true,Duration.ofSeconds(15),Duration.ofHours(20),Duration.ofSeconds(1),12,1,8,1,3,16,Duration.ofSeconds(1),Duration.ofSeconds(4),Duration.ofSeconds(10),Duration.ofSeconds(1),Duration.ofSeconds(30),100,1000);
        var scheduler=new SsoReconciliationScheduler(service,policy);scheduler.start();try{scheduler.runTick();assertThat(activeEntered.await(5,TimeUnit.SECONDS)).isTrue();assertThat(inactiveEntered.await(5,TimeUnit.SECONDS)).isTrue();}
        finally{activeRelease.countDown();scheduler.destroy();}verify(service,atLeastOnce()).runOne(false);
        var discovery=mock(SsoReconciliationService.class);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        doAnswer(call->{entered.countDown();release.await(5,TimeUnit.SECONDS);return null;}).when(discovery).discover();var isolated=new SsoReconciliationScheduler(discovery,policy);
        try(var executor=Executors.newSingleThreadExecutor()){var first=executor.submit(isolated::runTick);try{assertThat(entered.await(5,TimeUnit.SECONDS)).isTrue();isolated.runTick();verify(discovery,times(1)).discover();}finally{release.countDown();}first.get(5,TimeUnit.SECONDS);}finally{isolated.destroy();}
    }
}
