package org.las.log.project;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.PlatformMutation;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import({
    ProjectController.class,
    ProjectMembershipController.class,
    ProjectMemberInterventionController.class
})
public class ProjectRuntimeConfiguration {
    @Bean
    ProjectQueryService projectQueries(
            ProjectMapper mapper,
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            SsoAccessProperties query) {
        return new ProjectQueryService(
                mapper, entry, facts, sessions, access, time, cursor, query.issuer());
    }

    @Bean
    ProjectMembershipService projectMemberships(
            ProjectMembershipMapper mapper,
            ProjectMapper projects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            ProtectedCursor cursor,
            SsoAccessProperties query) {
        return new ProjectMembershipService(
                mapper, projects, entry, facts, sessions, access, time, cursor, query.issuer());
    }

    @Bean
    ProjectMemberInterventionService projectMemberInterventions(
            ProjectMembershipMapper members,
            ProjectMemberInterventionMapper effects,
            PlatformMutation entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            SsoAccessProperties query) {
        return new ProjectMemberInterventionService(
                members, effects, entry, facts, sessions, access, time, query.issuer());
    }
}
