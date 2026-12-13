package org.las.log.server;

import java.time.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

public final class WhitelistEntitlementExpiryScheduler implements SmartLifecycle, DisposableBean {
    private final WhitelistEntitlementLifecycle lifecycle;
    private final Duration interval;
    private final int batch;
    private final AtomicBoolean tick = new AtomicBoolean();
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private volatile boolean running;

    public WhitelistEntitlementExpiryScheduler(
            WhitelistEntitlementLifecycle lifecycle, Duration interval, int batch) {
        if (interval == null
                || interval.isNegative()
                || interval.isZero()
                || batch < 1
                || batch > 100)
            throw new IllegalArgumentException("Invalid entitlement expiry policy");
        this.lifecycle = lifecycle;
        this.interval = interval;
        this.batch = batch;
    }

    public int runBatch() {
        if (!tick.compareAndSet(false, true)) return 0;
        try {
            return lifecycle.expireBatch(batch);
        } finally {
            tick.set(false);
        }
    }

    @Override
    public void start() {
        if (running) return;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("laslog-entitlement-expiry-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        running = true;
        scheduler.scheduleWithFixedDelay(
                () -> {
                    try {
                        runBatch();
                    } catch (RuntimeException unavailable) {
                        org.slf4j.LoggerFactory.getLogger(getClass())
                                .warn("Whitelist entitlement expiry unavailable");
                    }
                },
                Instant.now().plus(interval),
                interval);
    }

    @Override
    public void stop() {
        running = false;
        scheduler.shutdown();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public void destroy() {
        stop();
    }
}
