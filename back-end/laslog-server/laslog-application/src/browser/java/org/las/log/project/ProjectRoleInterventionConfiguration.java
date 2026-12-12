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
@Import(ProjectRoleInterventionController.class)
public class ProjectRoleInterventionConfiguration {
    @Bean ProjectRoleInterventionService projectRoleInterventions(ProjectRoleMapper roles,ProjectMapper projects,ProjectMembershipMapper members,EntryMapper entry,AuthorizationFactsMapper facts,SessionTokenCustody sessions,SsoAccessObservationService access,TimeAuthority time,SsoAccessProperties query){return new ProjectRoleInterventionService(roles,projects,members,entry,facts,sessions,access,time,query.issuer());}
}
