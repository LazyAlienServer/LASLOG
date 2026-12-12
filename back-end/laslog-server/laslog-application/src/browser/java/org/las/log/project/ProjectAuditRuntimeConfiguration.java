package org.las.log.project;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.infrastructure.AuthorizationFactsMapper;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(prefix="laslog.onboarding",name="enabled",havingValue="true")
@Import(ProjectAuditController.class)
public class ProjectAuditRuntimeConfiguration {
    @Bean ProjectAuditService projectAudit(ProjectAuditMapper mapper,ProjectMapper projects,EntryMapper entry,AuthorizationFactsMapper facts,SessionTokenCustody sessions,SsoAccessObservationService access,TimeAuthority time,ProtectedCursor cursors,ProjectAccountLifecycle lifecycle,SsoAccessProperties properties){return new ProjectAuditService(mapper,projects,entry,facts,sessions,access,time,cursors,lifecycle,properties.issuer());}
}
