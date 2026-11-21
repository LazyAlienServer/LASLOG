package org.las.log.config;

import java.time.Clock;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TimeAuthorityConfiguration {
    @Bean @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean(TimeAuthority.class) TimeAuthority timeAuthority() { return new TimeAuthority(Clock.systemUTC(), System::nanoTime); }
    @Bean HealthIndicator clockHealthIndicator(TimeAuthority time) {
        return () -> time.ready() ? Health.up().build() : Health.down().withDetail("state", time.state().name()).withDetail("reason", time.reason().name()).build();
    }
    @Bean(destroyMethod = "shutdownNow") java.util.concurrent.ScheduledExecutorService clockSampler(TimeAuthority time) {
        var executor = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(runnable -> {
            var thread = new Thread(runnable, "laslog-clock-sampler"); thread.setDaemon(true); return thread;
        });
        executor.scheduleWithFixedDelay(time::ready, 1, 1, java.util.concurrent.TimeUnit.SECONDS);
        return executor;
    }
}
