package org.las.log.identity.session.sdk;

import java.net.http.HttpClient;
import java.time.Clock;
import org.las.sso.client.LasSsoClientProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CustodyRefreshProperties.class)
@ConditionalOnProperty(prefix = "laslog.sso-refresh", name = "enabled", havingValue = "true")
public class CustodyRefreshConfiguration {
    @Bean
    BoundedRefreshTokenResponseClient custodyRefreshTokens(CustodyRefreshProperties policy) {
        return new BoundedRefreshTokenResponseClient(HttpClient.newBuilder().connectTimeout(policy.timeout())
                .followRedirects(HttpClient.Redirect.NEVER).build(), policy);
    }
    @Bean
    CustodyAuthorizedClientRefresher custodyRefresher(CustodyAuthorizedClientRepository clients,
            BoundedRefreshTokenResponseClient tokens, LasSsoClientProperties sdk, CustodyRefreshProperties policy,
            @Qualifier("custodySessionClock") ObjectProvider<Clock> clock) {
        return new CustodyAuthorizedClientRefresher(clients, tokens, sdk, policy, clock.getIfAvailable(Clock::systemUTC));
    }
}
