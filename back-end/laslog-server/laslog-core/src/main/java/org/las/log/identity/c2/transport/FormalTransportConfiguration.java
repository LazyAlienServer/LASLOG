package org.las.log.identity.c2.transport;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.las.log.identity.c2.FormalStreamStore;
import org.las.log.identity.c2.transport.FormalStreamPoller.Outcome;
import org.las.log.identity.c2.transport.FormalStreamPoller.Poll;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.formal-stream", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(FormalTransportProperties.class)
class FormalTransportConfiguration {
    @Bean(destroyMethod = "close")
    FormalStreamHttp formalStreamHttp(FormalTransportProperties properties) {
        return new FormalStreamHttp(properties);
    }

    @Bean
    @DependsOnDatabaseInitialization
    SmartLifecycle formalStreamWorker(FormalStreamStore store, FormalStreamHttp http, FormalTransportProperties properties) {
        return new Worker(new FormalStreamPoller(store, http, properties), properties.pollInterval().toMillis());
    }

    private static final class Worker implements SmartLifecycle {
        private static final Logger LOG = LoggerFactory.getLogger(Worker.class);
        private final FormalStreamPoller poller;
        private final long intervalMillis;
        private volatile ScheduledExecutorService executor;
        private Poll previous;
        private long retryStart;
        private long retryNanos;

        Worker(FormalStreamPoller poller, long intervalMillis) {
            this.poller = poller;
            this.intervalMillis = intervalMillis;
        }

        @Override public synchronized void start() {
            if (executor != null) return;
            executor = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("laslog-formal-stream").factory());
            executor.scheduleWithFixedDelay(this::run, 0, intervalMillis, TimeUnit.MILLISECONDS);
        }

        private void run() {
            if (retryNanos > 0 && System.nanoTime() - retryStart < retryNanos) return;
            Poll current;
            try {
                current = poller.poll();
            } catch (RuntimeException localFailure) {
                // JDBC/HTTP/parser exceptions can contain credentials or identifiers; log only the typed outcome.
                current = new Poll(Outcome.LOCAL_FAILURE);
            }
            retryNanos = current.retryAfter().toNanos();
            retryStart = System.nanoTime();
            if (Thread.currentThread().isInterrupted()) return;
            if (previous == null || previous.outcome() != current.outcome() || previous.fence() != current.fence()) {
                if (current.outcome() != Outcome.READY) {
                    LOG.warn("Formal revocation stream outcome={} fence={}", current.outcome(), current.fence());
                } else if (previous != null) {
                    LOG.info("Formal revocation stream caught up");
                }
            }
            previous = current;
        }

        @Override public synchronized void stop() {
            if (executor == null) return;
            executor.shutdownNow();
            executor = null;
        }

        @Override public boolean isRunning() {
            return executor != null;
        }
    }
}
