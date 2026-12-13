package org.las.log.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.identity.session.SecurityStateProperties;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Real profile owner writes and current delegated-resource history; no synthetic profile audit
 * rows.
 */
class ProjectProfileHistoryIntegrationTest extends ProjectProfileFixture {
    @Autowired ProjectAuditMapper auditMapper;
    @Autowired ProjectAccountLifecycleMapper accounts;
    ProjectAuditService history;

    @BeforeEach
    void historyConsumer() {
        var keys =
                new SecurityStateProperties(
                        true,
                        "fixture",
                        Map.of("fixture", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="));
        history =
                new ProjectAuditService(
                        auditMapper,
                        projects,
                        entry,
                        facts,
                        sessions,
                        access,
                        time,
                        new ProtectedCursor(keys, time),
                        new ProjectAccountLifecycle(accounts, transactions),
                        ISSUER);
    }

    @Test
    void onlyCurrentProfileAdministratorReadsExactManagedProfileHistoryWithoutGeneralAudit() {
        UUID project =
                service.create(
                                owner,
                                "Original profile",
                                "Original summary",
                                true,
                                key(),
                                "create-history-project")
                        .projectId();
        UUID assignment = delegateProfile(project);
        var current = queries.governance(owner, project);
        service.update(
                other,
                project,
                "Delegated replacement",
                "Never copied to retained history",
                new ProjectProfileService.Guard(
                        Long.parseLong(current.managementVersion()),
                        Long.parseLong(current.ownerSetVersion()),
                        true),
                new ResourceVersion(Long.parseLong(current.managementVersion())).etag(),
                key(),
                "delegated-profile-change");
        var events = history.history(other, project, "PROFILE", project, 20, null).items();
        assertThat(events)
                .extracting(ProjectAuditService.Event::action)
                .containsExactly("PROJECT_PROFILE_CHANGED");
        assertThat(events.getFirst().targetId()).isEqualTo(project);
        assertThat(events.getFirst().actor().principalId()).isEqualTo(id(other));
        assertThat(events.getFirst().reason()).isNull();
        String projected =
                tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(events);
        assertThat(projected)
                .doesNotContain(
                        "Original profile",
                        "Original summary",
                        "Delegated replacement",
                        "Never copied to retained history");
        code(() -> history.audit(other, project, 20, null), ApiErrorCode.RESOURCE_NOT_FOUND);
        UUID foreign =
                service.create(owner, "Different project", null, true, key(), "foreign-profile")
                        .projectId();
        code(
                () -> history.history(other, project, "PROFILE", foreign, 20, null),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        code(
                () -> history.history(other, foreign, "PROFILE", foreign, 20, null),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        jdbc.sql(
                        "UPDATE laslog.project_administrator_assignments SET ended_at=:at,revision=revision+1 WHERE assignment_id=:id")
                .param("at", at.atOffset(ZoneOffset.UTC))
                .param("id", assignment)
                .update();
        code(
                () -> history.history(other, project, "PROFILE", project, 20, null),
                ApiErrorCode.RESOURCE_NOT_FOUND);
        assertThat(history.history(owner, project, "PROFILE", project, 20, null).items())
                .extracting(ProjectAuditService.Event::action)
                .containsExactly("PROJECT_PROFILE_CHANGED");
    }

    @Test
    void profileHistoryNeverFallsBackToMemberOrRoleAssignmentManagement() {
        UUID project =
                service.create(owner, "Scoped profile", null, true, key(), "profile-scope")
                        .projectId();
        delegateProfile(project);
        var g = queries.governance(owner, project);
        service.update(
                owner,
                project,
                "Changed profile",
                null,
                new ProjectProfileService.Guard(
                        Long.parseLong(g.managementVersion()),
                        Long.parseLong(g.ownerSetVersion()),
                        true),
                new ResourceVersion(Long.parseLong(g.managementVersion())).etag(),
                key(),
                "owner-profile-change");
        jdbc.sql(
                        "DELETE FROM laslog.project_administrator_capabilities WHERE project_id=:p AND capability='project.profile.update'")
                .param("p", project)
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_capabilities(project_id,capability) VALUES(:p,'project.member.manage'),(:p,'project.role_assignment.manage')")
                .param("p", project)
                .update();
        code(
                () -> history.history(other, project, "PROFILE", project, 20, null),
                ApiErrorCode.RESOURCE_NOT_FOUND);
    }

    UUID delegateProfile(UUID project) {
        jdbc.sql(
                        "INSERT INTO laslog.project_memberships(membership_id,project_id,principal_id,joined_at) VALUES(:id,:p,:u,:at)")
                .param("id", UUID.randomUUID())
                .param("p", project)
                .param("u", id(other))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_capabilities(project_id,capability) VALUES(:p,'project.profile.update')")
                .param("p", project)
                .update();
        UUID assignment = UUID.randomUUID();
        jdbc.sql(
                        "INSERT INTO laslog.project_administrator_assignments(assignment_id,project_id,principal_id,created_at) VALUES(:id,:p,:u,:at)")
                .param("id", assignment)
                .param("p", project)
                .param("u", id(other))
                .param("at", at.atOffset(ZoneOffset.UTC))
                .update();
        return assignment;
    }
}
