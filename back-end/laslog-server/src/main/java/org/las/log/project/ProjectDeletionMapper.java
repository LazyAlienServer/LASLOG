package org.las.log.project;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;
import org.las.log.platform.deletion.SuppressionLedger;

@Mapper
public interface ProjectDeletionMapper {
    record Request(UUID requestId,UUID projectId,UUID actorId,Instant requestedAt,Instant dueAt,String state,long revision,UUID executionId,UUID auditId,Instant irreversibleAt) { }
    Request latest(@Param("project") UUID project);
    ProjectDeletionService.Tombstone tombstone(@Param("project") UUID project);
    Request next(@Param("at") Instant at);
    int insert(Request request);
    int state(@Param("id") UUID id,@Param("from") String from,@Param("state") String state);
    int begin(@Param("id") UUID id,@Param("execution") UUID execution,@Param("audit") UUID audit,@Param("at") Instant at);
    int barrier(@Param("project") UUID project,@Param("at") Instant at);
    int attempt(@Param("id") UUID id);
    int root(@Param("root") SuppressionLedger.Root root,@Param("ledger") UUID ledger);
    boolean rootMatches(@Param("root") SuppressionLedger.Root root,@Param("ledger") UUID ledger);
    int systemAudit(@Param("root") SuppressionLedger.Root root,@Param("issuer") String issuer,@Param("until") Instant until);
    boolean auditMatches(@Param("root") SuppressionLedger.Root root);
    boolean notificationMatches(@Param("root") SuppressionLedger.Root root,@Param("recipient") UUID recipient);
    int purge(@Param("project") UUID project);
}
