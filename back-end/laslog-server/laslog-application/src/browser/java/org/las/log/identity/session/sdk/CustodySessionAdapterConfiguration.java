package org.las.log.identity.session.sdk;

import org.las.log.identity.session.SessionTokenCustody;
import org.las.sso.client.LasSsoClientProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/** Independent login custody is installed only with the BFF. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.sso", name = "enabled", havingValue = "true")
public class CustodySessionAdapterConfiguration {
    @Bean
    CustodyAuthorizedClientRepository custodyAuthorizedClientRepository(
            SessionTokenCustody custody,
            ClientRegistrationRepository registrations,
            LasSsoClientProperties sdk) {
        return new CustodyAuthorizedClientRepository(custody, registrations, sdk.registrationId());
    }

    @Bean(name = "lasSsoSessionLifecycleListener")
    ServletListenerRegistrationBean<CustodySessionLifecycleListener> lifecycle(
            CustodyAuthorizedClientRepository clients) {
        return new ServletListenerRegistrationBean<>(new CustodySessionLifecycleListener(clients));
    }
}
