package org.las.log.platform.profile;

import java.sql.SQLException;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.PeriodicTrigger;

final class AvatarBackfillScheduler implements SmartLifecycle, DisposableBean {
    private static final Logger LOG = LoggerFactory.getLogger(AvatarBackfillScheduler.class);
    private final AvatarBackfill backfill;
    private final AvatarBudget budget;
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private volatile boolean running;

    AvatarBackfillScheduler(AvatarBackfill backfill, AvatarBudget budget) {
        this.backfill = backfill;
        this.budget = budget;
    }

    // SmartLifecycle starts after suppressionStartup has replayed the independent ledger.
    @Override
    public void start() {
        if (running) return;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("laslog-avatar-backfill-");
        scheduler.initialize();
        running = true;
        var interval = new PeriodicTrigger(Duration.ofSeconds(5));
        scheduler.schedule(
                this::runBatch,
                context -> budget.isOpen() ? null : interval.nextExecution(context));
    }

    private void runBatch() {
        try {
            backfill.runBatch();
            if (budget.isOpen()) LOG.info("Avatar reads ready");
        } catch (RuntimeException unavailable) {
            // Driver messages can contain SQL parameters or private row data.
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(unavailable);
            if (cause instanceof SQLException sql) {
                LOG.warn(
                        "Avatar maintenance failed (SQLSTATE {}); reads remain closed, retrying",
                        sql.getSQLState());
            } else {
                LOG.warn(
                        "Avatar maintenance failed ({}); reads remain closed, retrying",
                        cause.getClass().getSimpleName());
            }
        }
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
