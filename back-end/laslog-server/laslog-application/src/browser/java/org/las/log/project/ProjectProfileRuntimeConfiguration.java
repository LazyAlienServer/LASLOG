package org.las.log.project;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.PlatformMutation;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ProjectProfileController.class)
public class ProjectProfileRuntimeConfiguration {
    @Bean
    ProjectCompletions projectCompletions(
            ProjectCompletionMapper rows,
            ProjectMediaDocuments media,
            ReferenceDocuments references) {
        return new ProjectCompletions(rows, media, references);
    }

    @Bean
    @ConditionalOnProperty(name = "laslog.sso.enabled", havingValue = "true")
    ProjectCompletionBacklinks projectCompletionBacklinks(
            ProjectCompletionMapper completions, ProjectMapper projects, TimeAuthority time) {
        return new ProjectCompletionBacklinks(completions, projects, time);
    }

    @Bean
    ProjectProfileAccess projectProfileAccess(
            ProjectProfileMapper profiles, ProjectMapper projects, PlatformMutation entry,
            AuthorizationSubjects facts, SessionTokenCustody sessions,
            SsoAccessObservationService access, TimeAuthority time, SsoAccessProperties properties) {
        return new ProjectProfileAccess(
                profiles, projects, entry, facts, sessions, access, time, properties.issuer());
    }

    @Bean
    ProjectCompletionOperations projectCompletionOperations(
            ProjectProfileAccess access, ProjectProfileMapper profiles, ProjectMembershipMapper members,
            ProjectMapper projects, ProjectCompletions completions, TimeAuthority time) {
        return new ProjectCompletionOperations(access, profiles, members, projects, completions, time);
    }

    @Bean
    ProjectProfileService projectProfile(
            ProjectProfileMapper profiles,
            ProjectMembershipMapper members,
            ProjectMapper projects,
            PlatformMutation entry,
            ProjectProfileAccess access,
            TimeAuthority time,
            SsoAccessProperties properties,
            ProjectActivityEvents activity,
            ProjectCompletions completions) {
        return new ProjectProfileService(
                profiles,
                members,
                projects,
                entry,
                access,
                time,
                properties.issuer(),
                activity,
                completions);
    }
}
