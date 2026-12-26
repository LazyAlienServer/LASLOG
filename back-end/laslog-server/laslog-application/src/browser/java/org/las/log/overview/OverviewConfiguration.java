package org.las.log.overview;

import org.las.log.announcement.AnnouncementService;
import org.las.log.identity.session.OwnSecurityService;
import org.las.log.platform.entry.PlatformEntryService;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.project.ProjectQueryService;
import org.las.log.project.ProjectTaskAlerts;
import org.las.log.project.ProjectTaskQueries;
import org.las.log.server.ServerManagementService;
import org.las.log.server.ServerRulesAcceptanceService;
import org.las.log.work.WorkCatalogue;
import org.las.log.work.WorkService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        name = {"laslog.onboarding.enabled", "laslog.sso.enabled"},
        havingValue = "true")
@Import(OverviewController.class)
public class OverviewConfiguration {
    @Bean
    PersonalActions personalActions(
            PlatformEntryService entry,
            org.las.log.project.ProjectMembershipService members,
            org.las.log.project.ProjectOwnerService owners,
            org.las.log.work.WorkAttributionService credits,
            AnnouncementService announcements,
            org.las.log.poll.PollService polls,
            org.las.log.api.pagination.ProtectedCursor cursors,
            org.las.log.time.TimeAuthority time) {
        return new PersonalActions(
                entry, members, owners, credits, announcements, polls, cursors, time);
    }

    @Bean
    PersonOverview personOverview(
            PlatformProfileService profiles, ProjectQueryService projects, WorkCatalogue works) {
        return new PersonOverview(profiles, projects, works);
    }

    @Bean
    ManagementOverview managementOverview(
            org.las.log.server.ServerQueueService servers,
            PlatformProfileService people,
            ProjectQueryService projects,
            org.las.log.platform.governance.OperationsStatusRead operations,
            org.las.log.work.StorageAdministration storage,
            org.las.log.platform.retention.AuditTrailRead audit,
            org.las.log.time.TimeAuthority time,
            org.las.log.work.WorkProperties work) {
        return new ManagementOverview(
                servers,
                people,
                projects,
                operations,
                storage,
                audit,
                time,
                work.cleanup().interval());
    }

    @Bean
    GlobalSearch globalSearch(
            PlatformEntryService entry,
            PlatformProfileService profiles,
            ServerRulesAcceptanceService servers,
            ProjectQueryService projects,
            ProjectTaskQueries tasks,
            WorkService works,
            AnnouncementService announcements) {
        return new GlobalSearch(entry, profiles, servers, projects, tasks, works, announcements);
    }

    @Bean
    HomeOverview homeOverview(
            PlatformEntryService entry,
            PlatformProfileService profiles,
            OwnSecurityService security,
            ServerRulesAcceptanceService servers,
            ServerManagementService management,
            ProjectQueryService projects,
            ProjectTaskQueries progress,
            WorkService works,
            WorkCatalogue catalogue,
            AnnouncementService announcements,
            PersonalActions actions,
            ProjectTaskAlerts tasks,
            org.las.log.time.TimeAuthority time) {
        return new HomeOverview(
                entry,
                profiles,
                security,
                servers,
                management,
                projects,
                progress,
                works,
                catalogue,
                announcements,
                actions,
                tasks,
                time);
    }
}
