package org.las.log.platform.governance;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(AdministratorController.class)
public class AdministratorRuntimeConfiguration {
    @Bean PlatformResponsibilityRegistry platformResponsibilityRegistry(org.las.log.platform.governance.infrastructure.GovernanceMapper mapper,
            org.springframework.beans.factory.ObjectProvider<PlatformResponsibilityParticipant> participants) {
        return new PlatformResponsibilityRegistry(mapper,participants.orderedStream().toList());
    }
    @Bean PlatformAdministratorService platformAdministratorService(org.las.log.platform.governance.infrastructure.GovernanceMapper mapper,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SessionTokenCustody sessions,org.las.log.identity.session.PasswordEvidenceCustody passwords,
            org.las.log.identity.bff.BffProperties bff,org.springframework.transaction.PlatformTransactionManager transactions,
            PlatformResponsibilityRegistry responsibilities) {
        return new PlatformAdministratorService(mapper,entry,access,sessions,passwords,Clock.systemUTC(),bff.issuer().toString(),transactions,responsibilities);
    }
}
