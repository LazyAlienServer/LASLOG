package org.las.log.server;

import static org.assertj.core.api.Assertions.*;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class AccessExpirySchedulingTest {
    @Test void ownersCanOverrideSchedulingWithoutChangingBffFallbackOrEachOther(){
        var environment=new MockEnvironment().withProperty("laslog.access-expiry.entitlement.interval","PT0.1S").withProperty("laslog.access-expiry.entitlement.batch","1");
        assertThat(AccessExpiryScheduling.resolve(environment,"entitlement",Duration.ofMinutes(5),2)).isEqualTo(new AccessExpiryScheduling.Bounds(Duration.ofMillis(100),1));
        assertThat(AccessExpiryScheduling.resolve(environment,"visitor",Duration.ofMinutes(5),2)).isEqualTo(new AccessExpiryScheduling.Bounds(Duration.ofMinutes(5),2));
    }
    @Test void invalidOverridesFailInsteadOfSilentlyFallingBack(){
        for(String interval:new String[]{"PT0S","PT0.099S","PT6M"})assertThatThrownBy(()->AccessExpiryScheduling.resolve(new MockEnvironment().withProperty("laslog.access-expiry.visitor.interval",interval),"visitor",Duration.ofSeconds(1),2)).isInstanceOf(IllegalArgumentException.class);
        for(String batch:new String[]{"0","101"})assertThatThrownBy(()->AccessExpiryScheduling.resolve(new MockEnvironment().withProperty("laslog.access-expiry.entitlement.batch",batch),"entitlement",Duration.ofSeconds(1),2)).isInstanceOf(IllegalArgumentException.class);
    }
}
