package org.las.log.project;

import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(ProjectProfileController.class)
public class ProjectProfileRuntimeConfiguration {
    @Bean ProjectProfileService projectProfile(ProjectProfileMapper profiles,ProjectMembershipMapper members,ProjectMapper projects,EntryMapper entry,AuthorizationFactsMapper facts,SessionTokenCustody sessions,SsoAccessObservationService access,TimeAuthority time,SsoAccessProperties properties){return new ProjectProfileService(profiles,members,projects,entry,facts,sessions,access,time,properties.issuer());}
}
