package org.las.log.poll;

import static org.las.log.api.ContentCommandChecks.missing;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.api.PageParameters;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.authorization.ContentAccess;
import org.las.log.platform.entry.EntryActor;
import org.las.log.time.TimeAuthority;

/** Ballot disclosure and results use the poll owner's current scope and deadline checks. */
public final class PollBallotQueries {
    public record OwnBallot(
            UUID ballotId, boolean abstention, List<UUID> optionIds, Instant acceptedAt) {}

    public record NamedBallot(
            UUID principalId,
            String attributionKind,
            boolean abstention,
            List<UUID> optionIds,
            String displayName,
            String handle,
            boolean hasAvatar) {}

    private final ContentAccess access;
    private final PollAuthority authority;
    private final PollMapper polls;
    private final PollResults results;
    private final ProtectedCursor cursorCodec;
    private final TimeAuthority time;

    public PollBallotQueries(
            ContentAccess access,
            PollAuthority authority,
            PollMapper polls,
            PollResults results,
            ProtectedCursor cursorCodec,
            TimeAuthority time) {
        this.access = access;
        this.authority = authority;
        this.polls = polls;
        this.results = results;
        this.cursorCodec = cursorCodec;
        this.time = time;
    }

    public byte[] avatar(
            EntryActor actor,
            UUID pollId,
            UUID principalId,
            String issuer,
            org.las.log.platform.profile.AvatarBudget.Lease lease,
            java.util.function.Function<UUID, byte[]> readThumb) {
        return access.withAvatarCaller(
                actor,
                lease,
                c -> {
                    if (!c.actor().issuer().equals(issuer)) missing();
                    authority.read(c.caller(), pollId);
                    var current = polls.lock(pollId);
                    if (current == null
                            || !current.privacy().equals("NAMED")
                            || !authority.state(current).equals("CLOSED")) missing();
                    authority.read(c.caller(), pollId);
                    return readThumb.apply(principalId);
                });
    }

    public OwnBallot ownBallot(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                false,
                c -> {
                    var row = authority.read(c.caller(), id);
                    var ballot =
                            polls.currentRetained(
                                    id,
                                    c.caller().id(),
                                    time.instant().truncatedTo(ChronoUnit.MICROS));
                    if (ballot == null || row.state().equals("CANCELLED")) missing();
                    if (ballot.associationUntil() != null) time.before(ballot.associationUntil());
                    return new OwnBallot(
                            ballot.ballotId(),
                            ballot.abstention(),
                            List.copyOf(polls.choices(ballot.ballotId())),
                            ballot.acceptedAt());
                });
    }

    public PollResults.Result results(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    authority.read(c.caller(), id);
                    var row = polls.lock(id);
                    if (row == null) missing();
                    authority.read(c.caller(), id);
                    String state = authority.state(row);
                    if (state.equals("CANCELLED") || state.equals("DRAFT")) missing();
                    if (!state.equals("CLOSED")
                            && !row.resultVisibility().equals("LIVE")
                            && !(row.resultVisibility().equals("AFTER_VOTE")
                                    && polls.current(id, c.caller().id()) != null))
                        throw new ApiException(ApiErrorCode.ACCESS_DENIED);
                    var result = results.calculate(row);
                    authority.read(c.caller(), id);
                    if (state.equals("OPEN") && row.deadline() != null) time.before(row.deadline());
                    return state.equals("CLOSED")
                            ? result
                            : new PollResults.Result(
                                    result.participation(), result.options(), null);
                });
    }

    public PollService.Page<NamedBallot> named(
            EntryActor actor, UUID id, Integer requested, String cursor) {
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    authority.read(c.caller(), id);
                    var row = polls.lock(id);
                    if (row == null
                            || !row.privacy().equals("NAMED")
                            || !authority.state(row).equals("CLOSED")) missing();
                    authority.read(c.caller(), id);
                    var binding =
                            new ProtectedCursor.Context(
                                    "POLL_NAMED_FINAL",
                                    c.caller().id(),
                                    actor.login().loginId(),
                                    c.proof().generation(),
                                    id.toString(),
                                    "CURRENT",
                                    "BALLOT_ASC",
                                    limit);
                    var page =
                            cursor == null
                                    ? cursorCodec.first(binding)
                                    : cursorCodec.read(binding, cursor);
                    var records = polls.named(id, page.lastId(), limit + 1);
                    boolean more = records.size() > limit;
                    if (more) records = records.subList(0, limit);
                    var people = new HashMap<UUID, PollMapper.Person>();
                    var ids =
                            records.stream()
                                    .map(PollMapper.Ballot::principalId)
                                    .filter(Objects::nonNull)
                                    .distinct()
                                    .toList();
                    if (!ids.isEmpty())
                        for (var person : polls.people(ids))
                            people.put(person.principalId(), person);
                    var choices = new HashMap<UUID, List<UUID>>();
                    if (!records.isEmpty())
                        for (var choice :
                                polls.choicePage(
                                        records.stream().map(PollMapper.Ballot::ballotId).toList()))
                            choices.computeIfAbsent(choice.ballotId(), ignored -> new ArrayList<>())
                                    .add(choice.optionId());
                    var items = new ArrayList<NamedBallot>();
                    for (var ballot : records) {
                        var person =
                                ballot.principalId() == null
                                        ? null
                                        : people.get(ballot.principalId());
                        boolean deleted =
                                person == null || person.attributionKind().equals("DELETED_USER");
                        items.add(
                                new NamedBallot(
                                        ballot.principalId(),
                                        deleted ? "DELETED_USER" : "PRINCIPAL",
                                        ballot.abstention(),
                                        List.copyOf(
                                                choices.getOrDefault(ballot.ballotId(), List.of())),
                                        deleted ? null : person.displayName(),
                                        deleted ? null : person.handle(),
                                        !deleted && person.hasAvatar()));
                    }
                    return new PollService.Page<>(
                            List.copyOf(items),
                            more
                                    ? cursorCodec.next(
                                            binding, page, "BALLOT", records.getLast().ballotId())
                                    : null);
                });
    }
}
