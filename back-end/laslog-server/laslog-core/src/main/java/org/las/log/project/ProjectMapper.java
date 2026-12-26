package org.las.log.project;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectMapper {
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

    List<ProjectQueryService.GovernanceRow> platformList(
            @Param("principal") UUID principal,
            @Param("issuer") String issuer,
            @Param("filter") ProjectQueryService.GovernanceFilter filter,
            @Param("at") Instant at,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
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

    List<ProjectMember> members(
            @Param("id") UUID id, @Param("after") UUID after, @Param("limit") int limit);
}
