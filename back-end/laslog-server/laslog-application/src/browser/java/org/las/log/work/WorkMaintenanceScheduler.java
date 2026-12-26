package org.las.log.work;

import java.time.*;
import java.util.function.IntConsumer;
import org.las.log.storage.ContentFileMaintenance;
import org.las.log.storage.ContentStorageOperations;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

public final class WorkMaintenanceScheduler implements SmartLifecycle, DisposableBean {
    private static final Logger LOG = LoggerFactory.getLogger(WorkMaintenanceScheduler.class);

    private final WorkAttributionService attributions;
    private final ContentFileMaintenance files;
    private final ContentStorageOperations operations;
    private final Duration worker;
    private final WorkProperties properties;
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private volatile boolean running;
    private final IntConsumer expireAnnouncements;
    private final IntConsumer reconcilePollDeadlines;
    private final org.las.log.project.ProjectMediaService projectMedia;

    public WorkMaintenanceScheduler(
            WorkAttributionService attributions,
            ContentFileMaintenance files,
            ContentStorageOperations operations,
            Duration worker,
            WorkProperties properties,
            IntConsumer expireAnnouncements,
            IntConsumer reconcilePollDeadlines,
            org.las.log.project.ProjectMediaService projectMedia) {
        this.attributions = attributions;
        this.files = files;
        this.operations = operations;
        this.worker = worker;
        this.properties = properties;
        this.expireAnnouncements = expireAnnouncements;
        this.reconcilePollDeadlines = reconcilePollDeadlines;
        this.projectMedia = projectMedia;
    }

    public void start() {
        if (running) return;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("laslog-work-maintenance-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.initialize();
        running = true;
        scheduler.scheduleWithFixedDelay(
                this::reconcileOverdue, Instant.now().plus(worker), worker);
        scheduler.scheduleWithFixedDelay(
                () -> {
                    run(
                            "project media expiration",
                            () ->
                                    projectMedia.expireBatch(
                                            Math.min(100, properties.cleanup().batch())));
                    run("physical file cleanup", files::cleanup);
                },
                Instant.now().plus(properties.cleanup().interval()),
                properties.cleanup().interval());
        scheduler.scheduleWithFixedDelay(
                () -> run("storage sampling", operations::sample),
                Instant.now().plus(worker),
                properties.cleanup().interval());
    }

    void reconcileOverdue() {
        int batch = Math.min(100, properties.cleanup().batch());
        run("poll reconciliation", () -> reconcilePollDeadlines.accept(batch));
        run("attribution expiration", () -> attributions.expireDueBatch(batch));
        run("announcement expiration", () -> expireAnnouncements.accept(batch));
    }

    private static void run(String lane, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException failure) {
            // Database exceptions can include private content; record the failing lane and type.
            LOG.warn("Work maintenance failed: {} ({})", lane, failure.getClass().getSimpleName());
        }
    }

    public void stop() {
        running = false;
        scheduler.shutdown();
    }

    public boolean isRunning() {
        return running;
    }

    public void destroy() {
        stop();
    }
}
