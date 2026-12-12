package org.las.log.identity.bff;

import java.util.concurrent.atomic.AtomicBoolean;
import org.las.log.identity.session.sdk.CustodyRevocationWorker;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** One thread, fixed-delay finite batch, no overlapping ticks or retry storm. */
public final class SecurityWorkScheduler implements SmartLifecycle, DisposableBean {
    private final CustodyRevocationWorker worker;
    private final BffProperties policy;
    private final Runnable recover;
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private final AtomicBoolean tick = new AtomicBoolean();
    private volatile boolean running;
    public SecurityWorkScheduler(CustodyRevocationWorker worker, BffProperties policy) { this(worker, policy, () -> {}); }
    public SecurityWorkScheduler(CustodyRevocationWorker worker, BffProperties policy, Runnable recover) {
        this.worker = worker; this.policy = policy; this.recover = recover;
    }
    public int runBatch() {
        if (!tick.compareAndSet(false, true)) return 0;
        int completed = 0;
        try {
            recover.run();
            while (completed < policy.workerBatch() && worker.runOne()) completed++;
            return completed;
        } finally { tick.set(false); }
    }
    @Override public void start() {
        if (running) return;
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("laslog-security-work-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        scheduler.initialize();
        running = true;
        scheduler.scheduleWithFixedDelay(() -> {
            try { runBatch(); }
            catch (RuntimeException failure) { LoggerFactory.getLogger(SecurityWorkScheduler.class).warn("Security work tick unavailable"); }
        }, java.time.Instant.now().plus(policy.workerInterval()), policy.workerInterval());
    }
    @Override public void stop() { running = false; scheduler.shutdown(); }
    @Override public boolean isRunning() { return running; }
    @Override public void destroy() { stop(); }
}
