package org.las.log.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.ClassUtils;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
public class OnboardingArtifactGuard {
    @Bean
    Object requireOnboardingArtifact(Environment environment) {
        if (!environment.getProperty("laslog.sso.enabled", Boolean.class, false)
                || !ClassUtils.isPresent(
                        "org.las.log.platform.entry.EntryRuntimeConfiguration",
                        ClassUtils.getDefaultClassLoader())) {
            throw new IllegalStateException(
                    "Onboarding requires the complete application and configured identity/access gates");
        }
        return new Object();
    }
}
