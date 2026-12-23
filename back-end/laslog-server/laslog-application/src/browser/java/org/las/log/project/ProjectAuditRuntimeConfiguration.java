package org.las.log.project;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ProjectAuditController.class)
public class ProjectAuditRuntimeConfiguration {
    @Bean
    ProjectAuditService projectAudit(
            ProjectAuditMapper mapper,
            ProjectMapper projects,
            EntryMapper entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursors,
            ProjectAccountLifecycle lifecycle,
            SsoAccessProperties properties) {
        return new ProjectAuditService(
                mapper,
                projects,
                entry,
                facts,
                sessions,
                access,
                time,
                cursors,
                lifecycle,
                properties.issuer());
    }
}
