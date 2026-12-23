package org.las.log.poll;

import org.las.log.announcement.AnnouncementText;
import org.las.log.platform.PlatformGate;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.visitor.VisitorAssignmentService;
import org.las.log.project.*;
import org.las.log.server.*;
import org.las.log.server.infrastructure.*;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@Import({
    PollController.class,
    ContentInvestigationRuntimeConfiguration.class,
    PollFileController.class
})
public class PollRuntimeConfiguration {
    @Bean
    PollAuthority pollAuthority(
            PollMapper polls,
            ProjectAuthority projects,
            ProjectMapper projectRows,
            ProjectMembershipMapper members,
            ServerAuthority servers,
            ServerMapper serverRows,
            WhitelistSupportMapper support,
            BanPolicy bans,
            TimeAuthority time,
            ObjectProvider<VisitorAssignmentService> visitors) {
        return new PollAuthority(
                polls,
                projects,
                projectRows,
                members,
                servers,
                serverRows,
                support,
                bans,
                time,
                visitors::getIfAvailable);
    }

    @Bean
    PollResults pollResults(PollMapper polls) {
        return new PollResults(polls);
    }

    @Bean
    PollService pollService(
            WorkAccess access,
            PollAuthority authority,
            PollMapper polls,
            PollResults results,
            PlatformJournal entry,
            TimeAuthority time,
            AnnouncementText text,
            WorkCommands audit,
            org.las.log.authorization.AuthorizationSubjects facts,
            org.las.log.api.pagination.ProtectedCursor cursors,
            ProjectMembershipMapper projects) {
        return new PollService(
                access, authority, polls, results, entry, time, text, audit, facts, cursors,
                projects);
    }

    @Bean
    PollMaintenance pollMaintenance(
            PollMapper polls,
            PlatformGate entry,
            TimeAuthority time,
            org.springframework.transaction.PlatformTransactionManager transactions,
            PollService service) {
        return new PollMaintenance(polls, entry, time, transactions, service::normalClosure);
    }

    @Bean
    PollFileService pollFiles(
            WorkAccess access,
            PollAuthority authority,
            PollMapper polls,
            PollFileMapper files,
            ContentFileStore store,
            ContentStorageCoordinator coordinator,
            org.las.log.announcement.AnnouncementFileType types,
            WorkText names,
            PollService commands,
            WorkCommands failures) {
        return new PollFileService(
                access,
                authority,
                polls,
                files,
                store,
                coordinator,
                types,
                names,
                commands,
                failures);
    }
}
