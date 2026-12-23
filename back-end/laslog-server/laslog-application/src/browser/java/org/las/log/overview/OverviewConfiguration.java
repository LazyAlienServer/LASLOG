package org.las.log.overview;

import org.las.log.announcement.AnnouncementService;
import org.las.log.identity.session.OwnSecurityService;
import org.las.log.platform.entry.PlatformEntryService;
import org.las.log.platform.profile.PlatformProfileService;
import org.las.log.project.ProjectQueryService;
import org.las.log.server.ServerManagementService;
import org.las.log.server.ServerRulesAcceptanceService;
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
    HomeOverview homeOverview(
            PlatformEntryService entry,
            PlatformProfileService profiles,
            OwnSecurityService security,
            ServerRulesAcceptanceService servers,
            ServerManagementService management,
            ProjectQueryService projects,
            WorkService works,
            AnnouncementService announcements) {
        return new HomeOverview(
                entry, profiles, security, servers, management, projects, works, announcements);
    }
}
