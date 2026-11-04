package org.las.log.platform.profile;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(ProfileController.class)
public class ProfileRuntimeConfiguration {
    @Bean PlatformProfileService platformProfileService(org.las.log.platform.profile.infrastructure.ProfileMapper mapper,
            org.las.log.platform.entry.infrastructure.EntryMapper entry,org.las.log.identity.access.SsoAccessObservationService access,
            org.las.log.identity.session.SessionTokenCustody sessions,org.las.log.identity.bff.BffProperties bff,
            org.springframework.transaction.PlatformTransactionManager transactions) {
        return new PlatformProfileService(mapper,entry,access,sessions,Clock.systemUTC(),bff.issuer().toString(),transactions);
    }
}
