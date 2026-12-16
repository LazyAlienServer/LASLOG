package org.las.log.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.ClassUtils;

/** A damaged/incomplete distribution must fail startup, never select a fallback chain. */
@Configuration(proxyBeanMethods = false)
public class BffArtifactGuard {
    public BffArtifactGuard(Environment environment) {
        // An old deployment file must not silently start without login or change its lifetimes.
        if (environment.containsProperty("laslog.bff.enabled")
                || environment.containsProperty("laslog.formal-stream.enabled")
                || environment.containsProperty("laslog.formal-stream.issuer")
                || environment.containsProperty("laslog.formal-stream.recipient")
                || environment.containsProperty("las.sso.client.session-idle-lifetime")
                || environment.containsProperty("las.sso.client.session-absolute-lifetime")) {
            throw new IllegalStateException(
                    "Migrate browser login to laslog.sso, laslog.sso.session and laslog.sso.revocation-sync before starting LASLOG");
        }
        if (environment.getProperty("laslog.sso.enabled", Boolean.class, false)
                && !ClassUtils.isPresent(
                        "org.las.log.identity.bff.BffRuntimeConfiguration",
                        ClassUtils.getDefaultClassLoader())) {
            throw new IllegalStateException(
                    "BFF requires the complete reviewed application distribution");
        }
    }
}
