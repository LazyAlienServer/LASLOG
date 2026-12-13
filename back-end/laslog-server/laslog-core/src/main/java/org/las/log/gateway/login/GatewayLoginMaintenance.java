package org.las.log.gateway.login;

import java.util.concurrent.*;
import org.springframework.context.SmartLifecycle;

/**
 * One bounded local maintenance flight; it never invents native CLOSED evidence or grants
 * admission.
 */
public final class GatewayLoginMaintenance implements SmartLifecycle {
    private final GatewayLoginService service;
    private final GatewayLoginProperties policy;
    private volatile ScheduledExecutorService worker;
    private static final org.slf4j.Logger LOG =
            org.slf4j.LoggerFactory.getLogger(GatewayLoginMaintenance.class);

    public GatewayLoginMaintenance(GatewayLoginService service, GatewayLoginProperties policy) {
        this.service = service;
        this.policy = policy;
    }

    @Override
    public synchronized void start() {
        if (worker != null) return;
        service.maintain(policy.maintenanceBatch());
        worker =
                Executors.newSingleThreadScheduledExecutor(
                        task -> {
                            var thread = new Thread(task, "laslog-gateway-login-maintenance");
                            thread.setDaemon(true);
                            return thread;
                        });
        worker.scheduleWithFixedDelay(
                () -> {
                    try {
                        service.maintain(policy.maintenanceBatch());
                    } catch (RuntimeException unavailable) {
                        LOG.warn("Gateway login maintenance is unavailable");
                    }
                },
                policy.maintenanceInterval().toMillis(),
                policy.maintenanceInterval().toMillis(),
                TimeUnit.MILLISECONDS);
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
