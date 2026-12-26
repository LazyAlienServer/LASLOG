package org.las.log.work;

import static org.las.log.api.ContentCommandChecks.*;
import static org.las.log.platform.ContentCommandAudit.retain;

import java.time.*;
import java.util.*;
import org.las.log.api.*;
import org.las.log.authorization.ContentAccess;
import org.las.log.authorization.AuthorizationSubjects;
import org.las.log.identity.access.SsoAccessObservation;
import org.las.log.identity.access.SsoAccessState;
import org.las.log.platform.ContentCommandAudit;
import org.las.log.platform.entry.EntryActor;
import org.las.log.project.*;
import org.las.log.project.ProjectAuthority.InterventionContext;
import org.las.log.time.TimeAuthority;
import org.las.log.work.WorkCommands.Receipt;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Current consent and minimum evidence, without a historical attribution snapshot. */
public final class WorkAttributionService {
    public record Invite(long version, UUID principalId, String type, boolean confirmed) {}

    public record Response(
            long requestVersion, String decision, boolean confirmed, boolean authorEditConfirmed) {}

    public record Cancel(long requestVersion, boolean confirmed) {}

    public record Remove(long attributionVersion, boolean confirmed) {}

    private final ContentAccess access;
    private final WorkAuthority authority;
    private final WorkMapper works;
    private final WorkAttributionMapper mapper;
    private final WorkAttributionExpiry expiry;
    private final WorkCommands commands;
    private final ContentCommandAudit commandAudit;
    private final AuthorizationSubjects facts;
    private final TimeAuthority time;
    private final TransactionTemplate tx;
    private final String issuer;

    public WorkAttributionService(
            ContentAccess access,
            WorkAuthority authority,
            WorkMapper works,
            WorkAttributionMapper mapper,
            WorkAttributionExpiry expiry,
            WorkCommands commands,
            ContentCommandAudit commandAudit,
            AuthorizationSubjects facts,
            TimeAuthority time,
            PlatformTransactionManager transactions,
            String issuer) {
        this.access = access;
        this.authority = authority;
        this.works = works;
        this.mapper = mapper;
        this.expiry = expiry;
        this.commands = commands;
        this.commandAudit = commandAudit;
        this.facts = facts;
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
        return commandAudit.mutation(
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
        return commandAudit.mutation(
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
        return commandAudit.mutation(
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
        return commandAudit.mutation(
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
        requireType(body.type());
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
                                expiry.expire(root, row);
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
            ContentAccess.Context c,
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
                        else expiry.expire(before, pending);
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
            java.util.function.BiFunction<ContentAccess.Context, WorkMapper.Row, String> operation) {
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
                            authority.manager(c.caller(), work);
                        }
                    } else {
                        var row = mapper.request(work, target);
                        if (row == null) missing();
                        principal = row.principalId();
                        if (command.equals("RESPONSE")) {
                            if (!principal.equals(c.caller().id())) missing();
                        } else authority.manager(c.caller(), work);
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

    private void expireWork(WorkMapper.Row work) {
        for (var row : mapper.workDue(work.workId(), commands.now())) expiry.expire(work, row);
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
                                expiry.expire(work, current);
                                return 1;
                            });
        return changed;
    }

    private static void pending(WorkAttributionMapper.Request row) {
        if (!row.state().equals("PENDING")) throw new ApiException(ApiErrorCode.STATE_CONFLICT);
    }

    static void requireType(String value) {
        if (value == null || !Set.of("AUTHOR", "CONTRIBUTOR").contains(value)) invalid();
    }


}
