package org.las.log.gateway.activity;

import org.las.log.gateway.GatewayServiceIdentity;
import org.las.log.platform.PlatformGate;
import org.las.log.time.TimeAuthority;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
class ActivityConfiguration {
    @Bean
    ActivityStore activityStore(
            ActivityMapper mapper, JdbcClient jdbc, PlatformTransactionManager transactions) {
        return new ActivityStore(mapper, jdbc, transactions);
    }

    @Bean
    ActivityMaintenance activityMaintenance(
            ActivityStore store,
            PlatformGate entry,
            TimeAuthority time,
            ObjectProvider<ActivitySettings> settings) {
        return new ActivityMaintenance(store, entry, time, settings.getIfAvailable());
    }

    @Bean
    GatewayReportingCoverage gatewayReportingCoverage(
            org.las.log.gateway.activity.infrastructure.ActivityBrowserMapper mapper,
            ObjectProvider<ActivitySettings> settings) {
        return new GatewayReportingCoverage(mapper, settings.getIfAvailable());
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(
            name = {
                ActivitySettings.ENABLED,
                ActivitySettings.GATEWAY,
                ActivitySettings.LOGIN,
                ActivitySettings.ADMISSION,
                ActivitySettings.BINDING
            },
            havingValue = "true")
    static class Enabled {
        @Bean
        ActivitySettings activitySettings(Environment environment, TimeAuthority time) {
            return new ActivitySettings(
                    environment.getProperty("laslog.activity.heartbeat-seconds", Integer.class, 60),
                    environment.getProperty("laslog.activity.sample-minutes", Integer.class, 5),
                    time.generation());
        }

        @Bean
        ActivityWriter activityWriter(
                ActivityStore store,
                GatewayServiceIdentity identities,
                TimeAuthority time,
                ActivitySettings settings) {
            return new ActivityWriter(store, identities, time, settings);
        }
    }
}
