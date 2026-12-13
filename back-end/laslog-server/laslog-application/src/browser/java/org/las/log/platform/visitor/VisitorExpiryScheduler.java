package org.las.log.platform.visitor;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

public final class VisitorExpiryScheduler implements SmartLifecycle, DisposableBean {
    private final VisitorAssignmentService service;
    private final Duration interval;
    private final int batch;
    private final AtomicBoolean tick = new AtomicBoolean();
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private volatile boolean running;

    public VisitorExpiryScheduler(VisitorAssignmentService service, Duration interval, int batch) {
        if (interval == null || interval.toMillis() < 1 || batch < 1 || batch > 100)
            throw new IllegalArgumentException("Invalid visitor expiry policy");
        this.service = service;
        this.interval = interval;
        this.batch = batch;
    }

    public int runBatch() {
        if (!tick.compareAndSet(false, true)) return 0;
        try {
            return service.reconcileExpiredBatch(batch);
        } finally {
            tick.set(false);
        }
    }

    @Override
    public void start() {
        if (running) return;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("laslog-visitor-expiry-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        running = true;
        scheduler.scheduleWithFixedDelay(
                () -> {
                    try {
                        runBatch();
                    } catch (RuntimeException unavailable) {
                        org.slf4j.LoggerFactory.getLogger(VisitorExpiryScheduler.class)
                                .warn("Visitor expiry reconciliation unavailable");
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
