package org.las.log.server;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** Independent finite local reminder work; never occupies the security/revocation worker. */
public final class WhitelistReminderScheduler implements SmartLifecycle, DisposableBean {
    private final WhitelistReminderService service;
    private final Duration interval;
    private final int batch;
    private final AtomicBoolean tick = new AtomicBoolean();
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private volatile boolean running;

    public WhitelistReminderScheduler(
            WhitelistReminderService service, Duration interval, int batch) {
        this.service = service;
        this.interval = interval;
        this.batch = batch;
    }

    public int runBatch() {
        if (!tick.compareAndSet(false, true)) return 0;
        try {
            return service.deliverBatch(batch);
        } finally {
            tick.set(false);
        }
    }

    @Override
    public void start() {
        if (running) return;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("laslog-whitelist-reminders-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        running = true;
        scheduler.scheduleWithFixedDelay(
                () -> {
                    try {
                        runBatch();
                    } catch (RuntimeException unavailable) {
                        org.slf4j.LoggerFactory.getLogger(WhitelistReminderScheduler.class)
                                .warn("Whitelist reminder tick unavailable");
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
