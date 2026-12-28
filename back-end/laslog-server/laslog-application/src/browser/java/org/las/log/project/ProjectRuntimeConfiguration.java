package org.las.log.project;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.interaction.ContentLikes;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.PlatformGate;
import org.las.log.platform.PlatformMutation;
import org.las.log.platform.notification.ImmediateInbox;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.time.TimeAuthority;
import org.las.log.work.WorkMapper;
import org.las.log.work.WorkRosterCredits;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import({
    ProjectController.class,
    ProjectMembershipController.class,
    ProjectMemberInterventionController.class,
    ProjectRosterController.class,
    ProjectTaskController.class,
    ProjectTaskGraphController.class,
    ProjectActivityController.class
})
public class ProjectRuntimeConfiguration {
    @Bean
    ProjectPersonQueries projectPersonQueries(
            ProjectMapper mapper,
            org.las.log.time.TimeAuthority time,
            org.las.log.api.pagination.ProtectedCursor cursors) {
        return new ProjectPersonQueries(mapper, time, cursors);
    }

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
            ProjectTaskAccess access,
            ProjectTaskMapper mapper,
            ProtectedCursor cursors,
            ReferenceDocuments references) {
        return new ProjectTaskQueries(access, mapper, cursors, references);
    }

    @Bean
    ProjectTaskGraph projectTaskGraph(ProjectTaskAccess access, ProjectTaskGraphMapper mapper) {
        return new ProjectTaskGraph(access, mapper);
    }

    @Bean
    ProjectTaskAlerts projectTaskAlerts(ProjectTaskAccess access, ProjectTaskAlertMapper mapper) {
        return new ProjectTaskAlerts(access, mapper);
    }

    @Bean
    ProjectTaskDeadlineReminders projectTaskDeadlineReminders(
            ProjectTaskAlertMapper mapper,
            PlatformGate gate,
            ImmediateInbox inbox,
            TimeAuthority time,
            SsoAccessProperties query,
            PlatformTransactionManager transactions) {
        return new ProjectTaskDeadlineReminders(
                mapper, gate, inbox, time, query.issuer(), transactions);
    }

    @Bean
    ProjectTaskCommands projectTaskCommands(
            ProjectTaskMapper mapper,
            ProjectTaskAccess access,
            ProjectTaskWrite commands,
            ProjectMediaDocuments documents,
            ReferenceDocuments references) {
        return new ProjectTaskCommands(mapper, access, commands, documents, references);
    }

    @Bean
    ProjectProgressCommands projectProgressCommands(
            ProjectTaskMapper mapper,
            ProjectTaskWrite commands,
            ProjectMediaDocuments documents,
            ProjectActivityEvents events,
            ReferenceDocuments references) {
        return new ProjectProgressCommands(mapper, commands, documents, events, references);
    }

    @Bean
    ProjectTaskMedia projectTaskMedia(
            ProjectTaskAccess access,
            ProjectTaskMapper tasks,
            ProjectMembershipMapper projects,
            ProjectMediaDocuments documents,
            TimeAuthority time) {
        return new ProjectTaskMedia(access, tasks, projects, documents, time);
    }

    @Bean
    ProjectActivityEvents projectActivityEvents(
            ProjectActivityMapper mapper, PlatformMutation journal) {
        return new ProjectActivityEvents(mapper, journal);
    }

    @Bean
    ProjectActivityService projectActivityService(
            ProjectTaskAccess access,
            ProjectAuthority authority,
            ProjectMembershipMapper memberships,
            ProjectActivityMapper mapper,
            ContentLikes likes,
            ProtectedCursor cursors,
            PlatformMutation journal,
            ProjectActivityEvents events,
            ProjectMediaDocuments media,
            TimeAuthority time) {
        return new ProjectActivityService(
                access,
                authority,
                memberships,
                mapper,
                likes,
                cursors,
                journal,
                events,
                media,
                time);
    }

    @Bean
    ProjectMediaDocuments.OwnerProbe projectPostImageOwner(ProjectActivityMapper mapper) {
        return ProjectActivityService.imageOwner(mapper);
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
            ProtectedCursor cursors,
            ProjectMediaDocuments media,
            TimeAuthority time) {
        return new ProjectRosterService(
                access, authority, membership, tasks, rows, credits, cursors, media, time);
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
