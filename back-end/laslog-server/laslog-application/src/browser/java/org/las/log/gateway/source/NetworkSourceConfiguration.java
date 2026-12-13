package org.las.log.gateway.source;

import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.gateway.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.ServerAuthority;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(NetworkSourceProperties.class)
@ConditionalOnProperty(
        name = {
            "laslog.gateway.source.enabled",
            "laslog.gateway.enabled",
            "laslog.gateway.login.enabled",
            "laslog.onboarding.enabled",
            "laslog.bff.enabled"
        },
        havingValue = "true")
public class NetworkSourceConfiguration {
    @Bean
    NetworkSourceService networkSourceService(
            NetworkSourceMapper mapper,
            GatewayLoginMapper login,
            GatewayServiceIdentity machines,
            NetworkSourceProperties policy,
            EntryMapper entry,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            ServerAuthority servers,
            TimeAuthority time,
            PlatformTransactionManager tx,
            AuthorizationFactsMapper facts,
            org.las.log.identity.bff.BffProperties bff) {
        return new NetworkSourceService(
                mapper,
                login,
                machines,
                policy,
                entry,
                sessions,
                passwords,
                access,
                servers,
                time,
                bff.issuer().toString(),
                tx,
                facts);
    }
}
