package org.las.log.identity.bff;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.OwnSecurityMapper;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(OwnSecurityController.class)
public class OwnSecurityConfiguration {
    @Bean
    ProtectedCursor protectedHumanCursor(SecurityStateProperties keys, TimeAuthority time) {
        return new ProtectedCursor(keys, time);
    }

    @Bean
    OwnSecurityService ownSecurityService(
            OwnSecurityMapper mapper,
            OwnMinecraftIdentities minecraft,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursors,
            SsoAccessProperties query) {
        return new OwnSecurityService(
                mapper, minecraft, entry, sessions, access, time, cursors, query.issuer());
    }
}
