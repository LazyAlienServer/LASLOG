package org.las.log.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ClassUtils;

/** Enabling BFF on a foundation artifact must fail startup, never select a fallback chain. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.bff", name = "enabled", havingValue = "true")
public class BffArtifactGuard {
    @Bean Object requireBffArtifact() {
        if (!ClassUtils.isPresent("org.las.log.identity.bff.BffRuntimeConfiguration", ClassUtils.getDefaultClassLoader())) {
            throw new IllegalStateException("BFF requires the reviewed opt-in runtime artifact");
        }
        return new Object();
    }
}
