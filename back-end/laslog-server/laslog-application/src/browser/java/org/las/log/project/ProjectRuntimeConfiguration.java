package org.las.log.project;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.PlatformMutation;
import org.las.log.time.TimeAuthority;
import org.las.log.work.WorkMapper;
import org.las.log.work.WorkRosterCredits;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import({
    ProjectController.class,
    ProjectMembershipController.class,
    ProjectMemberInterventionController.class,
    ProjectRosterController.class,
    ProjectTaskController.class,
    ProjectTaskGraphController.class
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
    ProjectTaskAccess projectTaskAccess(
            PlatformMutation entry,
            ProjectAuthority projects,
            AuthorizationSubjects facts,
            ProjectTaskMapper tasks,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            SsoAccessProperties query) {
        return new ProjectTaskAccess(
                entry, projects, facts, tasks, sessions, access, time, query.issuer());
    }

    @Bean
    ProjectTaskWrite projectTaskWrite(
            ProjectTaskAccess access,
            ProjectTaskMapper tasks,
            ProjectMembershipMapper projects,
            PlatformMutation entry) {
        return new ProjectTaskWrite(access, tasks, projects, entry);
    }

    @Bean
    ProjectTaskQueries projectTaskQueries(
            ProjectTaskAccess access, ProjectTaskMapper mapper, ProtectedCursor cursors) {
        return new ProjectTaskQueries(access, mapper, cursors);
    }

    @Bean
    ProjectTaskGraph projectTaskGraph(ProjectTaskAccess access, ProjectTaskGraphMapper mapper) {
        return new ProjectTaskGraph(access, mapper);
    }

    @Bean
    ProjectTaskCommands projectTaskCommands(
            ProjectTaskMapper mapper, ProjectTaskAccess access, ProjectTaskWrite commands) {
        return new ProjectTaskCommands(mapper, access, commands);
    }

    @Bean
    ProjectProgressCommands projectProgressCommands(
            ProjectTaskMapper mapper, ProjectTaskWrite commands) {
        return new ProjectProgressCommands(mapper, commands);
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
    ProjectRosterCredits workRosterCredits(WorkMapper works) {
        return new WorkRosterCredits(works);
    }

    @Bean
    ProjectRosterService projectRoster(
            ProjectTaskAccess access,
            ProjectAuthority authority,
            ProjectMembershipService membership,
            ProjectTaskMapper tasks,
            ProjectRosterMapper rows,
            ProjectRosterCredits credits,
            ProtectedCursor cursors) {
        return new ProjectRosterService(
                access, authority, membership, tasks, rows, credits, cursors);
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
