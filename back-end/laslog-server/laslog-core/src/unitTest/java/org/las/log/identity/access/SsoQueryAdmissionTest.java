package org.las.log.identity.access;

import static org.assertj.core.api.Assertions.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class SsoQueryAdmissionTest {
    static SsoReconciliationProperties policy(){return new SsoReconciliationProperties(true,Duration.ofSeconds(15),Duration.ofHours(20),Duration.ofSeconds(1),12,1,8,1,3,16,Duration.ofSeconds(1),Duration.ofSeconds(4),Duration.ofSeconds(10),Duration.ofSeconds(1),Duration.ofSeconds(30),100,1000);}
    @Test void confirmedCapacityBudgetFitsReachableSixtySecondsAndTwentyFourHours(){var policy=policy();policy.verify(Duration.ofSeconds(2));
        assertThat(policy.budget(policy.activeInterval(),100,12,8,Duration.ofSeconds(2))).isEqualTo(Duration.ofSeconds(60));
        assertThat(policy.budget(policy.inactiveInterval(),1000,1,1,Duration.ofSeconds(2))).isLessThan(Duration.ofHours(24));
        assertThatThrownBy(()->policy.verify(Duration.ofSeconds(10))).isInstanceOf(IllegalArgumentException.class);}
    @Test void activeSaturationCannotConsumeInactiveOrForegroundReservedRate(){var nanos=new AtomicLong();var admission=new SsoQueryAdmission(policy(),nanos::get);
        for(int i=0;i<8;i++)try(var permit=admission.acquire(SsoQueryAdmission.Lane.ACTIVE)){}
        assertThatThrownBy(()->admission.acquire(SsoQueryAdmission.Lane.ACTIVE)).isInstanceOfSatisfying(SsoStateUnavailableException.class,error->assertThat(error.kind()).isEqualTo(SsoStateUnavailableException.Kind.QUERY_BUDGET));
        try(var inactive=admission.acquire(SsoQueryAdmission.Lane.INACTIVE);var foreground=admission.acquire(SsoQueryAdmission.Lane.FOREGROUND)){}
        nanos.set(999_999_999L);assertThatThrownBy(()->admission.acquire(SsoQueryAdmission.Lane.ACTIVE)).isInstanceOf(SsoStateUnavailableException.class);
        nanos.incrementAndGet();try(var next=admission.acquire(SsoQueryAdmission.Lane.ACTIVE)){}
    }
    @Test void laneConcurrencyAndPermitCloseAreBoundedAndIdempotent(){var nanos=new AtomicLong();var admission=new SsoQueryAdmission(policy(),nanos::get);
        var first=admission.acquire(SsoQueryAdmission.Lane.INACTIVE);nanos.addAndGet(1_000_000_000L);
        assertThatThrownBy(()->admission.acquire(SsoQueryAdmission.Lane.INACTIVE)).isInstanceOf(SsoStateUnavailableException.class);
        first.close();first.close();try(var next=admission.acquire(SsoQueryAdmission.Lane.INACTIVE)){}
    }
    @Test void upstreamCooldownBlocksEveryLaneAndNegativeClockCannotReopenBudget(){var nanos=new AtomicLong();var admission=new SsoQueryAdmission(policy(),nanos::get);admission.rateLimited(Duration.ofSeconds(5));
        for(var lane:SsoQueryAdmission.Lane.values())assertThatThrownBy(()->admission.acquire(lane)).isInstanceOfSatisfying(SsoStateUnavailableException.class,failure->assertThat(failure.kind()).isEqualTo(SsoStateUnavailableException.Kind.RATE_LIMITED));
        nanos.set(5_000_000_000L);try(var permit=admission.acquire(SsoQueryAdmission.Lane.ACTIVE)){}
        nanos.set(4_000_000_000L);assertThatThrownBy(()->admission.acquire(SsoQueryAdmission.Lane.ACTIVE)).isInstanceOf(SsoStateUnavailableException.class);
        nanos.set(8_000_000_000L);assertThatThrownBy(()->admission.acquire(SsoQueryAdmission.Lane.ACTIVE)).isInstanceOf(SsoStateUnavailableException.class);
    }
    @Test void missingOrUnsupportedDeploymentCapacityCannotSilentlyUseDefaults(){assertThatThrownBy(()->new SsoReconciliationProperties(true,null,null,null,0,0,0,0,0,0,null,null,null,null,null,100,1000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new SsoReconciliationProperties(true,Duration.ofSeconds(15),Duration.ofHours(20),Duration.ofSeconds(1),12,1,8,1,3,16,Duration.ofSeconds(1),Duration.ofSeconds(4),Duration.ofSeconds(10),Duration.ofSeconds(1),Duration.ofSeconds(30),500,5000)).isInstanceOf(IllegalArgumentException.class);}
}
