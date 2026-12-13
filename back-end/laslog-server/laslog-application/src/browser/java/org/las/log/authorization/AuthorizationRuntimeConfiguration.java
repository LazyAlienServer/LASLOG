package org.las.log.authorization;

import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.visitor.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(AuthorizationController.class)
public class AuthorizationRuntimeConfiguration {
    private final org.las.log.time.TimeAuthority time;

    public AuthorizationRuntimeConfiguration(org.las.log.time.TimeAuthority time) {
        this.time = time;
    }

    @Bean
    DomainAuthorityRegistry domainAuthorities(
            org.springframework.beans.factory.ObjectProvider<DomainAuthority> supplied,
            org.springframework.core.env.Environment environment) {
        var owners = supplied.orderedStream().toList();
        for (var owner : owners)
            if (owner instanceof org.las.log.server.ServerAuthority server)
                server.scopedEndsAvailable(
                        environment.getProperty(
                                "laslog.gateway.scoped-end.enabled", Boolean.class, false));
        return new DomainAuthorityRegistry(owners);
    }

    @Bean
    AuthorizationExplanationService authorizationExplanationService(
            AuthorizationFactsMapper facts,
            EntryMapper entry,
            VisitorResourceRegistry resources,
            VisitorAssignmentService visitors,
            SsoAccessObservationService access,
            SessionTokenCustody sessions,
            SsoAccessProperties query,
            PlatformTransactionManager transactions,
            DomainAuthorityRegistry domains,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.gateway.binding.LegacyRouteService>
                    legacyRoutes,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.gateway.human.PlatformConnectionService>
                    platformConnections,
            org.springframework.beans.factory.ObjectProvider<
                            org.las.log.gateway.source.NetworkSourceService>
                    networkSource) {
        var service =
                new AuthorizationExplanationService(
                        facts,
                        entry,
                        resources,
                        visitors,
                        access,
                        sessions,
                        query.issuer(),
                        time,
                        transactions,
                        domains);
        service.legacyRoutesAvailable(legacyRoutes.getIfAvailable() != null);
        service.platformConnectionsAvailable(platformConnections.getIfAvailable() != null);
        service.networkSourceAvailable(networkSource.getIfAvailable() != null);
        return service;
    }
}
