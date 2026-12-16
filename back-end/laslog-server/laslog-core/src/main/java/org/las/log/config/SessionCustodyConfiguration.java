package org.las.log.config;

import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityStateProperties.class)
@ConditionalOnProperty(prefix = "laslog.sso.security-state", name = "enabled", havingValue = "true")
public class SessionCustodyConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public SessionCustodyConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean(initMethod = "start")
    SessionTokenCustody sessionTokenCustody(
            SessionCustodyMapper mapper,
            PlatformTransactionManager transactions,
            SecurityStateProperties properties,
            org.springframework.core.env.Environment environment,
            org.springframework.jdbc.core.simple.JdbcClient jdbc,
            org.las.log.identity.access.JdbcSsoAccessObservationRepository observations,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.identity.session.FormalSessionAuthority>
                    formal) {
        var fence =
                environment.getProperty("laslog.onboarding.enabled", Boolean.class, false)
                        ? new org.las.log.identity.access.SsoInitialLoginFence(
                                jdbc, observations, transactions)
                        : null;
        return new SessionTokenCustody(
                mapper, properties.cipher(), transactions, time, fence, formal::getIfAvailable);
    }
}
