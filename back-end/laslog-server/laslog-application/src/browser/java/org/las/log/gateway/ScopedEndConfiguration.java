package org.las.log.gateway;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.gateway.human.scoped.ScopedEndMapper;
import org.las.log.gateway.human.scoped.ScopedEndService;
import org.las.log.gateway.login.ScopedEndTargets;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.PlatformMutation;
import org.las.log.server.ServerAuthority;
import org.las.log.server.ServerScopes;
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
    ScopedEndTargets scopedEndTargets(GatewayLoginMapper login, TimeAuthority time) {
        return new ScopedEndTargets(login, time);
    }

    @Bean
    ScopedEndService scopedEndService(
            ScopedEndMapper mapper,
            ScopedEndTargets targets,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            ServerAuthority authority,
            ServerScopes servers,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            GatewayServiceIdentity gateways,
            TimeAuthority time,
            ProtectedCursor cursor,
            SsoAccessProperties props) {
        authority.scopedEndsAvailable(true);
        return new ScopedEndService(
                mapper,
                targets,
                entry,
                facts,
                authority,
                servers,
                sessions,
                passwords,
                access,
                gateways,
                time,
                cursor,
                props.issuer());
    }
}
