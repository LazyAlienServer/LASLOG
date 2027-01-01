package org.las.log.poll;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;
import org.las.log.authorization.AuthorizationSubjects.Facts;
import org.las.log.bulletin.BulletinQuery;

@Mapper
public interface PollMapper {
    record Row(
            UUID pollId,
            String scopeKind,
            UUID serverId,
            UUID projectId,
            String title,
            String description,
            String state,
            boolean archived,
            boolean everOpened,
            long version,
            String privacy,
            String selectionMode,
            int maxSelections,
            boolean abstention,
            String resultVisibility,
            String outcomeType,
            Long quorum,
            Long ratioNumerator,
            Long ratioDenominator,
            boolean visitorAdmission,
            boolean visitorVoting,
            Instant deadline,
            Instant openedAt,
            Instant closedAt,
            Instant cancelledAt,
            String cancellationReason,
            UUID cancelledBy,
            Instant createdAt,
            Instant updatedAt,
            boolean notifyEligible)
            implements Audience, VisitorEligibility {
        Row withDescription(String body) {
            if (Objects.equals(description, body)) return this;
            return new Row(
                    pollId,
                    scopeKind,
                    serverId,
                    projectId,
                    title,
                    body,
                    state,
                    archived,
                    everOpened,
                    version,
                    privacy,
                    selectionMode,
                    maxSelections,
                    abstention,
                    resultVisibility,
                    outcomeType,
                    quorum,
                    ratioNumerator,
                    ratioDenominator,
                    visitorAdmission,
                    visitorVoting,
                    deadline,
                    openedAt,
                    closedAt,
                    cancelledAt,
                    cancellationReason,
                    cancelledBy,
                    createdAt,
                    updatedAt,
                    notifyEligible);
        }
    }

    sealed interface VisitorEligibility permits Row, VisitorScope {
        UUID pollId();

        UUID projectId();

        String state();

        boolean archived();

        long version();

        boolean visitorVoting();

        Instant deadline();
    }

    record VisitorScope(
            UUID pollId,
            UUID serverId,
            UUID projectId,
            String state,
            boolean archived,
            long version,
            boolean visitorAdmission,
            boolean visitorVoting,
            Instant deadline)
            implements VisitorEligibility {}

    record Option(UUID optionId, String label, int position) {}

    record PageOption(
            UUID pollId, UUID optionId, String label, Integer position, boolean referenceContent) {}

    List<PageOption> pageOptions(@Param("rows") List<Row> rows);

    List<PollCenter.Row> center(
            @Param("caller") Facts caller,
            @Param("query") BulletinQuery query,
            @Param("offset") long offset,
            @Param("manageable") boolean manageable,
            @Param("at") Instant at);

    List<UUID> pinCenterPage(@Param("ids") List<UUID> ids);

    record Ballot(
            UUID ballotId,
            UUID pollId,
            UUID principalId,
            String state,
            boolean abstention,
            Instant acceptedAt,
            Instant endedAt,
            Instant historyUntil,
            Instant associationUntil) {}

    record Count(UUID optionId, long total) {}

    record Person(
            UUID principalId,
            String attributionKind,
            String displayName,
            String handle,
            boolean hasAvatar) {}

    List<Person> people(@Param("ids") List<UUID> ids);

    List<Choice> choicePage(@Param("ballots") List<UUID> ballots);

    record Choice(UUID ballotId, UUID optionId) {}

    record Key(UUID operationId, String fingerprint, Instant replayUntil) {}

    record Operation(
            UUID operationId,
            UUID actorId,
            UUID pollId,
            String action,
            String outcome,
            Long version,
            Instant acceptedAt,
            Instant retainUntil) {}

    @Select(
            "SELECT pg_advisory_xact_lock(hashtextextended('POLL_KEY:'||CAST(#{actor} AS text)||':'||#{key},0)) IS NOT NULL")
    boolean keyLock(@Param("actor") UUID actor, @Param("key") String key);

    Key key(@Param("actor") UUID actor, @Param("key") String key);

    Operation operation(@Param("id") UUID id, @Param("actor") UUID actor);

    @Insert(
            "INSERT INTO laslog.poll_operations VALUES(#{operationId},#{actorId},#{pollId},#{action},#{outcome},#{version},#{acceptedAt},#{retainUntil})")
    int operationInsert(Operation operation);

