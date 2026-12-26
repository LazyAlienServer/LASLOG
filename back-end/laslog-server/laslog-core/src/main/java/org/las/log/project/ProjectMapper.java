package org.las.log.project;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectMapper {
    record SearchRow(
            UUID projectId,
            String name,
            String summary,
            String projectType,
            String businessStatus,
            String lifecycle,
            Instant updatedAt,
            int rank,
            Instant authorityUntil) {}

    record SearchPoint(int rank, Instant at, UUID id) {}

    List<SearchRow> search(
            @Param("principal") UUID principal,
            @Param("platformMember") boolean member,
            @Param("platformAdmin") boolean admin,
            @Param("at") Instant at,
            @Param("search") org.las.log.api.text.SearchTerms search,
            @Param("point") SearchPoint point,
            @Param("limit") int limit);

    List<UUID> pinSearch(@Param("ids") List<UUID> ids);

    record Row(
            UUID projectId,
            String lifecycle,
            String visibility,
            boolean visitorAdmission,
            long managementVersion,
            long ownerSetVersion,
            boolean suspensionImposed,
            Instant suspensionUntil,
            Instant createdAt,
            String archiveReason,
            String name,
            String summary,
            String projectType,
            String businessStatus,
            boolean deletionExecuting) {}

    record Access(
            UUID projectId,
            Row project,
            boolean owner,
            boolean member,
            boolean administrator,
            boolean memberManage,
            boolean readable,
            boolean suspended,
            Instant authorityUntil,
            boolean profileUpdate) {
        public boolean dailyManager() {
            return member && (owner || administrator);
        }

        boolean businessStatusManager() {
            return project.projectType() != null && dailyManager();
        }
    }

    Access access(
            @Param("id") UUID id,
            @Param("principal") UUID principal,
            @Param("platformMember") boolean platformMember,
            @Param("platformAdmin") boolean platformAdmin,
            @Param("at") Instant at);

    long governanceCount();

    List<Access> list(
            @Param("principal") UUID principal,
            @Param("platformMember") boolean platformMember,
            @Param("platformAdmin") boolean platformAdmin,
            @Param("relationship") String relationship,
            @Param("type") String type,
            @Param("status") String status,
            @Param("lifecycle") String lifecycle,
            @Param("search") String search,
            @Param("at") Instant at,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    record ManageableProject(UUID projectId, Instant authorityUntil) {}

    List<ManageableProject> manageableProjects(
            @Param("principal") UUID principal,
            @Param("platformMember") boolean platformMember,
            @Param("platformAdmin") boolean platformAdmin,
            @Param("at") Instant at,
            @Param("limit") int limit);

    List<ProjectQueryService.GovernanceRow> platformList(
            @Param("principal") UUID principal,
            @Param("issuer") String issuer,
            @Param("filter") ProjectQueryService.GovernanceFilter filter,
            @Param("at") Instant at,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    List<Access> referenceTargets(
            @Param("ids") Set<UUID> ids,
            @Param("principal") UUID principal,
            @Param("platformMember") boolean platformMember,
            @Param("platformAdmin") boolean platformAdmin,
            @Param("at") Instant at);

    List<Access> referenceSources(
            @Param("target") org.las.log.reference.ReferenceKey target,
            @Param("principal") UUID principal,
            @Param("platformMember") boolean platformMember,
            @Param("platformAdmin") boolean platformAdmin,
            @Param("at") Instant at,
            @Param("after") UUID after,
            @Param("limit") int limit);

    record Display(UUID projectId, String derivedSummary) {}

    @Select(
            """
        <script>SELECT p.project_id,d.derived_summary FROM laslog.projects p
        LEFT JOIN laslog.project_presentations d USING(project_id)
        WHERE p.project_id IN <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        </script>
        """)
    List<Display> display(@Param("ids") List<UUID> projects);

    record WorkspaceRow(
            UUID projectId,
            String name,
            String lifecycle,
            String projectType,
            String businessStatus,
            String relationship,
            Instant activityAt,
            Instant authorityUntil) {}

    List<WorkspaceRow> workspace(@Param("principal") UUID principal, @Param("at") Instant at);

    List<UUID> lockWorkspaceProjects(@Param("ids") List<UUID> projects);

    record WorkspaceCover(UUID projectId, UUID imageId) {}

    List<WorkspaceCover> workspaceCovers(@Param("ids") List<UUID> projects);

    record PersonFilter(String lifecycle, String type, String status, String relationship) {}

    record PersonTotals(long projects, long postLikes, Instant authorityUntil) {}

    PersonTotals personTotals(
            @Param("principal") UUID viewer,
            @Param("person") UUID person,
            @Param("platformAdmin") boolean platformReviewer,
            @Param("includePosts") boolean posts,
            @Param("at") Instant at);

    List<WorkspaceRow> personProjects(
            @Param("principal") UUID viewer,
            @Param("person") UUID person,
            @Param("platformAdmin") boolean platformReviewer,
            @Param("filter") PersonFilter filter,
            @Param("at") Instant at,
            @Param("afterLifecycle") String afterLifecycle,
            @Param("after") Instant after,
            @Param("afterId") UUID afterId,
            @Param("limit") int limit);

    List<ProjectMember> members(
            @Param("id") UUID id, @Param("after") UUID after, @Param("limit") int limit);
}
