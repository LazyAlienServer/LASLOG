package org.las.log.gateway.activity;

import java.time.temporal.ChronoUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.las.log.platform.PlatformGate;
import org.las.log.time.TimeAuthority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/** The worker samples only the current UTC slot; downtime is represented by missing rows. */
final class ActivityMaintenance implements SmartLifecycle {
    private static final Logger LOG = LoggerFactory.getLogger(ActivityMaintenance.class);
    private final ActivityStore store;
    private final PlatformGate entry;
    private final TimeAuthority time;
    private final ActivitySettings settings;
    private volatile ScheduledExecutorService worker;
    private long lastWarningNanos;
    private boolean warned;

    ActivityMaintenance(
            ActivityStore store,
            PlatformGate entry,
            TimeAuthority time,
            ActivitySettings settings) {
        this.store = store;
        this.entry = entry;
        this.time = time;
        this.settings = settings;
    }

    @Override
    public synchronized void start() {
        if (worker != null) return;
        var lane =
                Executors.newSingleThreadScheduledExecutor(
                        task -> {
                            var thread = new Thread(task, "laslog-activity-maintenance");
                            thread.setDaemon(true);
                            return thread;
                        });
        worker = lane;
        lane.execute(() -> maintain(lane));
    }

    private void maintain(ScheduledExecutorService lane) {
        long delay = 5;
        try {
            boolean moreRetention =
                    store.transact(
                            () -> {
                                if (!entry.shareGate())
                                    throw new IllegalStateException(
                                            "Missing platform authority gate");
                                store.lockMaintenance();
                                return store.maintain(
                                        time.instant().truncatedTo(ChronoUnit.MICROS), settings);
                            });
            // Persist disabled periods and continue bounded retention without active sampling.
            if (settings == null && !moreRetention) delay = TimeUnit.DAYS.toSeconds(1);
        } catch (RuntimeException unavailable) {
            if (settings == null) delay = TimeUnit.MINUTES.toSeconds(1);
            long now = time.nanoTime();
            if (!warned || now - lastWarningNanos >= TimeUnit.MINUTES.toNanos(1)) {
                warned = true;
                lastWarningNanos = now;
                LOG.warn("Minecraft activity maintenance is unavailable");
            }
        }
        synchronized (this) {
            if (worker == lane) lane.schedule(() -> maintain(lane), delay, TimeUnit.SECONDS);
        }
    }

    @Override
    public synchronized void stop() {
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
    }

    @Override
    public boolean isRunning() {
        return worker != null;
    }
}
