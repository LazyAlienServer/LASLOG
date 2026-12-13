package org.las.log.project;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectRoleMapper {
    record Role(
            UUID roleId,
            UUID projectId,
            String name,
            boolean administratorAssignable,
            boolean retired,
            long revision) {}

    record Assignment(
            UUID assignmentId,
            UUID projectId,
            UUID principalId,
            UUID roleId,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt,
            long revision) {}

    record RoleCapability(UUID roleId, String capability) {}

    Role role(@Param("project") UUID project, @Param("id") UUID id);

    List<Role> roles(
            @Param("project") UUID project,
            @Param("delegated") boolean delegated,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<String> capabilities(@Param("project") UUID project, @Param("role") UUID role);

    List<RoleCapability> pageCapabilities(
            @Param("project") UUID project, @Param("ids") List<UUID> ids);

    int insertRole(Role row);

    int updateRole(Role row);

    int capabilityCount(@Param("project") UUID project, @Param("role") UUID role);

    int clearCapabilities(@Param("project") UUID project, @Param("role") UUID role);

    int insertCapabilities(
            @Param("project") UUID project,
            @Param("role") UUID role,
            @Param("capabilities") List<String> capabilities);

    boolean delegated(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    boolean member(@Param("project") UUID project, @Param("principal") UUID principal);

    boolean privileged(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    List<ProjectRoleAssignmentTarget> assignmentTargets(
            @Param("project") UUID project,
            @Param("issuer") String issuer,
            @Param("delegated") boolean delegated,
            @Param("caller") UUID caller,
            @Param("at") Instant at,
            @Param("search") org.las.log.authorization.CandidateSearch search,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<ProjectRoleAssignmentRow> assignmentSummaries(
            @Param("project") UUID project,
            @Param("administrator") boolean administrator,
            @Param("delegated") boolean delegated,
            @Param("caller") UUID caller,
            @Param("at") Instant at,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    Assignment assignment(
            @Param("project") UUID project,
            @Param("id") UUID id,
            @Param("administrator") boolean administrator);

    Assignment effectiveAssignment(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("role") UUID role,
            @Param("administrator") boolean administrator,
            @Param("at") Instant at);

    int insertAssignment(
            @Param("row") Assignment row, @Param("administrator") boolean administrator);

    int updateAssignment(
            @Param("row") Assignment row,
            @Param("administrator") boolean administrator,
            @Param("expires") Instant expires,
            @Param("ended") Instant ended);

    List<Assignment> roleAssignments(
            @Param("project") UUID project, @Param("role") UUID role, @Param("at") Instant at);
}
