package org.las.log.work;

import java.time.*;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

public final class WorkMaintenanceScheduler implements SmartLifecycle, DisposableBean {
    private final WorkAttributionService attributions;
    private final ContentFileMaintenance files;
    private final ContentStorageOperations operations;
    private final Duration worker;
    private final WorkProperties properties;
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private volatile boolean running;
    private final org.las.log.announcement.AnnouncementMaintenance announcements;
    private final org.las.log.poll.PollMaintenance polls;
    private final org.las.log.project.ProjectMediaService projectMedia;

    public WorkMaintenanceScheduler(
            WorkAttributionService attributions,
            ContentFileMaintenance files,
            ContentStorageOperations operations,
            Duration worker,
            WorkProperties properties,
            org.las.log.announcement.AnnouncementMaintenance announcements,
            org.las.log.poll.PollMaintenance polls,
            org.las.log.project.ProjectMediaService projectMedia) {
        this.attributions = attributions;
        this.files = files;
        this.operations = operations;
        this.worker = worker;
        this.properties = properties;
        this.announcements = announcements;
        this.polls = polls;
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
                () ->
                        run(
                                () -> {
                                    polls.reconcileOverdue(
                                            Math.min(100, properties.cleanup().batch()));
                                    attributions.expireDueBatch(
                                            Math.min(100, properties.cleanup().batch()));
                                    announcements.expire(
                                            Math.min(100, properties.cleanup().batch()));
                                }),
                Instant.now().plus(worker),
                worker);
        scheduler.scheduleWithFixedDelay(
                () -> {
                    run(
                            () ->
                                    projectMedia.expireBatch(
                                            Math.min(100, properties.cleanup().batch())));
                    run(files::cleanup);
                },
                Instant.now().plus(properties.cleanup().interval()),
                properties.cleanup().interval());
        scheduler.scheduleWithFixedDelay(
                () -> run(operations::sample),
                Instant.now().plus(worker),
                properties.cleanup().interval());
    }

    private static void run(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger(WorkMaintenanceScheduler.class)
                    .warn("Work maintenance pending; required state unavailable");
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
