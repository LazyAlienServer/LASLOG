package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.authorization.CandidateSearch;

@Mapper
public interface ProjectRosterMapper {
    record Row(
            UUID principalId,
            Integer rank,
            String displayName,
            String handle,
            Boolean avatar,
            Instant joinedAt,
            long owners,
            long administrators,
            long members,
            Instant termDeadline) {}

    record TaskCounts(UUID principalId, long assigned, long completed) {}

    record InviteeLabel(String kind, String displayName, String handle) {}

    List<Row> page(
            @Param("project") UUID project,
            @Param("at") Instant at,
            @Param("search") CandidateSearch search,
            @Param("role") Integer role,
            @Param("lastRank") Integer lastRank,
            @Param("lastId") UUID lastId,
            @Param("limit") int limit);

    List<TaskCounts> taskCounts(
            @Param("project") UUID project, @Param("participants") List<UUID> participants);

    long activeCount(@Param("project") UUID project);

    List<InviteeLabel> inviteeLabels(
            @Param("project") UUID project, @Param("inviter") UUID inviter);
}
