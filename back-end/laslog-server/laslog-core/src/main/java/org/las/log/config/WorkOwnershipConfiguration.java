package org.las.log.config;

import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.platform.visitor.*;
import org.las.log.project.*;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(WorkProperties.class)
public class WorkOwnershipConfiguration {
    @Bean
    WorkText workText(WorkProperties properties) {
        return new WorkText(properties);
    }

    @Bean
    WorkVisitorResourceOwner workVisitorResources(
            WorkMapper works,
            AuthorizationSubjects facts,
            ProjectMembershipMapper projects,
            TimeAuthority time) {
        return new WorkVisitorResourceOwner(works, facts, projects, time);
    }

    @Bean
    WorkAuthority workAuthority(
            WorkMapper works,
            WorkAttributionMapper attributions,
            ProjectAuthority projects,
            ProjectMembershipMapper roots,
            TimeAuthority time,
            ObjectProvider<VisitorAssignmentService> visitors) {
        return new WorkAuthority(
                works, attributions, projects, roots, time, visitors::getIfAvailable);
    }

    @Bean
    org.las.log.announcement.AnnouncementVisitorResourceOwner announcementVisitorOwner(
            org.las.log.announcement.AnnouncementMapper announcements,
            ProjectMembershipMapper projects,
            org.las.log.server.infrastructure.ServerMapper servers,
            TimeAuthority time) {
        return new org.las.log.announcement.AnnouncementVisitorResourceOwner(
                announcements, projects, servers, time);
    }

    @Bean
    org.las.log.poll.PollVisitorResourceOwner pollVisitorOwner(
            org.las.log.poll.PollMapper polls,
            ProjectMembershipMapper projects,
            org.las.log.server.infrastructure.ServerMapper servers,
            TimeAuthority time) {
        return new org.las.log.poll.PollVisitorResourceOwner(polls, projects, servers, time);
    }
}
