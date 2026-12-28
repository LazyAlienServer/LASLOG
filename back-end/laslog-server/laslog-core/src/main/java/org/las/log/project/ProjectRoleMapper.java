package org.las.log.project;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;
import org.las.log.authorization.CandidateSearch;

@Mapper
public interface ProjectRoleMapper {
    record Assignment(
            UUID assignmentId,
            UUID projectId,
            UUID principalId,
            Instant createdAt,
            Instant expiresAt,
            Instant endedAt,
            long revision) {}

    boolean member(@Param("project") UUID project, @Param("principal") UUID principal);

    List<ProjectRoleAssignmentTarget> assignmentTargets(
            @Param("project") UUID project,
            @Param("issuer") String issuer,
            @Param("search") CandidateSearch search,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<ProjectRoleAssignmentRow> assignmentSummaries(
            @Param("project") UUID project,
            @Param("lastTime") Instant lastTime,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    Assignment assignment(@Param("project") UUID project, @Param("id") UUID id);

    Assignment effectiveAssignment(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    int insertAssignment(Assignment row);

    int updateAssignment(
            @Param("row") Assignment row,
            @Param("expires") Instant expires,
            @Param("ended") Instant ended);
}
