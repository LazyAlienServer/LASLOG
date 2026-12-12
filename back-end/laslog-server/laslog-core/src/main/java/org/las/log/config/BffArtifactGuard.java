package org.las.log.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.ClassUtils;

/** A damaged/incomplete distribution must fail startup, never select a fallback chain. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.bff", name = "enabled", havingValue = "true")
public class BffArtifactGuard {
    @Bean Object requireBffArtifact() {
        if (!ClassUtils.isPresent("org.las.log.identity.bff.BffRuntimeConfiguration", ClassUtils.getDefaultClassLoader())) {
            throw new IllegalStateException("BFF requires the complete reviewed application distribution");
        }
        return new Object();
    }
}
