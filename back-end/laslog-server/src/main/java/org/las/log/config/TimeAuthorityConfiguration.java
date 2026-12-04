package org.las.log.config;

import java.time.Clock;
import org.las.log.time.TimeAuthority;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TimeAuthorityConfiguration {
    @Bean @org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean(TimeAuthority.class) TimeAuthority timeAuthority() { return new TimeAuthority(Clock.systemUTC(), System::nanoTime); }
}
