package org.las.log.authorization;

import java.time.Clock;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.platform.visitor.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(AuthorizationController.class)
public class AuthorizationRuntimeConfiguration {
    @Bean DomainAuthorityRegistry domainAuthorities(org.springframework.beans.factory.ObjectProvider<DomainAuthority> supplied){return new DomainAuthorityRegistry(supplied.orderedStream().toList());}
    @Bean AuthorizationExplanationService authorizationExplanationService(AuthorizationFactsMapper facts,EntryMapper entry,VisitorResourceRegistry resources,
            VisitorAssignmentService visitors,SsoAccessObservationService access,SessionTokenCustody sessions,SsoAccessProperties query,PlatformTransactionManager transactions,DomainAuthorityRegistry domains){
        return new AuthorizationExplanationService(facts,entry,resources,visitors,access,sessions,query.issuer(),Clock.systemUTC(),transactions,domains);
    }
}
