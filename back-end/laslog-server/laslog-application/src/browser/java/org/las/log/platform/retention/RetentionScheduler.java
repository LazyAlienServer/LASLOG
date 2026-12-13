package org.las.log.platform.retention;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

public final class RetentionScheduler implements SmartLifecycle, DisposableBean {
    private final SharedRetentionService service;
    private final Duration interval;
    private final int batch;
    private final AtomicBoolean tick = new AtomicBoolean();
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private volatile boolean running;
    private final org.las.log.poll.PollMaintenance polls;
    private final org.las.log.platform.entry.PlatformEntryService entry;

    public RetentionScheduler(
            SharedRetentionService service,
            Duration interval,
            int batch,
            org.las.log.poll.PollMaintenance polls,
            org.las.log.platform.entry.PlatformEntryService entry) {
        this.service = service;
        this.interval = interval;
        this.batch = batch;
        this.polls = polls;
        this.entry = entry;
    }

    public int runBatch() {
        if (!tick.compareAndSet(false, true)) return 0;
        try {
            polls.reconcileOverdue(batch);
            int removed = service.runBatch(batch);
            entry.closeExpiredBundles();
            return removed;
        } finally {
            tick.set(false);
        }
    }

    @Override
    public void start() {
        if (running) return;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("laslog-shared-retention-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        running = true;
        scheduler.scheduleWithFixedDelay(
                () -> {
                    try {
                        runBatch();
                    } catch (RuntimeException unavailable) {
                        org.slf4j.LoggerFactory.getLogger(RetentionScheduler.class)
                                .warn("Shared retention tick unavailable; dependencies preserved");
                    }
                },
                java.time.Instant.now().plus(interval),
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
