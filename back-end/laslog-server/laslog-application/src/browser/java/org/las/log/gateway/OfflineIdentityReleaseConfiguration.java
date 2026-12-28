package org.las.log.gateway;

import org.las.log.gateway.binding.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(OfflineIdentityReleaseController.class)
public class OfflineIdentityReleaseConfiguration {
    @Bean
    OfflineIdentityReleaseService offlineIdentityRelease(
            OfflineReleaseMapper mapper,
            GatewayLoginMapper login,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            SsoAccessProperties query) {
        return new OfflineIdentityReleaseService(
                mapper, login, entry, sessions, passwords, access, time, query.issuer());
    }
}
