package org.las.log.identity.bff;

import java.time.Instant;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.las.log.identity.access.SsoReconciliationProperties;
import org.las.log.identity.access.SsoReconciliationService;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * Dedicated source dispatcher + reserved query lanes. Synchronous handoff means no executor
 * backlog.
 */
public final class SsoReconciliationScheduler implements SmartLifecycle, DisposableBean {
    private final SsoReconciliationService service;
    private final SsoReconciliationProperties policy;
    private final ThreadPoolTaskScheduler dispatcher = new ThreadPoolTaskScheduler();
    private final AtomicBoolean tick = new AtomicBoolean();
    private ThreadPoolExecutor active, inactive;
    private volatile boolean running;

    public SsoReconciliationScheduler(
            SsoReconciliationService service, SsoReconciliationProperties policy) {
        this.service = service;
        this.policy = policy;
    }

    public void runTick() {
        if (!tick.compareAndSet(false, true)) return;
        try {
            service.discover();
            if (running) {
                dispatch(active, true, policy.activeWorkers());
                dispatch(inactive, false, policy.inactiveWorkers());
            }
        } finally {
            tick.set(false);
        }
    }

    private void dispatch(ThreadPoolExecutor pool, boolean lane, int slots) {
        for (int i = 0; i < slots; i++) {
            try {
                pool.execute(
                        () -> {
                            try {
                                service.runOne(lane);
                            } catch (RuntimeException failure) {
                                org.slf4j.LoggerFactory.getLogger(getClass())
                                        .warn("SSO reconciliation lane unavailable");
                            }
                        });
            } catch (RejectedExecutionException busy) {
                break;
            }
        }
    }

    private ThreadPoolExecutor pool(int slots, String name) {
        var ids = new java.util.concurrent.atomic.AtomicInteger();
        return new ThreadPoolExecutor(
                slots,
                slots,
                0,
                TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                work -> {
                    var thread = new Thread(work, name + ids.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }

    @Override
    public synchronized void start() {
        if (running) return;
        active = pool(policy.activeWorkers(), "laslog-sso-active-");
        inactive = pool(policy.inactiveWorkers(), "laslog-sso-inactive-");
        dispatcher.setPoolSize(1);
        dispatcher.setThreadNamePrefix("laslog-sso-discovery-");
        dispatcher.setWaitForTasksToCompleteOnShutdown(false);
        dispatcher.initialize();
        running = true;
        dispatcher.scheduleWithFixedDelay(
                () -> {
                    try {
                        runTick();
                    } catch (RuntimeException failure) {
                        org.slf4j.LoggerFactory.getLogger(getClass())
                                .warn("SSO reconciliation discovery unavailable");
                    }
                },
                Instant.now().plus(policy.tickInterval()),
                policy.tickInterval());
    }

    @Override
    public synchronized void stop() {
        running = false;
        dispatcher.shutdown();
        if (active != null) active.shutdownNow();
        if (inactive != null) inactive.shutdownNow();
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
