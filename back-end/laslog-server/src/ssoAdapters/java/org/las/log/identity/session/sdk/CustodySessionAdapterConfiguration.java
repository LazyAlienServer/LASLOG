package org.las.log.identity.session.sdk;

import org.las.log.identity.session.SessionTokenCustody;
import org.las.sso.client.LasSsoBackChannelSessionStore;
import org.las.sso.client.LasSsoClientProperties;
import org.las.sso.client.LasSsoSessionLifecycleListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/** Staged source set only; enabling adapters grants no route permission or verified identity. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CustodySessionAdapterProperties.class)
@ConditionalOnProperty(prefix = "laslog.sso-session-adapters", name = "enabled", havingValue = "true")
public class CustodySessionAdapterConfiguration {
    @Bean
    CustodyAuthorizedClientRepository custodyAuthorizedClientRepository(SessionTokenCustody custody,
            ClientRegistrationRepository registrations, LasSsoClientProperties sdk, CustodySessionAdapterProperties policy,
            org.springframework.core.env.Environment environment) {
        return new CustodyAuthorizedClientRepository(custody, registrations, sdk.registrationId(), policy,
                environment.getProperty("laslog.bff.enabled", Boolean.class, false), sdk.independentSessions());
    }
    @Bean(name = "lasSsoSessionLifecycleListener")
    ServletListenerRegistrationBean<CustodySessionLifecycleListener> lifecycle(CustodyAuthorizedClientRepository clients,
            LasSsoBackChannelSessionStore sessions, LasSsoClientProperties sdk) {
        return new ServletListenerRegistrationBean<>(new CustodySessionLifecycleListener(clients,
                sdk.independentSessions() ? null : new LasSsoSessionLifecycleListener(sessions, sdk)));
    }
}
