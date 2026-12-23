package org.las.log.project;

import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.*;
import org.las.log.identity.session.SessionTokenCustody;
import org.las.log.platform.BrowserGate;
import org.las.log.platform.PlatformJournal;
import org.las.log.time.TimeAuthority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "laslog.onboarding", name = "enabled", havingValue = "true")
@Import(ProjectRoleController.class)
public class ProjectRoleRuntimeConfiguration {
    @Bean
    ProjectRoleAccess projectRoleAccess(
            ProjectRoleMapper roles,
            ProjectMapper projects,
            ProjectMembershipMapper memberships,
            BrowserGate entry,
            AuthorizationSubjects facts,
            SessionTokenCustody sessions,
            SsoAccessObservationService access,
            TimeAuthority time,
            SsoAccessProperties query) {
        return new ProjectRoleAccess(
                roles, projects, memberships, entry, facts, sessions, access, time, query.issuer());
    }

    @Bean
    ProjectRoleQueries projectRoleQueries(
            ProjectRoleMapper roles,
            ProjectRoleAccess authority,
            ProtectedCursor cursors,
            SsoAccessProperties sso) {
        return new ProjectRoleQueries(roles, authority, cursors, sso.issuer());
    }

    @Bean
    ProjectRoleService projectRoles(
            ProjectRoleMapper roles,
            ProjectMembershipMapper memberships,
            PlatformJournal journal,
            AuthorizationSubjects facts,
            ProjectRoleAccess authority,
            TimeAuthority time) {
        return new ProjectRoleService(roles, memberships, journal, facts, authority, time);
    }
}
