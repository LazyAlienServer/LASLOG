package org.las.log.gateway;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.gateway.human.*;
import org.las.log.gateway.infrastructure.GatewayMapper;
import org.las.log.gateway.login.infrastructure.GatewayLoginMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.EntrySubjects;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {
            "laslog.onboarding.enabled",
            "laslog.gateway.enabled",
            "laslog.gateway.execution.enabled"
        },
        havingValue = "true")
@Import(PlatformConnectionController.class)
public class PlatformConnectionConfiguration {
    @Bean
    PlatformConnectionService platformConnectionService(
            PlatformConnectionMapper mapper,
            GatewayLoginMapper login,
            GatewayMapper gateways,
            EntrySubjects.Command entry,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            SsoAccessProperties query) {
        return new PlatformConnectionService(
                mapper,
                login,
                gateways,
                entry,
                sessions,
                passwords,
                access,
                time,
                cursor,
                query.issuer());
    }
}