    @Insert(
            "INSERT INTO laslog.poll_operation_keys VALUES(#{actor},#{key},#{operation},#{fingerprint},#{at}+interval '86400 seconds')")
    int keyInsert(
            @Param("actor") UUID actor,
            @Param("key") String key,
            @Param("operation") UUID operation,
            @Param("fingerprint") String fingerprint,
            @Param("at") Instant at);

    @Select("SELECT laslog.anchor_poll_ballots(#{id})")
    int anchor(@Param("id") UUID id);

    Row find(@Param("id") UUID id);

    VisitorScope visitorScope(@Param("id") UUID id);

    Row lock(@Param("id") UUID id);

    int insert(Row row);

    int update(Row row);

    int materializeDeadline(@Param("id") UUID id, @Param("version") long version);

    List<Option> options(@Param("id") UUID id);

    int option(
            @Param("poll") UUID poll,
            @Param("option") UUID option,
            @Param("label") String label,
            @Param("position") int position);

    Ballot current(@Param("poll") UUID poll, @Param("principal") UUID principal);

    Set<UUID> currentPollIds(@Param("principal") UUID principal, @Param("ids") List<UUID> ids);

    int ballot(Ballot ballot);

    int end(@Param("id") UUID id, @Param("state") String state, @Param("at") Instant at);

    int choose(
            @Param("ballot") UUID ballot, @Param("poll") UUID poll, @Param("option") UUID option);

    List<UUID> choices(@Param("ballot") UUID ballot);

    List<Count> totals(@Param("poll") UUID poll);

    long participation(@Param("poll") UUID poll);

    int audit(
            @Param("event") UUID event,
            @Param("poll") UUID poll,
            @Param("actor") UUID actor,
            @Param("action") String action,
            @Param("reason") String reason,
            @Param("at") Instant at,
            @Param("until") Instant until);

    List<UUID> participants(
            @Param("poll") UUID poll, @Param("after") UUID after, @Param("limit") int limit);

    List<UUID> due(@Param("at") Instant at, @Param("limit") int limit);

    List<Row> list(
            @Param("scopeKind") String scopeKind,
            @Param("scopeId") UUID scopeId,
            @Param("archived") boolean archived,
            @Param("after") UUID after,
            @Param("limit") int limit);

    List<Row> openForServer(
            @Param("server") UUID server,
            @Param("member") boolean member,
            @Param("at") Instant at,
            @Param("limit") int limit);

    List<Ballot> named(
            @Param("poll") UUID poll, @Param("after") UUID after, @Param("limit") int limit);

    int saveDraft(Row row);

    int clearOptions(@Param("id") UUID id);

    @Select("SELECT laslog.delete_poll_draft(#{id})")
    int deleteDraft(@Param("id") UUID id);

    @Insert(
            "INSERT INTO laslog.platform_audit_events(event_id,actor_kind,actor_issuer,actor_subject,action,target_id,outcome,reason,request_id,occurred_at,retain_until) VALUES(#{event},'SYSTEM','SYSTEM',NULL,'POLL_DEADLINE_CLOSED',#{poll},'SUCCEEDED','DEADLINE_REACHED','poll-deadline-maintenance',#{at},#{until})")
    int systemCloseAudit(
            @Param("event") UUID event,
            @Param("poll") UUID poll,
            @Param("at") Instant at,
            @Param("until") Instant until);

    Ballot currentRetained(
            @Param("poll") UUID poll, @Param("principal") UUID principal, @Param("at") Instant at);

    List<PendingDecision> pendingDecisions(
            @Param("at") Instant at, @Param("after") UUID after, @Param("limit") int limit);

    List<Row> pendingPageRows(@Param("rows") List<PendingDecision> rows);

    record PendingDecision(
            UUID pollId,
            String scopeKind,
            UUID serverId,
            UUID projectId,
            boolean visitorAdmission,
            boolean visitorVoting,
            long version)
            implements Audience {}

    interface Audience {
        UUID pollId();

        String scopeKind();

        UUID serverId();

        UUID projectId();

        boolean visitorAdmission();

        boolean visitorVoting();
    }

    record PendingAction(
            UUID pollId,
            String scopeKind,
            UUID serverId,
            UUID projectId,
            boolean visitorAdmission,
            boolean visitorVoting,
            String title,
            Instant openedAt,
            Instant deadline,
            long version)
            implements Audience {}

    List<PendingAction> pendingActions(
            @Param("principal") UUID principal,
            @Param("at") Instant at,
            @Param("after") UUID after,
            @Param("limit") int limit);
}
