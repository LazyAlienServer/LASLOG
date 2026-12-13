package org.las.log.work;

import java.util.function.Supplier;
import org.springframework.boot.health.contributor.*;

public final class WorkStorageHealthIndicator implements HealthIndicator {
    private final boolean enabled;
    private final Supplier<ContentFileStore> store;

    public WorkStorageHealthIndicator(boolean enabled, Supplier<ContentFileStore> store) {
        this.enabled = enabled;
        this.store = store;
    }

    @Override
    public Health health() {
        if (!enabled) return Health.up().withDetail("state", "INACTIVE").build();
        var current = store.get();
        return current != null && current.ready()
                ? Health.up().build()
                : Health.down()
                        .withDetail("state", current == null ? "UNAVAILABLE" : current.failure())
                        .build();
    }
}
