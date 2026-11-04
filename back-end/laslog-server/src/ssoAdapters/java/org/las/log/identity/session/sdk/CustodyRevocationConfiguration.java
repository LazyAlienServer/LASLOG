package org.las.log.identity.session.sdk;

import java.time.Clock;
import java.net.http.HttpClient;
import org.las.log.identity.session.TokenRevocationCustody;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.identity.session.infrastructure.persistence.RevocationTaskMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods=false)
@EnableConfigurationProperties(CustodyRevocationProperties.class)
@ConditionalOnProperty(prefix="laslog.sso-revocation",name="enabled",havingValue="true")
public class CustodyRevocationConfiguration{
    @Bean TokenRevocationCustody tokenRevocationCustody(RevocationTaskMapper mapper,SecurityStateProperties keys,
            PlatformTransactionManager transactions,CustodyRevocationProperties policy,
            @Qualifier("custodySessionClock") ObjectProvider<Clock> clock){
        return new TokenRevocationCustody(mapper,keys.cipher(),transactions,clock.getIfAvailable(Clock::systemUTC),policy.policy());
    }
    @Bean CustodyRevocationTaskSink custodyRevocationTaskSink(TokenRevocationCustody custody,ClientRegistrationRepository registrations){
        return new CustodyRevocationTaskSink(custody,registrations);
    }
    @Bean BoundedTokenRevocationClient custodyRevocationHttp(CustodyRevocationProperties policy){
        return new BoundedTokenRevocationClient(HttpClient.newBuilder().connectTimeout(policy.timeout()).followRedirects(HttpClient.Redirect.NEVER).build(),policy);
    }
    @Bean CustodyRevocationWorker custodyRevocationWorker(TokenRevocationCustody custody,ClientRegistrationRepository registrations,BoundedTokenRevocationClient http){
        return new CustodyRevocationWorker(custody,registrations,http);
    }
}
