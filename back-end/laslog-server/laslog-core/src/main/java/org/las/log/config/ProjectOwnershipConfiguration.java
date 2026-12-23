package org.las.log.config;

import org.las.log.project.*;
import org.springframework.context.annotation.*;
import org.springframework.transaction.PlatformTransactionManager;

/** Installed project storage owns account effects even when its HTTP consumer is disabled. */
@Configuration(proxyBeanMethods = false)
public class ProjectOwnershipConfiguration {
    @Bean
    ProjectResponsibilityParticipant projectResponsibilities(ProjectAccountLifecycleMapper mapper) {
        return new ProjectResponsibilityParticipant(mapper);
    }

    @Bean(initMethod = "start")
    ProjectAccountLifecycle projectAccountLifecycle(
            ProjectAccountLifecycleMapper mapper, PlatformTransactionManager transactions) {
        return new ProjectAccountLifecycle(mapper, transactions);
    }

    @Bean
    ProjectVisitorResourceOwner projectVisitorResources(
            ProjectMembershipMapper mapper, org.las.log.time.TimeAuthority time) {
        return new ProjectVisitorResourceOwner(mapper, time);
    }

    @Bean
    ProjectContentAccess projectContentAccess(
            ProjectMapper projects,
            ProjectMembershipMapper memberships,
            org.las.log.time.TimeAuthority time) {
        return new ProjectContentAccess(projects, memberships, time);
    }

    @Bean
    ProjectAuthority projectAuthority(
            ProjectMapper projects,
            ProjectMembershipMapper memberships,
            ProjectVisibilityMapper visibility,
            ProjectWorkCapabilityMapper workCapabilities,
            org.las.log.time.TimeAuthority time) {
        return new ProjectAuthority(projects, memberships, visibility, workCapabilities, time);
    }
}
