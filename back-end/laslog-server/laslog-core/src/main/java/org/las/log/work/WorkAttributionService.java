package org.las.log.work;

import static org.las.log.work.WorkCommands.*;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.api.pagination.ProtectedCursor;
import org.las.log.api.pagination.VisibleWindow;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.platform.action.ActionItem;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.*;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.time.TimeAuthority;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Current consent and minimum evidence, without a historical attribution snapshot. */
public final class WorkAttributionService {
    public record Invite(long version, UUID principalId, String type, boolean confirmed) {}

    public record Response(
            long requestVersion, String decision, boolean confirmed, boolean authorEditConfirmed) {}

    public record Cancel(long requestVersion, boolean confirmed) {}

    public record Remove(long attributionVersion, boolean confirmed) {}

    public record Request(
            UUID requestId,
            UUID workId,
            UUID principalId,
            String type,
            Instant createdAt,
            Instant expiresAt,
            String state,
            String revision,
            UUID initiatorId,
            Instant endedAt,
            boolean authorEditDisclosed,
            UUID authorEditFor) {}

    public record Pending(
            UUID requestId,
            UUID workId,
            UUID principalId,
            String type,
            Instant createdAt,
            Instant expiresAt,
            String effectiveState,
            UUID initiatorId,
            WorkAttributionMapper.Person principal) {}

    public record Attribution(
            UUID attributionId,
            UUID workId,
            UUID principalId,
            String type,
            String position,
            String revision,
            Instant acceptedAt) {}

    public record Current(Attribution attribution, WorkAttributionMapper.Person principal) {}

    public record Requests(List<Pending> items, String nextCursor, long pendingCount) {}

    public record Target(
            UUID principalId,
            String displayName,
            String handle,
            boolean hasAvatar,
            String kind,
            boolean projectMember) {}

    public record Own(
            UUID workId,
            WorkService.Owner owner,
            String type,
            UUID requestId,
            UUID attributionId,
            Instant deadline,
            String effectiveState,
            Instant acceptedAt) {}

    private final WorkAccess access;
    private final WorkAuthority authority;
    private final WorkMapper works;
    private final WorkAttributionMapper mapper;
    private final WorkAuditMapper audit;
    private final WorkCommands commands;
    private final AuthorizationSubjects facts;
    private final ProtectedCursor cursors;
    private final TimeAuthority time;
    private final TransactionTemplate tx;
    private final String issuer;

    public WorkAttributionService(
            WorkAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkAttributionMapper mapper,
            WorkAuditMapper audit,
            WorkCommands commands,
            AuthorizationSubjects facts,
            ProtectedCursor cursors,
            TimeAuthority time,
            PlatformTransactionManager transactions,
            String issuer) {
        this.access = access;
        this.authority = authority;
        this.works = works;
        this.mapper = mapper;
        this.audit = audit;
        this.commands = commands;
        this.facts = facts;
        this.cursors = cursors;
        this.time = time;
        this.tx = new TransactionTemplate(transactions);
        this.issuer = issuer;
    }

    public Receipt request(
            EntryActor actor,
            UUID work,
            Invite body,
            UUID authorEditFor,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commands.mutation(
                actor,
                work,
                "WORK_ATTRIBUTION_REQUESTED",
                request,
                () ->
                        requestCommand(
                                actor,
                                work,
                                body,
                                authorEditFor,
                                match,
                                key,
                                request,
                                intervention));
    }

    public Receipt respond(
            EntryActor actor,
            UUID work,
            UUID id,
            Response body,
            String match,
            String key,
            String request) {
        return commands.mutation(
                actor,
                work,
                "WORK_ATTRIBUTION_RESPONDED",
                request,
                () -> respondCommand(actor, work, id, body, match, key, request));
    }

    public Receipt cancel(
            EntryActor actor,
            UUID work,
            UUID id,
            Cancel body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commands.mutation(
                actor,
                work,
                "WORK_ATTRIBUTION_CANCELLED",
                request,
                () -> cancelCommand(actor, work, id, body, match, key, request, intervention));
    }

