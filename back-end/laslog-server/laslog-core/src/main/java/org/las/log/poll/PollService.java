package org.las.log.poll;

import static org.las.log.work.WorkCommands.*;

import java.math.BigInteger;
import java.time.*;
import java.util.*;
import org.las.log.announcement.AnnouncementText;
import org.las.log.api.*;
import org.las.log.api.pagination.VisibleWindow;
import org.las.log.platform.PlatformJournal;
import org.las.log.platform.action.ActionItem;
import org.las.log.platform.entry.EntryActor;
import org.las.log.reference.ReferenceDocuments;
import org.las.log.reference.ReferenceKey;
import org.las.log.reference.ReferenceMentions;
import org.las.log.reference.ReferenceProjection;
import org.las.log.time.TimeAuthority;
import org.las.log.work.*;

public final class PollService {
    public record Create(
            String scopeKind,
            UUID scopeId,
            String title,
            String description,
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
            List<String> options,
            boolean notifyEligible,
            boolean confirmed) {}

    public record Detail(
            PollMapper.Row poll,
            List<PollMapper.Option> options,
            String effectiveState,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
                    boolean referenceContent) {}

    public record Receipt(
            UUID operationId,
            UUID pollId,
            String action,
            String outcome,
            String version,
            Instant acceptedAt) {}

    public record OwnBallot(
            UUID ballotId, boolean abstention, List<UUID> optionIds, Instant acceptedAt) {}

    private final WorkAccess access;
    private final PollAuthority authority;
    private final PollMapper polls;
    private final PollPageQuery pages;
    private final PollResults results;
    private final PlatformJournal journal;
    private final TimeAuthority time;
    private final AnnouncementText text;
    private final WorkCommands audit;
    private final org.las.log.authorization.AuthorizationSubjects facts;
    private final org.las.log.api.pagination.ProtectedCursor cursorCodec;
    private final org.las.log.project.ProjectContentAccess projects;
    private final ReferenceDocuments references;
    private final ReferenceMentions mentions;
    private final ReferenceMentions.PublicationAudience referenceReaders;

