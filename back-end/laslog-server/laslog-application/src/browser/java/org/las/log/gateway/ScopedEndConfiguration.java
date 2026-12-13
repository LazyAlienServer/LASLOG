package org.las.log.gateway;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.gateway.human.*;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.identity.session.infrastructure.persistence.SessionCustodyMapper;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.server.*;
import org.las.log.server.infrastructure.ServerMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = {
            "laslog.onboarding.enabled",
            "laslog.gateway.enabled",
            "laslog.gateway.login.enabled",
            "laslog.gateway.scoped-end.enabled"
        },
        havingValue = "true")
@Import({ScopedEndController.class, org.las.log.gateway.execution.ScopedEndMachineController.class})
public class ScopedEndConfiguration {
    @Bean
    ScopedEndService scopedEndService(
            ScopedEndMapper mapper,
            GatewayLoginMapper login,
            EntryMapper entry,
            AuthorizationFactsMapper facts,
            ServerAuthority authority,
            ServerMapper servers,
            SessionTokenCustody sessions,
            SessionCustodyMapper custody,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            GatewayServiceIdentity gateways,
            TimeAuthority time,
            ProtectedCursor cursor,
            SsoAccessProperties props) {
        authority.scopedEndsAvailable(true);
        return new ScopedEndService(
                mapper,
                login,
                entry,
                facts,
                authority,
                servers,
                sessions,
                custody,
                passwords,
                access,
                gateways,
                time,
                cursor,
                props.issuer());
    }
}
