package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ProjectTaskAlertMapper {
    record Row(
            long total,
            long dueSoon,
            long overdue,
            Instant validUntil,
            UUID projectId,
            UUID taskId,
            String title,
            String projectName,
            String state,
            Instant deadline,
            int bucket,
            boolean hasUnfinishedPrerequisite) {}

    record Candidate(UUID projectId, UUID taskId, UUID recipient, Instant deadline, int phase) {}

    record Issue(Candidate source, UUID event, String kind) {}

    List<Row> summary(
            @Param("principal") UUID principal,
            @Param("platformMember") boolean platformMember,
            @Param("at") Instant at,
            @Param("tomorrow") Instant tomorrow);

    List<Candidate> candidates(@Param("at") Instant at, @Param("limit") int limit);

    int record(@Param("issues") List<Issue> issues);

    int systemAudit(
            @Param("issues") List<Issue> issues,
            @Param("issuer") String issuer,
            @Param("at") Instant at,
            @Param("retainUntil") Instant retainUntil);
}
