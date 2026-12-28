package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.*;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.BusinessIds;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Casts, replaces or withdraws a caller's current ballot in one owner transaction. */
public final class PollBallotCommands {
    private final ContentAccess access;
    private final PollAuthority authority;
    private final PollMapper polls;
    private final TimeAuthority time;
    private final ContentCommandAudit audit;
    private final PollOperations operations;

    public PollBallotCommands(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            TimeAuthority time,
            ContentCommandAudit audit,
            PollOperations operations) {
        this.access = access;
        this.authority = authority;
        this.polls = polls;
        this.time = time;
        this.audit = audit;
        this.operations = operations;
    }

    public PollOperations.Receipt vote(
            EntryActor actor,
            UUID id,
            List<UUID> choices,
            boolean abstention,
            boolean withdraw,
            boolean confirmed,
            String key,
            String request) {
        String action = withdraw ? "POLL_BALLOT_WITHDRAWN" : "POLL_BALLOT_SUBMITTED";
        return audit.mutation(
                actor,
                id,
                action,
                request,
                () -> {
                    confirmed(confirmed);
                    if (choices == null
                            || choices.stream().anyMatch(Objects::isNull)
                            || new HashSet<>(choices).size() != choices.size()) invalid();
                    return access.withContentReader(
                            actor,
                            !withdraw,
                            c -> {
                                authority.read(c.caller(), id);
                                String fingerprint =
                                        hash("BALLOT", id, choices, abstention, withdraw);
                                var prior = operations.replay(c, key, fingerprint);
                                if (prior != null) return prior;
                                var row = polls.lock(id);
                                if (row == null || !authority.state(row).equals("OPEN"))
                                    throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                authority.vote(c.caller(), row);
                                var old = polls.current(id, c.caller().id());
                                Instant at = operations.now();
                                if (withdraw) {
                                    if (old == null)
                                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                                    required(polls.end(old.ballotId(), "WITHDRAWN", at));
                                } else {
                                    cast(row, c.caller().id(), old, choices, abstention, at);
                                }
                                authority.vote(c.caller(), row);
                                if (row.deadline() != null) time.before(row.deadline());
                                return operations.saved(
                                        c,
                                        operations.record(c, row, action, null, request),
                                        key,
                                        fingerprint);
                            });
                });
    }

    private void cast(
            PollMapper.Row poll,
            UUID principal,
            PollMapper.Ballot old,
            List<UUID> choices,
            boolean abstention,
            Instant at) {
        if (abstention
                ? !poll.abstention() || !choices.isEmpty()
                : choices.isEmpty() || choices.size() > poll.maxSelections()) invalid();
        UUID id = poll.pollId();
        var allowed = new HashSet<UUID>();
        for (var option : polls.options(id)) allowed.add(option.optionId());
        if (!allowed.containsAll(choices)) invalid();
        if (old != null) required(polls.end(old.ballotId(), "SUPERSEDED", at));
        UUID ballot = BusinessIds.at(at);
        required(
                polls.ballot(
                        new PollMapper.Ballot(
                                ballot,
                                id,
                                principal,
                                "CURRENT",
                                abstention,
                                at,
                                null,
                                null,
                                null)));
        for (UUID choice : choices) required(polls.choose(ballot, id, choice));
    }
}