    public PollService(
            WorkAccess access,
            PollAuthority authority,
            PollMapper polls,
            PollResults results,
            PlatformJournal journal,
            TimeAuthority time,
            AnnouncementText text,
            WorkCommands audit,
            org.las.log.authorization.AuthorizationSubjects facts,
            org.las.log.api.pagination.ProtectedCursor cursorCodec,
            org.las.log.project.ProjectContentAccess projects,
            ReferenceDocuments references,
            ReferenceMentions mentions,
            ReferenceMentions.PublicationAudience referenceReaders) {
        this.access = access;
        this.authority = authority;
        this.polls = polls;
        this.pages = new PollPageQuery(polls, authority, cursorCodec);
        this.results = results;
        this.journal = journal;
        this.time = time;
        this.text = text;
        this.audit = audit;
        this.facts = facts;
        this.cursorCodec = cursorCodec;
        this.projects = projects;
        this.references = references;
        this.mentions = mentions;
        this.referenceReaders = referenceReaders;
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

    public Detail detail(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var row = authority.read(c.caller(), id);
                    return view(authority.effective(row));
                });
    }

    public record Body(
            String version,
            String markdown,
            List<org.las.log.reference.ReferenceProjection> resources) {}

    public Body readerBody(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                caller -> {
                    var row = authority.read(caller.caller(), id);
                    var page =
                            references.read(
                                    caller.caller(), referenceSource(id), row.description(), true);
                    if (!row.equals(authority.read(caller.caller(), id))) conflict();
                    return new Body(
                            Long.toString(row.version()), page.markdown(), page.resources());
                });
    }

    private static org.las.log.reference.ReferenceSource referenceSource(UUID id) {
        return new org.las.log.reference.ReferenceSource(
                org.las.log.reference.ReferenceSource.Field.POLL_DESCRIPTION, id, null);
    }

    public record Availability(boolean canManage, boolean canIntervene) {}

    public Availability availability(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var row = authority.read(c.caller(), id);
                    return new Availability(
                            authority.canManage(c.caller(), row),
                            row.projectId() != null && WorkAccess.platform(c));
                });
    }

    public Receipt create(EntryActor actor, Create body, String key, String request) {
        return create(actor, body, key, request, null);
    }

    public Receipt create(
            EntryActor actor,
            Create body,
            String key,
            String request,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        return audit.mutation(
                actor,
                null,
                "POLL_CREATED",
                request,
                () -> {
                    validate(body);
                    String title = text.title(body.title()),
                            description = text.body(body.description());
                    return access.withCaller(
                            actor,
                            List.of(),
                            c -> {
                                authority.manage(
                                        c.caller(), body.scopeKind(), body.scopeId(), intervention);
                                String fingerprint = hash("CREATE", body, intervention);
                                var prior = replay(c, key, fingerprint);
                                if (prior != null) return prior;
                                Instant at = now();
                                UUID id = BusinessIds.at(at);
                                var row =
                                        new PollMapper.Row(
                                                id,
                                                body.scopeKind(),
                                                body.scopeKind().equals("SERVER")
                                                        ? body.scopeId()
                                                        : null,
                                                body.scopeKind().equals("PROJECT")
                                                        ? body.scopeId()
                                                        : null,
                                                title,
                                                description,
                                                "DRAFT",
                                                false,
                                                false,
                                                0,
                                                body.privacy(),
                                                body.selectionMode(),
                                                body.maxSelections(),
                                                body.abstention(),
                                                body.resultVisibility(),
                                                body.outcomeType(),
                                                body.quorum(),
                                                body.ratioNumerator(),
                                                body.ratioDenominator(),
                                                body.visitorAdmission(),
                                                body.visitorVoting(),
                                                body.deadline(),
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                at,
                                                at,
                                                body.notifyEligible());
                                required(polls.insert(row));
                                int position = 0;
                                for (String label : body.options())
                                    required(
                                            polls.option(
                                                    id,
                                                    BusinessIds.at(at),
                                                    text.title(label),
                                                    position++));
                                var receipt = record(c, row, "POLL_CREATED", null, request);
                                interventionNotice(c, row, receipt, intervention);
                                return saved(c, receipt, key, fingerprint);
                            });
                });
    }

    public List<ReferenceProjection> referenceTargets(
            EntryActor actor, UUID id, List<ReferenceKey> targets) {
        return access.withCaller(
                actor,
                List.of(),
                caller -> {
                    var source = authority.manage(caller.caller(), id, null);
                    if (!authority.state(source).equals("DRAFT")) conflict();
                    return references.qualify(caller.caller(), targets);
                });
    }

    public List<ReferenceProjection> publicationMentions(EntryActor actor, UUID id, long expected) {
        return access.withCaller(
                actor,
                List.of(),
                caller -> {
                    var current = authority.manage(caller.caller(), id, null);
                    if (current.version() != expected)
                        throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                    if (!authority.state(current).equals("DRAFT")) conflict();
                    return mentions.candidates(
                            caller.caller(),
                            referenceSource(id),
                            current.description(),
                            mentionAudience(caller, id));
                });
    }

    private ReferenceMentions.Audience mentionAudience(WorkAccess.Context caller, UUID id) {
        return ids -> referenceReaders.readableRecipients(id, ids, caller.caller().issuer(), now());
    }

    public Receipt lifecycle(
            EntryActor actor,
            UUID id,
            String action,
            long version,
            String match,
            Instant deadline,
            String reason,
            boolean confirmed,
            String key,
            String request) {
        return lifecycle(
                actor, id, action, version, match, deadline, reason, confirmed, key, request, null,
                List.of());
    }

    public Receipt lifecycle(
            EntryActor actor,
            UUID id,
            String action,
            long version,
            String match,
            Instant deadline,
            String reason,
            boolean confirmed,
            String key,
            String request,
            org.las.log.project.ProjectAuthority.InterventionContext intervention,
            List<UUID> notifyMentions) {
        if (notifyMentions == null
                || notifyMentions.size() > 100
                || (!notifyMentions.isEmpty() && !"OPEN".equals(action))) invalid();
        return audit.mutation(
                actor,
                id,
                "POLL_" + action,
                request,
                () -> {
                    confirmed(confirmed);
                    return access.withCaller(
                            actor,
                            List.of(),
                            c -> {
                                var stored = authority.manage(c.caller(), id, intervention);
                                String fingerprint =
                                        hash(
                                                "LIFECYCLE",
                                                id,
                                                action,
                                                version,
                                                match,
                                                deadline,
                                                reason,
                                                intervention);
                                if (!notifyMentions.isEmpty())
                                    fingerprint = hash(fingerprint, notifyMentions);
                                var prior = replay(c, key, fingerprint);
                                if (prior != null) return prior;
                                Instant at = now();
                                var row = PollAuthority.effective(stored, at);
                                requireMatch(row, match);
                                if (row.version() != version)
                                    throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                                String state = row.state();
                                Instant opened = row.openedAt(),
                                        closed = row.closedAt(),
                                        cancelled = row.cancelledAt();
                                boolean archived = row.archived(), ever = row.everOpened();
                                String cancellation = row.cancellationReason();
                                UUID cancelledBy = row.cancelledBy();
                                Instant target = row.deadline();
                                switch (action) {
                                    case "OPEN" -> {
                                        if (!state.equals("DRAFT")
                                                || target != null && !at.isBefore(target))
                                            conflict();
                                        state = "OPEN";
                                        ever = true;
                                        opened = at;
                                    }
                                    case "CLOSE" -> {
                                        if (!state.equals("OPEN")) conflict();
                                        text.title(reason);
                                        if (target != null) time.before(target);
                                        state = "CLOSED";
                                        closed = at;
                                    }
                                    case "EXTEND" -> {
                                        if (!state.equals("OPEN")
                                                || deadline == null
                                                || target == null
                                                || !deadline.isAfter(target)) conflict();
                                        text.title(reason);
                                        time.before(target);
                                        target = deadline;
                                    }
                                    case "CANCEL" -> {
                                        if (!Set.of("OPEN", "CLOSED").contains(state)) conflict();
                                        cancellation = text.title(reason);
                                        if (state.equals("OPEN") && target != null)
                                            time.before(target);
                                        state = "CANCELLED";
                                        cancelled = at;
                                        cancelledBy = c.caller().id();
                                    }
                                    case "ARCHIVE" -> {
                                        if (!Set.of("CLOSED", "CANCELLED").contains(state))
                                            conflict();
                                        archived = true;
                                    }
                                    default -> invalid();
                                }
                                var changed =
                                        new PollMapper.Row(
                                                id,
                                                row.scopeKind(),
                                                row.serverId(),
                                                row.projectId(),
                                                row.title(),
                                                row.description(),
                                                state,
                                                archived,
                                                ever,
                                                row.version(),
                                                row.privacy(),
                                                row.selectionMode(),
                                                row.maxSelections(),
                                                row.abstention(),
                                                row.resultVisibility(),
                                                row.outcomeType(),
                                                row.quorum(),
                                                row.ratioNumerator(),
                                                row.ratioDenominator(),
                                                row.visitorAdmission(),
                                                row.visitorVoting(),
                                                target,
                                                opened,
                                                closed,
                                                cancelled,
                                                cancellation,
                                                cancelledBy,
                                                row.createdAt(),
                                                at,
                                                row.notifyEligible());
                                if (row != stored)
                                    PollMaintenance.materializeDeadline(polls, journal, stored, at);
                                required(polls.update(changed));
                                if (action.equals("OPEN")) {
                                    var source = referenceSource(id);
                                    var prepared = ReferenceDocuments.prepare(row.description());
                                    references.replace(c.caller(), source, prepared, true);
                                    mentions.publish(
                                            c.caller(),
                                            source,
                                            prepared,
                                            notifyMentions,
                                            mentionAudience(c, id),
                                            request,
                                            at);
                                }
                                if (action.equals("CLOSE") || action.equals("CANCEL"))
                                    polls.anchor(id);
                                authority.manage(
                                        c.caller(),
                                        row.scopeKind(),
                                        PollAuthority.scopeId(row),
                                        intervention);
                                var result =
                                        record(
                                                c,
                                                polls.find(id),
                                                "POLL_" + action,
                                                reason,
                                                request);
                                interventionNotice(c, row, result, intervention);
                                return saved(c, result, key, fingerprint);
                            });
                });
    }

    Receipt record(
            WorkAccess.Context c,
            PollMapper.Row row,
            String action,
            String reason,
            String request) {
        Instant at = now();
        UUID event = BusinessIds.at(at);
        required(polls.audit(event, row.pollId(), c.caller().id(), action, reason, at, retain(at)));
        required(
                journal.audit(
                        new PlatformJournal.Audit(
                                event,
                                c.actor().issuer(),
                                c.actor().subject(),
                                action,
                                row.pollId(),
                                "SUCCEEDED",
                                "CHANGE_CONFIRMED",
                                null,
                                null,
                                request,
                                at,
                                retain(at))));
        if (action.equals("POLL_CLOSE") || action.equals("POLL_EXTEND"))
            for (UUID principal : polls.participants(row.pollId()))
                required(journal.publish(event, principal, action, at));
        if (action.equals("POLL_CANCEL")
                || action.equals("POLL_OPEN")
                        && (row.outcomeType().equals("DECISION") || row.notifyEligible()))
            notifyAudience(c, row, event, action, at);
        return new Receipt(
                event, row.pollId(), action, "SUCCEEDED", Long.toString(row.version()), at);
    }

    Instant now() {
        return time.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    public Receipt vote(
            EntryActor actor,
            UUID id,
            List<UUID> choices,
            boolean abstention,
            boolean withdraw,
            boolean confirmed,
            String key,
            String request) {
        return audit.mutation(
                actor,
                id,
                withdraw ? "POLL_BALLOT_WITHDRAWN" : "POLL_BALLOT_SUBMITTED",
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
                                var prior = replay(c, key, fingerprint);
                                if (prior != null) return prior;
                                var row = polls.lock(id);
                                if (row == null || !authority.state(row).equals("OPEN")) conflict();
                                authority.vote(c.caller(), row);
                                var old = polls.current(id, c.caller().id());
                                Instant at = now();
                                if (withdraw) {
                                    if (old == null) conflict();
                                    required(polls.end(old.ballotId(), "WITHDRAWN", at));
                                } else {
                                    if (abstention
                                            ? !row.abstention() || !choices.isEmpty()
                                            : choices.isEmpty()
                                                    || choices.size() > row.maxSelections())
                                        invalid();
                                    var allowed = new HashSet<UUID>();
                                    for (var option : polls.options(id))
                                        allowed.add(option.optionId());
                                    if (!allowed.containsAll(choices)) invalid();
                                    if (old != null)
                                        required(polls.end(old.ballotId(), "SUPERSEDED", at));
                                    UUID ballot = BusinessIds.at(at);
                                    required(
                                            polls.ballot(
                                                    new PollMapper.Ballot(
                                                            ballot,
                                                            id,
                                                            c.caller().id(),
                                                            "CURRENT",
                                                            abstention,
                                                            at,
                                                            null,
                                                            null,
                                                            null)));
                                    for (UUID choice : choices)
                                        required(polls.choose(ballot, id, choice));
                                }
                                authority.vote(c.caller(), row);
                                if (row.deadline() != null) time.before(row.deadline());
                                return saved(
                                        c,
                                        record(
                                                c,
                                                row,
                                                withdraw
                                                        ? "POLL_BALLOT_WITHDRAWN"
                                                        : "POLL_BALLOT_SUBMITTED",
                                                null,
                                                request),
                                        key,
                                        fingerprint);
                            });
                });
    }

    public OwnBallot ownBallot(EntryActor actor, UUID id) {
        return access.withContentReader(
                actor,
                false,
                c -> {
                    var row = authority.read(c.caller(), id);
                    var ballot = polls.currentRetained(id, c.caller().id(), now());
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

    private static void conflict() {
        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private void validate(Create b) {
        if (b == null) invalid();
        confirmed(b.confirmed());
        if (b.scopeKind() == null
                || !Set.of("PLATFORM", "SERVER", "PROJECT").contains(b.scopeKind())
                || (b.scopeKind().equals("PLATFORM") != (b.scopeId() == null))
                || !Set.of("NAMED", "PROTECTED").contains(b.privacy())
                || !Set.of("SINGLE_CHOICE", "MULTIPLE_CHOICE").contains(b.selectionMode())
                || !Set.of("AFTER_CLOSE", "AFTER_VOTE", "LIVE").contains(b.resultVisibility())
                || !Set.of("SURVEY", "DECISION").contains(b.outcomeType())
                || b.maxSelections() < 1
                || b.selectionMode().equals("SINGLE_CHOICE") && b.maxSelections() != 1
                || b.visitorVoting() && !b.visitorAdmission()) invalid();
        if (b.outcomeType().equals("SURVEY")) {
            if (b.quorum() != null
                    || b.ratioNumerator() != null
                    || b.ratioDenominator() != null
                    || b.options() == null
                    || b.options().isEmpty()
                    || b.maxSelections() > b.options().size()
                    || new HashSet<>(b.options()).size() != b.options().size()) invalid();
        } else {
            if (!b.selectionMode().equals("SINGLE_CHOICE")
                    || b.options() == null
                    || !b.options().equals(List.of("APPROVE", "REJECT"))
                    || b.quorum() != null && b.quorum() < 1
                    || (b.ratioNumerator() == null) != (b.ratioDenominator() == null)) invalid();
            if (b.ratioNumerator() != null
                    && (b.ratioNumerator() < 1
                            || b.ratioDenominator() < 1
                            || b.ratioNumerator() > b.ratioDenominator()
                            || BigInteger.valueOf(b.ratioNumerator())
                                            .shiftLeft(1)
                                            .compareTo(BigInteger.valueOf(b.ratioDenominator()))
                                    <= 0)) invalid();
        }
    }

    Receipt saved(WorkAccess.Context c, Receipt receipt, String key, String fingerprint) {
        required(
                polls.operationInsert(
                        new PollMapper.Operation(
                                receipt.operationId(),
                                c.caller().id(),
                                receipt.pollId(),
                                receipt.action(),
                                receipt.outcome(),
                                Long.parseLong(receipt.version()),
                                receipt.acceptedAt(),
                                retain(receipt.acceptedAt()))));
        required(
                polls.keyInsert(
                        c.caller().id(),
                        hash(key),
                        receipt.operationId(),
                        fingerprint,
                        receipt.acceptedAt()));
        return receipt;
    }

    Receipt replay(WorkAccess.Context c, String key, String fingerprint) {
        validKey(key);
        if (!polls.keyLock(c.caller().id(), hash(key))) unavailable();
        var prior = polls.key(c.caller().id(), hash(key));
        if (prior == null) return null;
        if (prior.fingerprint() == null
                || !now().isBefore(prior.replayUntil())
                || !prior.fingerprint().equals(fingerprint))
            throw new ApiException(ApiErrorCode.IDEMPOTENCY_CONFLICT);
        time.before(prior.replayUntil());
        var operation = polls.operation(prior.operationId(), c.caller().id());
        if (operation == null || !now().isBefore(operation.retainUntil())) missing();
        receiptAccess(c, operation);
        return new Receipt(
                operation.operationId(),
                operation.pollId(),
                operation.action(),
                operation.outcome(),
                operation.version().toString(),
                operation.acceptedAt());
    }

    private Detail view(PollMapper.Row row) {
        return readerDetail(
                row,
                List.copyOf(polls.options(row.pollId())),
                row.state(),
                references.tracked(referenceSource(row.pollId()), row.description()));
    }

    static Detail readerDetail(
            PollMapper.Row row, List<PollMapper.Option> options, String state, boolean tracked) {
        return new Detail(
                row.withDescription(
                        org.las.log.reference.ReferenceDocuments.neutralBody(
                                row.description(), tracked)),
                options,
                state,
                tracked);
    }

    void requireMatch(PollMapper.Row row, String match) {
        if (match == null) throw new ApiException(ApiErrorCode.PRECONDITION_REQUIRED);
        if (!representationTag(view(row)).equals(match))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
    }

    public static String representationTag(Detail detail) {
        return "\"" + hash(detail) + "\"";
    }

    private void notifyAudience(
            WorkAccess.Context c, PollMapper.Row row, UUID event, String action, Instant at) {
        UUID after = null;
        for (; ; ) {
            var batch = polls.principals(after, 100);
            for (UUID id : batch) {
                var candidate = facts.target(id);
                if (candidate == null || !authority.audience(candidate, row)) continue;
                if (action.equals("POLL_OPEN")) {
                    try {
                        authority.vote(candidate, row);
                    } catch (ApiException denied) {
                        if (denied.code() == ApiErrorCode.ACCESS_DENIED
                                || denied.code() == ApiErrorCode.RESOURCE_NOT_FOUND
                                || denied.code() == ApiErrorCode.SERVER_BANNED) continue;
                        throw denied;
                    }
                }
                required(journal.publish(event, id, action, at));
            }
            if (batch.size() < 100) break;
            after = batch.getLast();
        }
    }

    private void receiptAccess(WorkAccess.Context c, PollMapper.Operation op) {
        if (op.pollId() == null) {
            if (!Set.of("POLL_BALLOT_SUBMITTED", "POLL_BALLOT_WITHDRAWN").contains(op.action()))
                missing();
            return;
        }
        if (!op.action().equals("POLL_DRAFT_DELETED")) authority.read(c.caller(), op.pollId());
    }

    public Receipt operation(EntryActor actor, UUID id) {
        return access.withUnreadyCaller(
                actor,
                c -> {
                    var op = polls.operation(id, c.caller().id());
                    if (op == null || !now().isBefore(op.retainUntil())) missing();
                    if (!op.action().equals("POLL_BALLOT_WITHDRAWN")) access.requireReady(c);
                    receiptAccess(c, op);
                    return new Receipt(
                            op.operationId(),
                            op.pollId(),
                            op.action(),
                            op.outcome(),
                            op.version().toString(),
                            op.acceptedAt());
                });
    }

    public Receipt byKey(EntryActor actor, String key) {
        validKey(key);
        return access.withUnreadyCaller(
                actor,
                c -> {
                    var saved = polls.key(c.caller().id(), hash(key));
                    if (saved == null || saved.operationId() == null) missing();
                    var op = polls.operation(saved.operationId(), c.caller().id());
                    if (op == null || !now().isBefore(op.retainUntil())) missing();
                    if (!op.action().equals("POLL_BALLOT_WITHDRAWN")) access.requireReady(c);
                    receiptAccess(c, op);
                    return new Receipt(
                            op.operationId(),
                            op.pollId(),
                            op.action(),
                            op.outcome(),
                            op.version().toString(),
                            op.acceptedAt());
                });
    }

    public record Page<T>(List<T> items, String nextCursor) {}

    public record NamedBallot(
            UUID principalId,
            String attributionKind,
            boolean abstention,
            List<UUID> optionIds,
            String displayName,
            String handle,
            boolean hasAvatar) {}

    public Page<Detail> list(
            EntryActor actor,
            String kind,
            UUID scope,
            boolean archived,
            Integer requested,
            String cursor) {
        if (kind == null
                || !Set.of("PLATFORM", "SERVER", "PROJECT").contains(kind)
                || (kind.equals("PLATFORM") != (scope == null))) invalid();
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var binding =
                            new org.las.log.api.pagination.ProtectedCursor.Context(
                                    "POLLS",
                                    c.caller().id(),
                                    actor.login().loginId(),
                                    c.proof().generation(),
                                    kind + ":" + scope,
                                    "archived=" + archived,
                                    "ID_ASC",
                                    limit);
                    var page =
                            cursor == null
                                    ? cursorCodec.first(binding)
                                    : cursorCodec.read(binding, cursor);
                    var scanned =
                            polls.list(
                                    kind, scope, archived, page.lastId(), VisibleWindow.SCAN_LIMIT);
                    return pages.page(
                            binding,
                            page,
                            scanned,
                            row ->
                                    row.state().equals("DRAFT")
                                            ? authority.canManage(c.caller(), row)
                                            : authority.audience(c.caller(), row));
                });
    }

    public boolean creationScope(EntryActor actor, String kind, UUID id) {
        if (!Set.of("PLATFORM", "SERVER", "PROJECT").contains(kind)
                || (kind.equals("PLATFORM") != (id == null))) invalid();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    authority.manage(c.caller(), kind, id, null);
                    return true;
                });
    }

    public NumberedPage<PollCenter.Item> center(
            EntryActor actor, BulletinQuery query, boolean manageable) {
        query.validatePollFilters();
        return access.withContentReader(
                actor,
                true,
                c ->
                        BulletinQuery.read(
                                time,
                                at ->
                                        polls.center(
                                                c.caller(),
                                                query,
                                                query.paging().offset(),
                                                manageable,
                                                at),
                                polls::pinCenterPage));
    }

    public Page<Detail> serverOverview(EntryActor actor, UUID server) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var rows = new ArrayList<PollMapper.Row>(3);
                    for (var row :
                            polls.openForServer(
                                    server, c.caller().member(), now(), VisibleWindow.SCAN_LIMIT)) {
                        if (!authority.audience(c.caller(), row)
                                || !authority.state(row).equals("OPEN")) continue;
                        if (row.deadline() != null) time.before(row.deadline());
                        rows.add(row);
                        if (rows.size() == 3) break;
                    }
                    return new Page<>(pages.details(rows), null);
                });
    }

    public Page<NamedBallot> named(EntryActor actor, UUID id, Integer requested, String cursor) {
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
                            new org.las.log.api.pagination.ProtectedCursor.Context(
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
                    return new Page<>(
                            List.copyOf(items),
                            more
                                    ? cursorCodec.next(
                                            binding, page, "BALLOT", records.getLast().ballotId())
                                    : null);
                });
    }

    void interventionNotice(
            WorkAccess.Context c,
            PollMapper.Row row,
            Receipt receipt,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        if (intervention == null) return;
        Instant at = now();
        String reason = intervention.context() + ": " + intervention.reason();
        required(
                polls.audit(
                        BusinessIds.at(at),
                        row.pollId(),
                        c.caller().id(),
                        "POLL_INTERVENTION",
                        reason,
                        at,
                        retain(at)));
        for (UUID owner : projects.owners(row.projectId()))
            required(
                    journal.publish(
                            receipt.operationId(),
                            owner,
                            "POLL_INTERVENTION",
                            receipt.acceptedAt()));
    }

    public Receipt saveDraft(
            EntryActor actor,
            UUID id,
            Create body,
            long version,
            String match,
            String key,
            String request,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        return audit.mutation(
                actor,
                id,
                "POLL_DRAFT_SAVED",
                request,
                () -> {
                    validate(body);
                    return access.withCaller(
                            actor,
                            List.of(),
                            c -> {
                                var row = authority.manage(c.caller(), id, intervention);
                                String fingerprint =
                                        hash("SAVE_DRAFT", id, body, version, match, intervention);
                                var previous = replay(c, key, fingerprint);
                                if (previous != null) return previous;
                                requireMatch(row, match);
                                if (row.version() != version)
                                    throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                                if (row.everOpened() || !row.state().equals("DRAFT")) conflict();
                                if (!row.scopeKind().equals(body.scopeKind())
                                        || !Objects.equals(
                                                PollAuthority.scopeId(row), body.scopeId()))
                                    invalid();
                                var changed =
                                        new PollMapper.Row(
                                                id,
                                                row.scopeKind(),
                                                row.serverId(),
                                                row.projectId(),
                                                text.title(body.title()),
                                                text.body(body.description()),
                                                "DRAFT",
                                                false,
                                                false,
                                                row.version(),
                                                body.privacy(),
                                                body.selectionMode(),
                                                body.maxSelections(),
                                                body.abstention(),
                                                body.resultVisibility(),
                                                body.outcomeType(),
                                                body.quorum(),
                                                body.ratioNumerator(),
                                                body.ratioDenominator(),
                                                body.visitorAdmission(),
                                                body.visitorVoting(),
                                                body.deadline(),
                                                null,
                                                null,
                                                null,
                                                null,
                                                null,
                                                row.createdAt(),
                                                now(),
                                                body.notifyEligible());
                                required(polls.saveDraft(changed));
                                polls.clearOptions(id);
                                int position = 0;
                                for (String label : body.options())
                                    required(
                                            polls.option(
                                                    id,
                                                    BusinessIds.at(now()),
                                                    text.title(label),
                                                    position++));
                                var receipt =
                                        record(
                                                c,
                                                polls.find(id),
                                                "POLL_DRAFT_SAVED",
                                                null,
                                                request);
                                interventionNotice(c, row, receipt, intervention);
                                return saved(c, receipt, key, fingerprint);
                            });
                });
    }

    public Receipt deleteDraft(
            EntryActor actor,
            UUID id,
            long version,
            String match,
            boolean confirmed,
            String key,
            String request,
            org.las.log.project.ProjectAuthority.InterventionContext intervention) {
        return audit.mutation(
                actor,
                id,
                "POLL_DRAFT_DELETED",
                request,
                () -> {
                    confirmed(confirmed);
                    return access.withCaller(
                            actor,
                            List.of(),
                            c -> {
                                String fingerprint =
                                        hash("DELETE_DRAFT", id, version, match, intervention);
                                var previous = replay(c, key, fingerprint);
                                if (previous != null) return previous;
                                var row = authority.manage(c.caller(), id, intervention);
                                requireMatch(row, match);
                                if (row.version() != version)
                                    throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                                if (row.everOpened() || !row.state().equals("DRAFT")) conflict();
                                var receipt = record(c, row, "POLL_DRAFT_DELETED", null, request);
                                interventionNotice(c, row, receipt, intervention);
                                required(polls.deleteDraft(id));
                                return saved(c, receipt, key, fingerprint);
                            });
                });
    }

    public Page<Detail> pendingDecisions(EntryActor actor, Integer requested, String cursor) {
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var binding =
                            new org.las.log.api.pagination.ProtectedCursor.Context(
                                    "PENDING_DECISIONS",
                                    c.caller().id(),
                                    actor.login().loginId(),
                                    c.proof().generation(),
                                    "CURRENT_ELIGIBLE",
                                    "NO_CURRENT_BALLOT",
                                    "ID_ASC",
                                    limit);
                    var page =
                            cursor == null
                                    ? cursorCodec.first(binding)
                                    : cursorCodec.read(binding, cursor);
                    var rows =
                            polls.pendingDecisions(now(), page.lastId(), VisibleWindow.SCAN_LIMIT);
                    if (rows.isEmpty()) return new Page<>(List.of(), null);
                    var principal = c.caller().id();
                    var ids = rows.stream().map(PollMapper.Row::pollId).toList();
                    var voted = polls.currentPollIds(principal, ids);
                    var result =
                            pages.page(
                                    binding,
                                    page,
                                    rows,
                                    row -> {
                                        if (!authority.audience(c.caller(), row)
                                                || voted.contains(row.pollId())) return false;
                                        try {
                                            authority.vote(c.caller(), row);
                                            return true;
                                        } catch (ApiException denied) {
                                            if (denied.code() == ApiErrorCode.ACCESS_DENIED
                                                    || denied.code()
                                                            == ApiErrorCode.RESOURCE_NOT_FOUND
                                                    || denied.code() == ApiErrorCode.SERVER_BANNED)
                                                return false;
                                            throw denied;
                                        }
                                    });
                    // A concurrent vote after the scan must not surface a stale decision as
                    // actionable.
                    if (!result.items().isEmpty()
                            && !polls.currentPollIds(
                                            principal,
                                            result.items().stream()
                                                    .map(item -> item.poll().pollId())
                                                    .toList())
                                    .isEmpty()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return result;
                });
    }

    public VisibleWindow<ActionItem> pendingActions(EntryActor actor, UUID after, int limit) {
        return access.withContentReader(
                actor,
                true,
                c -> {
                    var principal = c.caller().id();
                    var rows = polls.pendingActions(principal, now(), after, limit + 1);
                    var result =
                            ActionItem.visible(
                                    rows,
                                    limit,
                                    PollMapper.PendingAction::pollId,
                                    row -> {
                                        try {
                                            authority.vote(c.caller(), row);
                                        } catch (ApiException denied) {
                                            if (denied.code() == ApiErrorCode.ACCESS_DENIED
                                                    || denied.code()
                                                            == ApiErrorCode.RESOURCE_NOT_FOUND
                                                    || denied.code() == ApiErrorCode.SERVER_BANNED)
                                                return null;
                                            throw denied;
                                        }
                                        if (row.deadline() != null) time.before(row.deadline());
                                        return new ActionItem(
                                                row.pollId(),
                                                null,
                                                row.title(),
                                                row.openedAt(),
                                                row.deadline());
                                    });
                    if (!result.rows().isEmpty()
                            && !rows.equals(
                                    polls.pendingActions(principal, now(), after, limit + 1)))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    return result;
                });
    }
}