    public Receipt remove(
            EntryActor actor,
            UUID work,
            UUID id,
            Remove body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        return commands.mutation(
                actor,
                work,
                "WORK_ATTRIBUTION_REMOVED",
                request,
                () -> removeCommand(actor, work, id, body, match, key, request, intervention));
    }

    private Receipt requestCommand(
            EntryActor actor,
            UUID work,
            Invite body,
            UUID authorEditFor,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null || body.principalId() == null) invalid();
        type(body.type());
        confirmed(body.confirmed());
        validKey(key);
        if (authorEditFor != null && (intervention != null || !body.type().equals("AUTHOR")))
            invalid();
        String fingerprint =
                authorEditFor == null
                        ? hash("INVITE", work, body, match, intervention)
                        : hash("AUTHOR_EDIT_INVITE", work, body, authorEditFor, match);
        var prior =
                access.withCaller(
                        actor,
                        List.of(),
                        c -> {
                            var saved = commands.replay(c, key, fingerprint);
                            if (saved == null)
                                authority.write(
                                        c.caller(),
                                        work,
                                        "work.attribution.manage",
                                        false,
                                        intervention);
                            return saved;
                        });
        if (prior != null) return prior;
        var observed = access.observe(body.principalId());
        return access.withCaller(
                actor,
                List.of(observed),
                c -> {
                    var saved = commands.replay(c, key, fingerprint);
                    if (saved != null) return saved;
                    var before =
                            authority
                                    .write(
                                            c.caller(),
                                            work,
                                            "work.attribution.manage",
                                            false,
                                            intervention)
                                    .work();
                    expireWork(before);
                    var target = facts.targetWithReadiness(body.principalId());
                    if (target == null
                            || !target.entered()
                            || target.terminal()
                            || target.suspended()
                            || !issuer.equals(target.issuer())
                            || !target.subject().equals(observed.subject())
                            || observed.state().decision()
                                    != org.las.log.identity.access.SsoAccessState.Decision.ALLOWED)
                        missing();
                    org.las.log.authorization.PeopleAdmission.requireTarget(
                            Boolean.TRUE.equals(target.ready()));
                    var pending = mapper.pending(work, body.principalId());
                    if (pending != null) {
                        if (!body.type().equals(pending.type())
                                || !Objects.equals(authorEditFor, pending.authorEditFor()))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        time.before(pending.expiresAt());
                        return commands.store(
                                c,
                                work,
                                WorkService.action("WORK_ATTRIBUTION_REQUEST_FOUND", intervention),
                                pending.requestId(),
                                "REPEATED",
                                before.version(),
                                before.filesVersion(),
                                key,
                                fingerprint);
                    }
                    version(before.version(), body.version(), match);
                    Instant at = commands.now();
                    var basis =
                            intervention == null && body.type().equals("AUTHOR") && target.member()
                                    ? mapper.authorEditBasis(work, c.caller().id(), target.id(), at)
                                    : null;
                    Long creditRevision = null;
                    if (authorEditFor != null) {
                        var credit = mapper.relation(work, authorEditFor);
                        if (credit == null
                                || !credit.principalId().equals(target.id())
                                || !credit.type().equals("AUTHOR")) missing();
                        if (basis == null
                                || basis.membership().equals(credit.authorEditMembershipId()))
                            throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                        creditRevision = credit.revision();
                    } else if (mapper.hasCredit(work, target.id())) {
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    }
                    UUID id = BusinessIds.at(at);
                    required(
                            mapper.insertRequest(
                                    new WorkAttributionMapper.Request(
                                            id,
                                            work,
                                            body.principalId(),
                                            body.type(),
                                            at,
                                            at.plusSeconds(2592000),
                                            "PENDING",
                                            0,
                                            c.caller().id(),
                                            null,
                                            basis == null ? null : basis.proof(),
                                            authorEditFor,
                                            creditRevision)));
                    String action = WorkService.action("WORK_ATTRIBUTION_REQUESTED", intervention);
                    commands.record(
                            c,
                            before,
                            before,
                            action,
                            id,
                            intervention,
                            request,
                            false,
                            List.of(body.principalId()));
                    return commands.store(
                            c,
                            work,
                            action,
                            id,
                            "SUCCEEDED",
                            before.version(),
                            before.filesVersion(),
                            key,
                            fingerprint);
                });
    }

    public byte[] avatar(
            EntryActor actor,
            UUID work,
            UUID principal,
            org.las.log.platform.profile.AvatarBudget.Lease lease,
            java.util.function.Function<UUID, byte[]> readThumb) {
        if (principal == null || readThumb == null) invalid();
        return access.withAvatarCaller(
                actor,
                lease,
                c -> {
                    authority.read(c.caller(), work);
                    UUID allowed = mapper.avatarPrincipal(work, principal, issuer);
                    if (allowed == null) missing();
                    byte[] image = readThumb.apply(allowed);
                    authority.read(c.caller(), work);
                    if (image == null) missing();
                    return image;
                });
    }

    public Request detail(EntryActor actor, UUID work, UUID id) {
        return access.withUnreadyCaller(
                actor,
                c -> {
                    var root = authority.lockForSelf(work);
                    var row = mapper.request(work, id);
                    if (row == null) missing();
                    if (!row.principalId().equals(c.caller().id())) {
                        access.requireReady(c);
                        manageRead(c, work);
                    }
                    expire(root, row);
                    row = mapper.request(work, id);
                    if (row.state().equals("PENDING")) time.before(row.expiresAt());
                    return view(row);
                });
    }

    public Attribution detailAttribution(EntryActor actor, UUID work, UUID id) {
        return access.withUnreadyCaller(
                actor,
                c -> {
                    authority.lockForSelf(work);
                    var row = mapper.relation(work, id);
                    if (row == null) missing();
                    if (!row.principalId().equals(c.caller().id())) {
                        access.requireReady(c);
                        authority.read(c.caller(), work);
                    }
                    return view(row);
                });
    }

    private Receipt respondCommand(
            EntryActor actor,
            UUID work,
            UUID id,
            Response body,
            String match,
            String key,
            String request) {
        if (body == null
                || body.decision() == null
                || !Set.of("ACCEPT", "REJECT").contains(body.decision())) invalid();
        if (body.authorEditConfirmed() && !body.decision().equals("ACCEPT")) invalid();
        confirmed(body.confirmed());
        validKey(key);
        String acceptedIntent = body.authorEditConfirmed() ? "ACCEPT_AUTHOR_EDIT" : body.decision();
        String fingerprint =
                hash(work, id, body.requestVersion(), match, "RESPONSE", acceptedIntent, null);
        var preflight =
                access.withCaller(
                        actor,
                        body.decision().equals("ACCEPT"),
                        c -> {
                            var prior = commands.replay(c, key, fingerprint);
                            if (prior != null) return new ResponseCheck(prior, false, null);
                            var root = authority.lockForSelf(work);
                            var row = mapper.request(work, id);
                            if (row == null || !row.principalId().equals(c.caller().id()))
                                missing();
                            authority.selfMutable(c.caller(), work);
                            if (row.state().equals("PENDING")
                                    && !commands.now().isBefore(row.expiresAt())) {
                                expire(root, row);
                                return new ResponseCheck(null, true, null);
                            }
                            if (row.authorEditFor() != null && row.state().equals("CANCELLED"))
                                version(row.revision(), body.requestVersion(), match);
                            pending(row);
                            if (body.authorEditConfirmed()
                                    != (body.decision().equals("ACCEPT")
                                            && row.authorEditDisclosed())) invalid();
                            return new ResponseCheck(
                                    null,
                                    false,
                                    body.authorEditConfirmed() ? row.initiatorId() : null);
                        });
        if (preflight.receipt() != null) return preflight.receipt();
        if (preflight.expired()) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
        var inviterObservation =
                preflight.inviter() == null ? null : access.observe(preflight.inviter());
        return mutate(
                actor,
                work,
                id,
                body.requestVersion(),
                body.confirmed(),
                match,
                key,
                request,
                null,
                "RESPONSE",
                acceptedIntent,
                inviterObservation == null ? List.of() : List.of(inviterObservation),
                (c, before) -> {
                    var row = mapper.request(work, id);
                    if (row == null || !row.principalId().equals(c.caller().id())) missing();
                    version(row.revision(), body.requestVersion(), match);
                    pending(row);
                    time.before(row.expiresAt());
                    boolean accept = body.decision().equals("ACCEPT");
                    if (body.authorEditConfirmed() != (accept && row.authorEditDisclosed()))
                        invalid();
                    String state = accept ? "ACCEPTED" : "REJECTED";
                    UUID membership =
                            body.authorEditConfirmed()
                                    ? confirmInviter(c, row, inviterObservation)
                                    : null;
                    if (accept
                            && row.authorEditFor() == null
                            && mapper.hasCredit(work, row.principalId()))
                        throw new ApiException(ApiErrorCode.STATE_CONFLICT);
                    required(mapper.transition(id, state, commands.now()));
                    if (accept) {
                        if (row.authorEditFor() == null)
                            required(
                                    mapper.accept(
                                            BusinessIds.at(commands.now()),
                                            row,
                                            commands.now(),
                                            membership));
                        else if (mapper.confirmAuthorEdit(row, membership) != 1)
                            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
                        required(works.advance(work, false, commands.now()));
                    }
                    return state.equals("ACCEPTED")
                            ? "WORK_ATTRIBUTION_ACCEPTED"
                            : "WORK_ATTRIBUTION_REJECTED";
                });
    }

    private record ResponseCheck(Receipt receipt, boolean expired, UUID inviter) {}

    private UUID confirmInviter(
            WorkAccess.Context c,
            WorkAttributionMapper.Request row,
            SsoAccessObservation observed) {
        var inviter = facts.targetWithReadiness(row.initiatorId());
        if (observed == null
                || inviter == null
                || !issuer.equals(inviter.issuer())
                || !inviter.subject().equals(observed.subject())
                || observed.state().decision() != SsoAccessState.Decision.ALLOWED
                || !inviter.entered()
                || inviter.terminal()
                || inviter.suspended()
                || !inviter.member()
                || !Boolean.TRUE.equals(inviter.ready())
                || !c.caller().member()) throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
        authority.write(inviter, row.workId(), "work.attribution.manage", false, null);
        var basis =
                mapper.authorEditBasis(row.workId(), inviter.id(), c.caller().id(), commands.now());
        if (basis == null || !basis.proof().equals(row.authorEditBasis()))
            throw new ApiException(ApiErrorCode.PRECONDITION_FAILED);
        return basis.membership();
    }

    private Receipt cancelCommand(
            EntryActor actor,
            UUID work,
            UUID id,
            Cancel body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        return mutate(
                actor,
                work,
                id,
                body.requestVersion(),
                body.confirmed(),
                match,
                key,
                request,
                intervention,
                "CANCEL",
                null,
                List.of(),
                (c, before) -> {
                    authority.write(
                            c.caller(), work, "work.attribution.manage", false, intervention);
                    var row = mapper.request(work, id);
                    if (row == null) missing();
                    version(row.revision(), body.requestVersion(), match);
                    pending(row);
                    time.before(row.expiresAt());
                    required(mapper.transition(id, "CANCELLED", commands.now()));
                    return "WORK_ATTRIBUTION_CANCELLED";
                });
    }

    private Receipt removeCommand(
            EntryActor actor,
            UUID work,
            UUID id,
            Remove body,
            String match,
            String key,
            String request,
            InterventionContext intervention) {
        if (body == null) invalid();
        return mutate(
                actor,
                work,
                id,
                body.attributionVersion(),
                body.confirmed(),
                match,
                key,
                request,
                intervention,
                "REMOVE",
                null,
                List.of(),
                (c, before) -> {
                    var row = mapper.relation(work, id);
                    if (row == null) missing();
                    boolean self =
                            row.principalId().equals(c.caller().id()) && intervention == null;
                    if (!self)
                        authority.write(
                                c.caller(), work, "work.attribution.manage", false, intervention);
                    version(row.revision(), body.attributionVersion(), match);
                    var pending = mapper.pending(work, row.principalId());
                    if (pending != null && id.equals(pending.authorEditFor())) {
                        Instant at = commands.now();
                        if (at.isBefore(pending.expiresAt()))
                            required(mapper.transition(pending.requestId(), "CANCELLED", at));
                        else expire(before, pending);
                    }
                    required(mapper.remove(id));
                    required(works.advance(work, false, commands.now()));
                    return self ? "WORK_ATTRIBUTION_WITHDRAWN" : "WORK_ATTRIBUTION_REMOVED";
                });
    }

    private Receipt mutate(
            EntryActor actor,
            UUID work,
            UUID target,
            long version,
            boolean confirmed,
            String match,
            String key,
            String request,
            InterventionContext intervention,
            String command,
            Object payload,
            List<SsoAccessObservation> observations,
            java.util.function.BiFunction<WorkAccess.Context, WorkMapper.Row, String> operation) {
        confirmed(confirmed);
        validKey(key);
        String fingerprint = hash(work, target, version, match, command, payload, intervention);
        return access.withCaller(
                actor,
                observations,
                command.equals("CANCEL")
                        || intervention != null
                        || command.equals("RESPONSE") && !"REJECT".equals(payload),
                c -> {
                    var prior = commands.replay(c, key, fingerprint);
                    if (prior != null) {
                        if (prior.action().equals("WORK_ATTRIBUTION_REMOVED"))
                            access.requireReady(c);
                        return prior;
                    }
                    var before = authority.lockForSelf(work);
                    UUID principal;
                    if (command.equals("REMOVE")) {
                        var row = mapper.relation(work, target);
                        if (row == null) missing();
                        principal = row.principalId();
                        if (!principal.equals(c.caller().id()) || intervention != null) {
                            access.requireReady(c);
                            manageRead(c, work);
                        }
                    } else {
                        var row = mapper.request(work, target);
                        if (row == null) missing();
                        principal = row.principalId();
                        if (command.equals("RESPONSE")) {
                            if (!principal.equals(c.caller().id())) missing();
                        } else manageRead(c, work);
                    }
                    authority.selfMutable(c.caller(), work);
                    String action = WorkService.action(operation.apply(c, before), intervention);
                    var after = works.find(work);
                    commands.record(
                            c,
                            before,
                            after,
                            action,
                            target,
                            intervention,
                            request,
                            true,
                            List.of(principal));
                    return commands.store(
                            c,
                            work,
                            action,
                            target,
                            "SUCCEEDED",
                            after.version(),
                            after.filesVersion(),
                            key,
                            fingerprint);
                });
    }

    private void manageRead(WorkAccess.Context c, UUID work) {
        authority.manager(c.caller(), work);
    }

    private void expireWork(WorkMapper.Row work) {
        for (var row : mapper.workDue(work.workId(), commands.now())) expire(work, row);
    }

    private void expire(WorkMapper.Row work, WorkAttributionMapper.Request row) {
        if (!row.state().equals("PENDING") || commands.now().isBefore(row.expiresAt())) return;
        Instant at = commands.now();
        required(mapper.transition(row.requestId(), "EXPIRED", at));
        UUID event = BusinessIds.at(at);
        required(
                audit.insert(
                        new WorkAuditMapper.Change(
                                event,
                                work.workId(),
                                work.ownerType(),
                                work.ownerId(),
                                null,
                                "WORK_ATTRIBUTION_EXPIRED",
                                row.requestId(),
                                "SUCCEEDED",
                                "EXPIRATION",
                                work.state(),
                                work.state(),
                                work.version(),
                                work.filesVersion(),
                                at,
                                retain(at))));
        required(mapper.expiredAudit(event, issuer, work.workId(), at, retain(at)));
    }

    public int expireDueBatch(int limit) {
        if (limit < 1 || limit > 100) invalid();
        var due = tx.execute(s -> mapper.due(commands.now(), limit));
        int changed = 0;
        for (var row : due)
            changed +=
                    tx.execute(
                            s -> {
                                var work = works.lock(row.workId());
                                if (work == null) return 0;
                                var current = mapper.request(work.workId(), row.requestId());
                                if (current == null
                                        || !current.state().equals("PENDING")
                                        || commands.now().isBefore(current.expiresAt())) return 0;
                                expire(work, current);
                                return 1;
                            });
        return changed;
    }

    public Requests list(EntryActor actor, UUID work, Integer requested, String cursor) {
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    manageRead(c, work);
                    var binding =
                            WorkService.binding(
                                    c, "WORK_CONSENT", "WORK:" + work, "", "CREATED_ASC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    Instant at = commands.now();
                    var rows = mapper.requests(work, at, last(page), page.lastId(), limit + 1);
                    long count = mapper.pendingCount(work, at);
                    for (var row : rows) time.before(row.expiresAt());
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var tail = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        tail.createdAt().toString(),
                                        tail.requestId());
                    }
                    var people =
                            people(
                                    rows.stream()
                                            .map(WorkAttributionMapper.Request::principalId)
                                            .distinct()
                                            .toList());
                    manageRead(c, work);
                    return new Requests(
                            rows.stream()
                                    .map(
                                            row ->
                                                    new Pending(
                                                            row.requestId(),
                                                            row.workId(),
                                                            row.principalId(),
                                                            row.type(),
                                                            row.createdAt(),
                                                            row.expiresAt(),
                                                            row.state(),
                                                            row.initiatorId(),
                                                            people.get(row.principalId())))
                                    .toList(),
                            next,
                            count);
                });
    }

    public WorkService.Page<Current> current(
            EntryActor actor, UUID work, Integer requested, String cursor) {
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withContentReader(
                actor,
                true,
                c -> {
                    authority.read(c.caller(), work);
                    var binding =
                            WorkService.binding(
                                    c,
                                    "WORK_ATTRIBUTIONS",
                                    "WORK:" + work,
                                    "",
                                    "POSITION_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            mapper.relations(
                                    work,
                                    page.lastTime() == null ? null : Long.valueOf(page.lastTime()),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var tail = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        Long.toString(tail.position()),
                                        tail.attributionId());
                    }
                    var people =
                            people(
                                    rows.stream()
                                            .map(WorkAttributionMapper.Relation::principalId)
                                            .distinct()
                                            .toList());
                    var result =
                            rows.stream()
                                    .map(
                                            row ->
                                                    new Current(
                                                            view(row),
                                                            people.get(row.principalId())))
                                    .toList();
                    authority.read(c.caller(), work);
                    return new WorkService.Page<>(result, next);
                });
    }

    private Map<UUID, WorkAttributionMapper.Person> people(List<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        var result = new HashMap<UUID, WorkAttributionMapper.Person>();
        for (var person : mapper.people(ids)) result.put(person.principalId(), person);
        return result;
    }

    public WorkService.Page<Own> ownInbox(
            EntryActor actor, String state, Integer requested, String cursor) {
        String filter = state == null ? "PENDING" : state;
        if (!Set.of("PENDING", "ACCEPTED", "REJECTED", "CANCELLED", "EXPIRED").contains(filter))
            invalid();
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withOrdinaryCaller(
                actor,
                false,
                c -> {
                    var binding =
                            WorkService.binding(
                                    c, "OWN_WORK_CONSENT", "SELF", filter, "CREATED_ASC", limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            mapper.ownRequests(
                                    c.caller().id(),
                                    filter,
                                    commands.now(),
                                    last(page),
                                    page.lastId(),
                                    limit + 1);
                    if (filter.equals("PENDING")) for (var row : rows) time.before(row.deadline());
                    return personalPage(rows, binding, page);
                });
    }

    public WorkService.Page<Own> ownAttributions(
            EntryActor actor, String type, UUID work, Integer requested, String cursor) {
        if (type != null) type(type);
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withOrdinaryCaller(
                actor,
                false,
                c -> {
                    var binding =
                            WorkService.binding(
                                    c,
                                    "OWN_WORK_ATTRIBUTIONS",
                                    "SELF",
                                    hash(type, work),
                                    "CREATED_ASC",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            mapper.ownRelations(
                                    c.caller().id(),
                                    work,
                                    type,
                                    last(page),
                                    page.lastId(),
                                    limit + 1);
                    return personalPage(rows, binding, page);
                });
    }

    private WorkService.Page<Own> personalPage(
            List<WorkAttributionMapper.PersonalCredit> rows,
            ProtectedCursor.Context binding,
            ProtectedCursor.Page page) {
        String next = null;
        if (rows.size() > binding.limit()) {
            rows = rows.subList(0, binding.limit());
            var tail = rows.getLast();
            next =
                    cursors.next(
                            binding,
                            page,
                            tail.occurredAt().toString(),
                            tail.requestId() != null ? tail.requestId() : tail.attributionId());
        }
        return new WorkService.Page<>(
                rows.stream()
                        .map(
                                row ->
                                        new Own(
                                                row.workId(),
                                                new WorkService.Owner(
                                                        row.ownerType(), row.ownerId(), null),
                                                row.type(),
                                                row.requestId(),
                                                row.attributionId(),
                                                row.deadline(),
                                                row.state(),
                                                row.attributionId() == null
                                                        ? null
                                                        : row.occurredAt()))
                        .toList(),
                next);
    }

    public WorkService.Page<Target> targets(
            EntryActor actor,
            UUID work,
            Integer requested,
            String cursor,
            String q,
            UUID principal) {
        if (principal != null && (q != null || cursor != null)) invalid();
        var search = org.las.log.authorization.CandidateSearch.of(q);
        int limit = PageParameters.of(requested, cursor).limit();
        return access.withCaller(
                actor,
                List.of(),
                c -> {
                    var scope = candidateScope(c, work);
                    var binding =
                            WorkService.binding(
                                    c,
                                    "WORK_ATTRIBUTION_TARGETS",
                                    "WORK:" + work,
                                    search.filter(),
                                    "MEMBERS_FIRST",
                                    limit);
                    var page =
                            cursor == null ? cursors.first(binding) : cursors.read(binding, cursor);
                    var rows =
                            mapper.targets(
                                    work,
                                    scope.work().projectId(),
                                    issuer,
                                    search,
                                    principal,
                                    commands.now(),
                                    page.lastTime() == null
                                            ? null
                                            : Integer.valueOf(page.lastTime()),
                                    page.lastId(),
                                    limit + 1);
                    String next = null;
                    if (rows.size() > limit) {
                        rows = rows.subList(0, limit);
                        var tail = rows.getLast();
                        next =
                                cursors.next(
                                        binding,
                                        page,
                                        Integer.toString(tail.projectRank()),
                                        tail.principalId());
                    }
                    candidateScope(c, work);
                    return new WorkService.Page<>(
                            rows.stream()
                                    .map(
                                            row ->
                                                    new Target(
                                                            row.principalId(),
                                                            row.displayName(),
                                                            row.handle(),
                                                            row.hasAvatar(),
                                                            row.kind(),
                                                            row.projectRank() == 0))
                                    .toList(),
                            next);
                });
    }

    private WorkMapper.Access candidateScope(WorkAccess.Context c, UUID work) {
        var scope = authority.manager(c.caller(), work);
        if (scope.frozen()) throw new ApiException(ApiErrorCode.WORK_READ_ONLY);
        if (!scope.dailyManager()) missing();
        return scope;
    }

    private static Instant last(ProtectedCursor.Page page) {
        return page.lastTime() == null ? null : Instant.parse(page.lastTime());
    }

    private static void pending(WorkAttributionMapper.Request row) {
        if (!row.state().equals("PENDING")) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    private static void type(String value) {
        if (value == null || !Set.of("AUTHOR", "CONTRIBUTOR").contains(value)) invalid();
    }

    private static Request view(WorkAttributionMapper.Request row) {
        return new Request(
                row.requestId(),
                row.workId(),
                row.principalId(),
                row.type(),
                row.createdAt(),
                row.expiresAt(),
                row.state(),
                Long.toString(row.revision()),
                row.initiatorId(),
                row.endedAt(),
                row.authorEditDisclosed(),
                row.authorEditFor());
    }

    private static Attribution view(WorkAttributionMapper.Relation row) {
        return new Attribution(
                row.attributionId(),
                row.workId(),
                row.principalId(),
                row.type(),
                Long.toString(row.position()),
                Long.toString(row.revision()),
                row.acceptedAt());
    }

    public VisibleWindow<ActionItem> pendingActions(EntryActor actor, UUID after, int limit) {
        return access.withOrdinaryCaller(
                actor,
                false,
                c ->
                        ActionItem.page(
                                mapper.pendingActions(
                                        c.caller().id(), commands.now(), after, limit + 1),
                                limit,
                                time::before));
    }
}
