package org.las.log.platform.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntUnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** One bounded, non-overlapping DB worker, independent of other workers and revocation. */
public final class NotificationWorkScheduler implements SmartLifecycle, DisposableBean {
    private static final Logger LOG = LoggerFactory.getLogger(NotificationWorkScheduler.class);

    private final String lane;
    private final IntUnaryOperator work;
    private final Duration interval;
    private final int batch;
    private final AtomicBoolean tick = new AtomicBoolean();
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private volatile boolean running;

    NotificationWorkScheduler(String lane, IntUnaryOperator work, Duration interval, int batch) {
        this.lane = lane;
        this.work = work;
        this.interval = interval;
        this.batch = batch;
    }

    public int runBatch() {
        if (!tick.compareAndSet(false, true)) return 0;
        try {
            return work.applyAsInt(batch);
        } finally {
            tick.set(false);
        }
    }

    @Override
    public void start() {
        if (running) return;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("laslog-" + lane + "-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.setErrorHandler(
                failure ->
                        LOG.warn("{} tick failed ({})", lane, failure.getClass().getSimpleName()));
        scheduler.initialize();
        scheduler.scheduleWithFixedDelay(this::runBatch, Instant.now().plus(interval), interval);
        running = true;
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
