package org.las.log.gateway;

import org.las.log.gateway.binding.*;
import org.las.log.gateway.login.OfficialNameProfiles;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name={"laslog.gateway.login.enabled","laslog.onboarding.enabled"},havingValue="true")
@Import(LegacyRouteController.class)
public class LegacyRouteConfiguration {
    @Bean LegacyRouteService legacyRouteService(LegacyRouteMapper mapper,EntryMapper entry,SessionTokenCustody sessions,PasswordEvidenceCustody passwords,SsoAccessObservationService access,TimeAuthority time,OfficialNameProfiles profiles,SsoAccessProperties query){return new LegacyRouteService(mapper,entry,sessions,passwords,access,time,profiles,query.issuer());}
}
