package org.las.log.config;

import org.las.log.identity.access.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.sso.reconciliation", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(SsoReconciliationProperties.class)
public class SsoQueryBudgetConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public SsoQueryBudgetConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    SsoQueryAdmission ssoQueryAdmission(
            SsoReconciliationProperties policy,
            SsoAccessProperties query,
            org.springframework.core.env.Environment environment,
            org.springframework.jdbc.core.simple.JdbcClient jdbc) {
        if (!query.enabled()
                || !environment.getProperty("laslog.onboarding.enabled", Boolean.class, false)
                || !environment.getProperty("laslog.sso.enabled", Boolean.class, false)
                || !query.issuer().equals(environment.getProperty("laslog.sso.issuer"))
                || !org.springframework.util.ClassUtils.isPresent(
                        "org.las.log.identity.bff.SsoReconciliationScheduler",
                        getClass().getClassLoader()))
            throw new IllegalStateException(
                    "SSO reconciliation requires the configured onboarding BFF/query artifact");
        policy.verify(query.timeout());
        return new SsoQueryAdmission(
                policy, time::nanoTime, new SsoQueryCooldownStore(jdbc, query.issuer(), time));
    }
}
