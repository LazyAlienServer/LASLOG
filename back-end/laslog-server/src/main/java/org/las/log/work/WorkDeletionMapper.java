package org.las.log.work;
import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;
import org.las.log.platform.deletion.SuppressionLedger.Root;
@Mapper
public interface WorkDeletionMapper {
 record Request(UUID requestId,UUID workId,String ownerType,UUID actorId,Instant requestedAt,Instant dueAt,String state,long revision,String previousState,String previousVisibility,UUID executionId,UUID auditId,Instant irreversibleAt) { }
 record Execution(UUID workId,String ownerType,UUID executionId,UUID auditId,Instant irreversibleAt,long attemptOrder) { }
 record Principal(UUID principalId,Instant deletedAt,UUID auditId,UUID executionId,Instant claimedAt,boolean completed,long attemptOrder) { }
 Request current(@Param("work") UUID work);Request next(@Param("at") Instant at);
 Execution nextExecution();Execution execution(@Param("work") UUID work);
 int insert(Request row);int state(@Param("id") UUID id,@Param("state") String state);
 int begin(@Param("request") UUID request,@Param("execution") UUID execution,@Param("audit") UUID audit,@Param("at") Instant at);
 int executionInsert(Execution row);int attempt(@Param("work") UUID work);
 int root(@Param("root") Root root,@Param("ledger") UUID ledger);boolean rootMatches(@Param("root") Root root,@Param("ledger") UUID ledger);
 int systemAudit(@Param("root") Root root,@Param("issuer") String issuer,@Param("until") Instant until);boolean auditMatches(@Param("root") Root root);
 boolean notificationMatches(@Param("root") Root root,@Param("recipient") UUID recipient);
 int purgeWork(@Param("work") UUID work);int purgeDraft(@Param("work") UUID work);int purgePersonal(@Param("principal") UUID principal);
 int enqueue();Principal nextPrincipal();int claimPrincipal(@Param("id") UUID id,@Param("at") Instant at);int attemptPrincipal(@Param("id") UUID id);int finishPrincipal(@Param("id") UUID id);
 boolean tombstone(@Param("work") UUID work);
}
