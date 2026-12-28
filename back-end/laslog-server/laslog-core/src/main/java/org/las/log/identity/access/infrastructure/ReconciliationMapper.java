package org.las.log.identity.access.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReconciliationMapper {
    record Source(UUID subject, boolean active) {}

    record DueSource(UUID subject, boolean active, Instant due) {}

    record Task(
            String issuer,
            UUID subject,
            boolean active,
            String state,
            Instant nextAt,
            UUID leaseId,
            Instant leaseUntil,
            UUID leaseGeneration,
            int failures) {}

    record Totals(
            long active,
            long inactive,
            long dueActive,
            long dueInactive,
            long leased,
            long terminal,
            long stopped,
            long overdueActive,
            long overdueInactive,
            long unavailable,
            long budgetDeferred,
            Instant lastDiscoveredAt,
            boolean capacityExceeded,
            boolean epochBlocked,
            boolean rateLimited) {}

    int ensureWorker(@Param("issuer") String issuer, @Param("generation") UUID generation);

    UUID lockWorker(@Param("issuer") String issuer);

    UUID shareWorker(@Param("issuer") String issuer);

    int restart(
            @Param("issuer") String issuer,
            @Param("generation") UUID generation,
            @Param("time") Instant time);

    int generation(@Param("issuer") String issuer, @Param("generation") UUID generation);

    List<Source> sources(
            @Param("issuer") String issuer, @Param("time") Instant time, @Param("limit") int limit);

    int upsertSources(
            @Param("issuer") String issuer,
            @Param("sources") List<DueSource> sources,
            @Param("time") Instant time);

    int stopAbsent(@Param("issuer") String issuer, @Param("seen") Instant seen);

    int discovered(
            @Param("issuer") String issuer,
            @Param("time") Instant time,
            @Param("exceeded") boolean exceeded);

    Task lockDue(
            @Param("issuer") String issuer,
            @Param("active") boolean active,
            @Param("time") Instant time);

    int claim(
            @Param("issuer") String issuer,
            @Param("subject") UUID subject,
            @Param("lease") UUID lease,
            @Param("generation") UUID generation,
            @Param("until") Instant until);

    Task lock(@Param("issuer") String issuer, @Param("subject") UUID subject);

    int finish(
            @Param("issuer") String issuer,
            @Param("subject") UUID subject,
            @Param("state") String state,
            @Param("due") Instant due,
            @Param("started") Instant started,
            @Param("time") Instant time,
            @Param("query") UUID query,
            @Param("outcome") String outcome);

    int failed(
            @Param("issuer") String issuer,
            @Param("subject") UUID subject,
            @Param("due") Instant due,
            @Param("failures") int failures,
            @Param("outcome") String outcome);

    Totals totals(@Param("issuer") String issuer, @Param("time") Instant time);

    record WorkerEvidence(
            Instant lastDiscoveredAt,
            boolean capacityExceeded,
            boolean epochBlocked,
            boolean rateLimited) {}

    WorkerEvidence evidence(
            @Param("issuer") String issuer,
            @Param("generation") UUID generation,
            @Param("time") Instant time);
}
