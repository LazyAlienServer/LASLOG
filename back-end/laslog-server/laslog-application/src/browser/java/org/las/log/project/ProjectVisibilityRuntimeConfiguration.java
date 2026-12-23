package org.las.log.project;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.entry.infrastructure.EntryMapper;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ProjectVisibilityController.class)
public class ProjectVisibilityRuntimeConfiguration {
    @Bean
    ProjectVisibilityService projectVisibility(
            ProjectVisibilityMapper settings,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            EntryMapper entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            PlatformTransactionManager transactions,
            SsoAccessProperties properties) {
        return new ProjectVisibilityService(
                settings,
                members,
                projects,
                entry,
                facts,
                sessions,
                access,
                time,
                transactions,
                properties.issuer());
    }
}
