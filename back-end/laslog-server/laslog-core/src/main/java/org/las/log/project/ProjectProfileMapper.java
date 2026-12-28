package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectProfileMapper {
    record Restriction(boolean imposed, Instant until) {}

    Restriction restriction(@Param("principal") UUID principal);

    int create(
            @Param("project") UUID project,
            @Param("name") String name,
            @Param("summary") String summary,
            @Param("type") String type,
            @Param("status") String status,
            @Param("at") Instant at);

    int firstOwner(
            @Param("project") UUID project,
            @Param("principal") UUID principal,
            @Param("at") Instant at);

    int update(
            @Param("project") UUID project,
            @Param("name") String name,
            @Param("summary") String summary,
            @Param("version") long version,
            @Param("at") Instant at);

    record Term(
            UUID assignmentId,
            long revision,
            UUID membershipId,
            Instant startsAt,
            Instant expiresAt,
            boolean locallyEligible) {}

    List<Term> affectedTerms(@Param("project") UUID project, @Param("at") Instant at);

    boolean suppressed(@Param("project") UUID project);

    int businessState(
            @Param("project") UUID project,
            @Param("type") String type,
            @Param("previous") String previous,
            @Param("status") String status,
            @Param("version") long version,
            @Param("at") Instant at);

    record StateAudit(
            UUID event,
            UUID project,
            UUID actor,
            String action,
            String note,
            String type,
            String previous,
            String status,
            String impact,
            Boolean acknowledged,
            Instant at,
            Instant until) {}

    int stateAudit(StateAudit audit);
}
