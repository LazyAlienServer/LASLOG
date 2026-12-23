package org.las.log.gateway;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.gateway.human.*;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.platform.visitor.VisitorResourceRegistry;
import org.las.log.server.ServerAuthority;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import({HumanConnectionController.class, OwnConnectionEndController.class})
public class HumanConnectionConfiguration {
    @Bean
    HumanConnectionService humanConnectionService(
            HumanConnectionMapper mapper,
            EntrySubjects.Browser entry,
            AuthorizationSubjects facts,
            ServerAuthority authority,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            SsoAccessProperties query,
            VisitorResourceRegistry visitorResources) {
        return new HumanConnectionService(
                mapper,
                entry,
                facts,
                authority,
                sessions,
                access,
                time,
                cursor,
                query.issuer(),
                visitorResources);
    }

    @Bean
    OwnConnectionEndService ownConnectionEndService(
            OwnConnectionEndMapper mapper,
            org.las.log.gateway.login.infrastructure.GatewayLoginMapper login,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            SsoAccessProperties query) {
        return new OwnConnectionEndService(
                mapper, login, entry, sessions, access, time, query.issuer());
    }
}
