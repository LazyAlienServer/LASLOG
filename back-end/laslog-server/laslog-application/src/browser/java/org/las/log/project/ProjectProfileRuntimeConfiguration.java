package org.las.log.project;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformMutation;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ProjectProfileController.class)
public class ProjectProfileRuntimeConfiguration {
    @Bean
    ProjectProfileService projectProfile(
            ProjectProfileMapper profiles,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            SsoAccessProperties properties,
            ProjectActivityEvents activity) {
        return new ProjectProfileService(
                profiles,
                members,
                projects,
                entry,
                facts,
                sessions,
                access,
                time,
                properties.issuer(),
                activity);
    }
}
