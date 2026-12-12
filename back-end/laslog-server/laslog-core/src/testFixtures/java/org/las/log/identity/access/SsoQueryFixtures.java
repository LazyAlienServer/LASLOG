package org.las.log.identity.access;

import java.time.Duration;

final class SsoQueryFixtures {
    private SsoQueryFixtures() {}

    static SsoReconciliationProperties policy() {
        return new SsoReconciliationProperties(
                true,
                Duration.ofSeconds(15),
                Duration.ofHours(20),
                Duration.ofSeconds(1),
                12,
                1,
                8,
                1,
                3,
                16,
                Duration.ofSeconds(1),
                Duration.ofSeconds(4),
                Duration.ofSeconds(10),
                Duration.ofSeconds(1),
                Duration.ofSeconds(30),
                100,
                1000);
    }
}
