package org.las.log.project;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.*;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ProjectOwnerController.class)
public class ProjectOwnerRuntimeConfiguration {
    @Bean
    ProjectOwnerService projectOwners(
            ProjectOwnerMapper owners,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            EntryMapper entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            PasswordEvidenceCustody passwords,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            SsoAccessProperties query) {
        return new ProjectOwnerService(
                owners,
                members,
                projects,
                entry,
                facts,
                sessions,
                passwords,
                access,
                time,
                cursor,
                query.issuer());
    }
}
