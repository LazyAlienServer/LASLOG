package org.las.log.identity.session.sdk;

import java.time.Clock;
import java.time.Duration;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.identity.session.LogoutReplayCustody;
import org.las.log.identity.session.SecurityStateException;
import org.las.log.identity.session.infrastructure.persistence.LogoutReplayMapper;
import org.las.sso.client.LasSsoClientProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CustodyBackChannelProperties.class)
@ConditionalOnProperty(prefix = "laslog.sso-backchannel", name = "enabled", havingValue = "true")
public class CustodyBackChannelConfiguration {
    @Bean LogoutReplayCustody logoutReplayCustody(LogoutReplayMapper mapper, PlatformTransactionManager transactions,
            CustodyBackChannelProperties policy, @Qualifier("custodySessionClock") ObjectProvider<Clock> clock,
            CustodySessionAdapterProperties session) {
        if (policy.replayRetention().compareTo(session.absoluteLifetime()) < 0
                || policy.sidRetention().compareTo(session.absoluteLifetime().plus(Duration.ofMinutes(3))) < 0) {
            throw new SecurityStateException();
        }
        return new LogoutReplayCustody(mapper, transactions, clock.getIfAvailable(Clock::systemUTC), policy.lease(), policy.replayRetention());
    }
    @Bean CustodyLogoutReplayStore custodyLogoutReplayStore(LogoutReplayCustody replay,
            ClientRegistrationRepository registrations, LasSsoClientProperties sdk) {
        return new CustodyLogoutReplayStore(replay, registrations.findByRegistrationId(sdk.registrationId())
                .getProviderDetails().getIssuerUri(), sdk.registrationId());
    }
    @Bean CustodyBackChannelSessionStore custodyBackChannelSessionStore(SessionTokenCustody custody,
            CustodyAuthorizedClientRepository clients, ClientRegistrationRepository registrations, LasSsoClientProperties sdk,
            CustodyBackChannelProperties policy, @Qualifier("custodySessionClock") ObjectProvider<Clock> clock) {
        return new CustodyBackChannelSessionStore(custody, clients, registrations.findByRegistrationId(sdk.registrationId())
                .getProviderDetails().getIssuerUri(), sdk.registrationId(), policy, clock.getIfAvailable(Clock::systemUTC));
    }
}
